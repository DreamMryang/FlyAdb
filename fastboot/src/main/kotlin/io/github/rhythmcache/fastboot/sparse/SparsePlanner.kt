package io.github.rhythmcache.fastboot.sparse

import java.io.ByteArrayOutputStream
import java.util.Arrays

/**
 * 单个自包含的 Sparse 分片计划。
 *
 * 每个分片均包含完整的 Sparse 文件头（声明全盘总块数）、可选的前置 `DONT_CARE` 跳过块、
 * 数据块以及可选的后置 `DONT_CARE` 跳过块，与 libsparse 的 `sparse_file_resparse` 行为一致。
 * [read] 方法是无状态的，任意片段传输失败后都可直接从头重读。
 */
class SparsePiece internal constructor(
    private val segments: Array<Segment>,
) {
    /**
     * 分片内部的逻辑字节段描述。
     *
     * @property length 该段字节长度。
     * @property data 非空时直接包含字面量字节（文件头、块头或填充值）。
     * @property fileOffset 当 [data] 为空时，`>= 0` 表示从数据源该偏移量读取，`-1` 表示全零填充。
     */
    internal class Segment(
        val length: Long,
        val data: ByteArray?,
        val fileOffset: Long,
    )

    private val starts = LongArray(segments.size)

    /** 该分片在传输通道上占用的精确总字节数。 */
    val size: Long

    init {
        var position = 0L
        for (i in segments.indices) {
            starts[i] = position
            position += segments[i].length
        }
        size = position
    }

    /**
     * 从分片的 [position] 偏移处读取最多 [length] 个字节填充到 [dest] 的 [offset] 位置。
     *
     * @return 实际产出的字节数。
     */
    fun read(
        src: RandomAccessSource,
        position: Long,
        dest: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (position < 0 || position >= size) return 0
        var idx = segmentIndexFor(position)
        var pos = position
        var out = 0
        while (out < length && idx < segments.size) {
            val seg = segments[idx]
            val inSeg = pos - starts[idx]
            val n = minOf(seg.length - inSeg, (length - out).toLong()).toInt()
            when {
                seg.data != null -> System.arraycopy(seg.data, inSeg.toInt(), dest, offset + out, n)
                seg.fileOffset >= 0 -> src.readFully(seg.fileOffset + inSeg, dest, offset + out, n)
                else -> Arrays.fill(dest, offset + out, offset + out + n, 0.toByte())
            }
            out += n
            pos += n
            if (pos >= starts[idx] + seg.length) idx++
        }
        return out
    }

    /**
     * 二分查找 [position] 所属的段索引。
     */
    private fun segmentIndexFor(position: Long): Int {
        var lo = 0
        var hi = segments.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (starts[mid] <= position) lo = mid else hi = mid - 1
        }
        return lo
    }
}

/**
 * Sparse 镜像分片规划器：按设备单次下载上限将 [ImageLayout] 精确切分为多个 [SparsePiece]。
 */
object SparsePlanner {
    /**
     * 返回能容纳文件头、至多 4 个块头及至少 1 个数据块的最小分片字节上限。
     */
    fun minimumLimit(blockSize: Int): Long = SparseFormat.FILE_HEADER_SIZE + 4L * SparseFormat.CHUNK_HEADER_SIZE + blockSize

    /**
     * 按最大分片限制 [limit] 将 [layout] 打包为多个互不超限的 [SparsePiece]。
     *
     * @param layout 镜像块布局。
     * @param limit 每个分片允许的最大字节数（必须不小于 [minimumLimit]）。
     * @return 按顺序排列的 Sparse 分片列表。
     */
    fun plan(
        layout: ImageLayout,
        limit: Long,
    ): List<SparsePiece> {
        val bs = layout.blockSize.toLong()
        require(limit >= minimumLimit(layout.blockSize)) {
            "Chunk limit $limit is too small for block size ${layout.blockSize} (need at least ${minimumLimit(layout.blockSize)})"
        }
        require(layout.totalBlocks <= 0xFFFFFFFFL) { "Image has too many blocks for the sparse format" }

        val pieces = ArrayList<SparsePiece>()
        var builder = Builder(layout.totalBlocks, layout.blockSize)

        for (ext in layout.extents) {
            var start = ext.startBlock
            var remaining = ext.blockCount
            var consumed = 0L
            while (remaining > 0) {
                val gap = if (start > builder.cursor) SparseFormat.CHUNK_HEADER_SIZE else 0
                when (ext) {
                    is FillExtent -> {
                        val need = gap + SparseFormat.CHUNK_HEADER_SIZE + 4L
                        if (builder.used + need > limit) {
                            check(builder.chunkCount > 0) { "Fill chunk does not fit an empty piece" }
                            pieces += builder.finish()
                            builder = Builder(layout.totalBlocks, layout.blockSize)
                            continue
                        }
                        builder.skipTo(start)
                        builder.addFill(remaining, ext.value)
                        start += remaining
                        remaining = 0
                    }
                    is RawExtent -> {
                        val avail = limit - builder.used - gap - SparseFormat.CHUNK_HEADER_SIZE
                        val fit = if (avail <= 0) 0L else avail / bs
                        if (fit <= 0) {
                            check(builder.chunkCount > 0) { "Raw chunk does not fit an empty piece" }
                            pieces += builder.finish()
                            builder = Builder(layout.totalBlocks, layout.blockSize)
                            continue
                        }
                        val take = minOf(fit, remaining, 0xFFFFFFFFL)
                        builder.skipTo(start)
                        val dataStart = consumed * bs
                        val dataLen = (ext.dataLength - dataStart).coerceIn(0L, take * bs)
                        builder.addRaw(take, bs, ext.fileOffset + dataStart, dataLen)
                        start += take
                        consumed += take
                        remaining -= take
                    }
                }
            }
        }
        if (builder.chunkCount > 0 || pieces.isEmpty()) pieces += builder.finish()

        for (piece in pieces) {
            check(piece.size <= limit) { "Internal error: piece of ${piece.size} bytes exceeds limit $limit" }
        }
        return pieces
    }

    /**
     * 单个 [SparsePiece] 的增量构造器，预留文件头与尾部 `DONT_CARE` 块空间以保证精确字节预算。
     */
    private class Builder(
        private val totalBlocks: Long,
        private val blockSize: Int,
    ) {
        // 索引 0 预留给文件头占位，避免 finish() 时在头部插入引起数组整体移动
        private val segments = ArrayList<SparsePiece.Segment>().apply {
            add(SparsePiece.Segment(0L, null, -1L))
        }
        private val pending = ByteArrayOutputStream()

        var chunkCount = 0
            private set

        /** 已预占的字节数（包含 28 字节文件头及预留的尾部 DONT_CARE 块头）。 */
        var used = SparseFormat.FILE_HEADER_SIZE.toLong() + SparseFormat.CHUNK_HEADER_SIZE
            private set

        /** 当前分片已覆盖到的下一个输出块索引。 */
        var cursor = 0L
            private set

        /**
         * 若目标起始块 [block] 大于当前游标，则写入 `DONT_CARE` 块补齐间隙。
         */
        fun skipTo(block: Long) {
            if (block > cursor) {
                val hdr =
                    SparseFormat.chunkHeader(
                        SparseFormat.CHUNK_DONT_CARE,
                        block - cursor,
                        SparseFormat.CHUNK_HEADER_SIZE.toLong(),
                    )
                pending.write(hdr)
                chunkCount++
                used += SparseFormat.CHUNK_HEADER_SIZE
                cursor = block
            }
        }

        /**
         * 写入一个 `FILL` 块及其 4 字节小端填充值。
         */
        fun addFill(
            blocks: Long,
            value: Int,
        ) {
            pending.write(SparseFormat.chunkHeader(SparseFormat.CHUNK_FILL, blocks, SparseFormat.CHUNK_HEADER_SIZE + 4L))
            pending.write(SparseFormat.le32(value))
            chunkCount++
            used += SparseFormat.CHUNK_HEADER_SIZE + 4L
            cursor += blocks
        }

        /**
         * 写入一个 `RAW` 块头并挂载源文件数据段（及不足整块时的零填充段）。
         */
        fun addRaw(
            blocks: Long,
            blockSize: Long,
            fileOffset: Long,
            dataLength: Long,
        ) {
            val payload = blocks * blockSize
            pending.write(SparseFormat.chunkHeader(SparseFormat.CHUNK_RAW, blocks, SparseFormat.CHUNK_HEADER_SIZE + payload))
            flushPending()
            if (dataLength > 0) segments += SparsePiece.Segment(dataLength, null, fileOffset)
            if (payload > dataLength) segments += SparsePiece.Segment(payload - dataLength, null, -1)
            chunkCount++
            used += SparseFormat.CHUNK_HEADER_SIZE + payload
            cursor += blocks
        }

        /**
         * 补全尾部 `DONT_CARE`（若尚未覆盖到总块数），写入文件头并生成不可变 [SparsePiece]。
         */
        fun finish(): SparsePiece {
            if (cursor < totalBlocks) {
                val hdr =
                    SparseFormat.chunkHeader(
                        SparseFormat.CHUNK_DONT_CARE,
                        totalBlocks - cursor,
                        SparseFormat.CHUNK_HEADER_SIZE.toLong(),
                    )
                pending.write(hdr)
                chunkCount++
                cursor = totalBlocks
            }
            flushPending()
            val header = SparseFormat.fileHeader(blockSize, totalBlocks, chunkCount.toLong())
            segments[0] = SparsePiece.Segment(header.size.toLong(), header, -1L)
            return SparsePiece(segments.toTypedArray())
        }

        /**
         * 将累积在内存流中的块头/填充字节刷新为一条字面量数据段。
         */
        private fun flushPending() {
            if (pending.size() > 0) {
                val bytes = pending.toByteArray()
                segments += SparsePiece.Segment(bytes.size.toLong(), bytes, -1)
                pending.reset()
            }
        }
    }
}
