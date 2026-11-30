package io.github.rhythmcache.fastboot.sparse

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 展开后分区镜像中的一段连续块区间。未被任何区间覆盖的块视为 `DONT_CARE`。
 *
 * @property startBlock 起始块索引。
 * @property blockCount 连续包含的块数量。
 */
sealed class Extent(val startBlock: Long, val blockCount: Long)

/**
 * 原始数据块区间：字节数据位于数据源的 [fileOffset] 处，共 [dataLength] 字节；
 * 若不足 `blockCount * blockSize`（常见于未按块对齐的原始镜像末尾），其余字节以 0 填充。
 */
class RawExtent(
    startBlock: Long,
    blockCount: Long,
    val fileOffset: Long,
    val dataLength: Long,
) : Extent(startBlock, blockCount)

/**
 * 填充块区间：该区间内所有块均由 4 字节小端序模式 [value] 重复填充。
 */
class FillExtent(
    startBlock: Long,
    blockCount: Long,
    val value: Int,
) : Extent(startBlock, blockCount)

/**
 * 与输入格式（Raw 或 Sparse）无关的镜像块布局描述。
 *
 * @property blockSize 块大小（字节）。
 * @property totalBlocks 展开后的总块数。
 * @property extents 有序且互不重叠的块区间列表。
 */
class ImageLayout(
    val blockSize: Int,
    val totalBlocks: Long,
    val extents: List<Extent>,
)

/**
 * 镜像格式分析器：将原始镜像或已有 Sparse 镜像统一解析为 [ImageLayout]。
 */
object ImageAnalyzer {
    private const val RUN_NONE = 0
    private const val RUN_RAW = 1
    private const val RUN_FILL = 2
    private const val SCAN_BUFFER_BLOCKS = 256

    /**
     * 根据文件魔数自动识别镜像为 Sparse 或 Raw 格式，并返回对应的块布局。
     *
     * @param src 随机读取数据源。
     * @param rawBlockSize 当输入为原始镜像时使用的块大小，默认为 4096 字节。
     */
    fun analyze(
        src: RandomAccessSource,
        rawBlockSize: Int = SparseFormat.DEFAULT_BLOCK_SIZE,
    ): ImageLayout {
        val head = ByteArray(SparseFormat.FILE_HEADER_SIZE)
        val n = if (src.size >= head.size) readUpTo(src, 0, head) else 0
        val header = if (n == head.size) SparseHeader.parseOrNull(head) else null
        return if (header != null) parseSparse(src, header) else scanRaw(src, rawBlockSize)
    }

    /**
     * 尽可能填满 [dest] 缓冲区直到达到 EOF。
     */
    private fun readUpTo(
        src: RandomAccessSource,
        position: Long,
        dest: ByteArray,
    ): Int {
        var done = 0
        while (done < dest.size) {
            val n = src.read(position + done, dest, done, dest.size - done)
            if (n <= 0) break
            done += n
        }
        return done
    }

    /**
     * 解析已有的 Sparse 镜像结构并提取块区间（自动跳过 CRC32 块，并将 DONT_CARE 留空为间隙）。
     */
    fun parseSparse(
        src: RandomAccessSource,
        header: SparseHeader,
    ): ImageLayout {
        val bs = header.blockSize.toLong()
        val extents = ArrayList<Extent>()
        val chunkHdr = ByteArray(header.chunkHeaderSize)
        val word = ByteArray(4)
        var pos = header.fileHeaderSize.toLong()
        var block = 0L

        for (i in 0 until header.totalChunks) {
            if (pos + header.chunkHeaderSize > src.size) {
                throw SparseFormatException("Truncated sparse image: chunk header $i past end of file")
            }
            src.readFully(pos, chunkHdr, 0, chunkHdr.size)
            val type = SparseFormat.u16(chunkHdr, 0)
            val blocks = SparseFormat.u32(chunkHdr, 4)
            val total = SparseFormat.u32(chunkHdr, 8)
            val payload = total - header.chunkHeaderSize
            val payloadPos = pos + header.chunkHeaderSize

            if (pos + total > src.size) {
                throw SparseFormatException("Truncated sparse image: chunk $i extends past end of file")
            }
            when (type) {
                SparseFormat.CHUNK_RAW -> {
                    if (payload != blocks * bs) throw SparseFormatException("RAW chunk $i size mismatch")
                    if (blocks > 0) extents += RawExtent(block, blocks, payloadPos, payload)
                }
                SparseFormat.CHUNK_FILL -> {
                    if (payload != 4L) throw SparseFormatException("FILL chunk $i size mismatch")
                    src.readFully(payloadPos, word, 0, 4)
                    if (blocks > 0) extents += FillExtent(block, blocks, SparseFormat.i32(word, 0))
                }
                SparseFormat.CHUNK_DONT_CARE -> {
                    if (payload != 0L) throw SparseFormatException("DONT_CARE chunk $i has payload")
                }
                SparseFormat.CHUNK_CRC32 -> {
                    if (payload != 4L) throw SparseFormatException("CRC32 chunk $i size mismatch")
                }
                else -> throw SparseFormatException("Unknown chunk type 0x${type.toString(16)} in chunk $i")
            }
            if (type != SparseFormat.CHUNK_CRC32) block += blocks
            if (block > header.totalBlocks) throw SparseFormatException("Chunks cover more blocks than the header declares")
            pos += total
        }
        if (block != header.totalBlocks) throw SparseFormatException("Chunks cover fewer blocks than the header declares")
        return ImageLayout(header.blockSize, header.totalBlocks, extents)
    }

    /**
     * 顺序扫描原始镜像并对每个块分类（参照 libsparse 的 `sparse_file_read_normal`）：
     * 若整块的 4 字节字全部相等则归类为 [FillExtent]，否则归类为 [RawExtent]，并自动合并相邻同类区间。
     */
    fun scanRaw(
        src: RandomAccessSource,
        blockSize: Int = SparseFormat.DEFAULT_BLOCK_SIZE,
    ): ImageLayout {
        require(blockSize > 0 && blockSize % 4 == 0) { "blockSize must be a positive multiple of 4" }
        val size = src.size
        val bs = blockSize.toLong()
        val totalBlocks = (size + bs - 1) / bs
        val extents = ArrayList<Extent>()

        val buf = ByteArray(blockSize * SCAN_BUFFER_BLOCKS)
        val words = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
        val wordsPerBlock = blockSize / 4

        var kind = RUN_NONE
        var runStart = 0L
        var runBlocks = 0L
        var runData = 0L
        var runFill = 0

        fun flush() {
            when (kind) {
                RUN_RAW -> extents += RawExtent(runStart, runBlocks, runStart * bs, runData)
                RUN_FILL -> extents += FillExtent(runStart, runBlocks, runFill)
            }
            kind = RUN_NONE
        }

        var block = 0L
        while (block < totalBlocks) {
            val inBuf = minOf(SCAN_BUFFER_BLOCKS.toLong(), totalBlocks - block).toInt()
            val byteStart = block * bs
            val want = minOf(inBuf * bs, size - byteStart).toInt()
            src.readFully(byteStart, buf, 0, want)

            for (k in 0 until inBuf) {
                val blockStart = byteStart + k * bs
                val avail = minOf(bs, size - blockStart)
                val fillPattern =
                    if (avail == bs) detectUniformFill(words, k * wordsPerBlock, wordsPerBlock) else null
                val newKind = if (fillPattern != null) RUN_FILL else RUN_RAW
                val fillValue = fillPattern ?: 0

                val currentBlock = block + k
                if (newKind == kind && (kind == RUN_RAW || fillValue == runFill)) {
                    runBlocks++
                    if (kind == RUN_RAW) runData += avail
                } else {
                    flush()
                    kind = newKind
                    runStart = currentBlock
                    runBlocks = 1
                    runData = if (newKind == RUN_RAW) avail else 0
                    runFill = fillValue
                }
            }
            block += inBuf
        }
        flush()
        return ImageLayout(blockSize, totalBlocks, extents)
    }

    /**
     * 检查缓冲区的指定块是否由同一 32 位字重复填满；若是则返回该字，否则返回 `null`。
     */
    private fun detectUniformFill(
        words: java.nio.IntBuffer,
        baseIndex: Int,
        wordsPerBlock: Int,
    ): Int? {
        val first = words.get(baseIndex)
        for (w in 1 until wordsPerBlock) {
            if (words.get(baseIndex + w) != first) return null
        }
        return first
    }
}
