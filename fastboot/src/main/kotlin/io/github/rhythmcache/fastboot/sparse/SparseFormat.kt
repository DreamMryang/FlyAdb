package io.github.rhythmcache.fastboot.sparse

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 当文件声明为 Android Sparse 镜像但格式损坏或不受支持时抛出的异常。
 */
class SparseFormatException(message: String) : IOException(message)

/**
 * Android Sparse 镜像格式（libsparse `sparse_format.h`）常量及小端序编解码工具。
 *
 * 协议中所有多字节整型均为小端序；超出 2 GiB 的长度使用 `Long` 表示，
 * 32 位无符号字段读取后转换为非负 `Long` 以避免符号位溢出。
 */
object SparseFormat {
    /** Sparse 文件魔数（`0xED26FF3A`）。 */
    const val MAGIC: Int = 0xED26FF3A.toInt()

    /** 支持的主版本号。 */
    const val MAJOR_VERSION = 1

    /** 支持的次版本号。 */
    const val MINOR_VERSION = 0

    /** Sparse 文件头固定长度（28 字节）。 */
    const val FILE_HEADER_SIZE = 28

    /** Sparse 块头固定长度（12 字节）。 */
    const val CHUNK_HEADER_SIZE = 12

    /** 原始镜像扫描时默认采用的块大小（4096 字节）。 */
    const val DEFAULT_BLOCK_SIZE = 4096

    /** 原始数据块类型（直接携带块字节）。 */
    const val CHUNK_RAW = 0xCAC1

    /** 重复填充块类型（仅携带 4 字节填充值）。 */
    const val CHUNK_FILL = 0xCAC2

    /** 跳过块类型（不写入数据，仅推进目标块游标）。 */
    const val CHUNK_DONT_CARE = 0xCAC3

    /** CRC32 校验块类型。 */
    const val CHUNK_CRC32 = 0xCAC4

    /**
     * 编码 28 字节的 Sparse 文件头。
     *
     * @param blockSize 块大小（字节）。
     * @param totalBlocks 镜像展开后的总块数。
     * @param totalChunks 本文件包含的块头数量。
     */
    internal fun fileHeader(
        blockSize: Int,
        totalBlocks: Long,
        totalChunks: Long,
    ): ByteArray =
        ByteBuffer.allocate(FILE_HEADER_SIZE)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(MAGIC)
            .putShort(MAJOR_VERSION.toShort())
            .putShort(MINOR_VERSION.toShort())
            .putShort(FILE_HEADER_SIZE.toShort())
            .putShort(CHUNK_HEADER_SIZE.toShort())
            .putInt(blockSize)
            .putInt(totalBlocks.toInt())
            .putInt(totalChunks.toInt())
            .putInt(0) // 校验和默认写 0，与 libsparse 行为一致
            .array()

    /**
     * 编码 12 字节的 Sparse 块头。
     *
     * @param type 块类型（[CHUNK_RAW] / [CHUNK_FILL] / [CHUNK_DONT_CARE] / [CHUNK_CRC32]）。
     * @param blocks 该块覆盖的输出块数量。
     * @param totalSize 该块在 Sparse 文件中占用的总字节数（含 12 字节块头）。
     */
    internal fun chunkHeader(
        type: Int,
        blocks: Long,
        totalSize: Long,
    ): ByteArray =
        ByteBuffer.allocate(CHUNK_HEADER_SIZE)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putShort(type.toShort())
            .putShort(0)
            .putInt(blocks.toInt())
            .putInt(totalSize.toInt())
            .array()

    /**
     * 将 32 位整型按小端序编码为 4 字节数组。
     */
    internal fun le32(value: Int): ByteArray =
        byteArrayOf(
            value.toByte(),
            (value ushr 8).toByte(),
            (value ushr 16).toByte(),
            (value ushr 24).toByte(),
        )

    /** 从字节数组 [b] 的 [o] 偏移处读取小端无符号 16 位整数。 */
    internal fun u16(
        b: ByteArray,
        o: Int,
    ): Int = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    /** 从字节数组 [b] 的 [o] 偏移处读取小端有符号 32 位整数。 */
    internal fun i32(
        b: ByteArray,
        o: Int,
    ): Int =
        (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or
            ((b[o + 3].toInt() and 0xFF) shl 24)

    /** 从字节数组 [b] 的 [o] 偏移处读取小端无符号 32 位整数并提升为 [Long]。 */
    internal fun u32(
        b: ByteArray,
        o: Int,
    ): Long = i32(b, o).toLong() and 0xFFFFFFFFL
}

/**
 * 已解析的 Sparse 文件头信息。
 *
 * @property majorVersion 主版本号。
 * @property fileHeaderSize 文件头长度（字节）。
 * @property chunkHeaderSize 块头长度（字节）。
 * @property blockSize 块大小（字节）。
 * @property totalBlocks 展开后的总块数。
 * @property totalChunks 包含的数据块总数。
 */
class SparseHeader(
    val majorVersion: Int,
    val fileHeaderSize: Int,
    val chunkHeaderSize: Int,
    val blockSize: Int,
    val totalBlocks: Long,
    val totalChunks: Long,
) {
    companion object {
        /**
         * 尝试从 [b] 解析 Sparse 文件头。
         *
         * @return 若字节数组不包含 Sparse 魔数则返回 `null`（视为普通原始镜像）；若包含魔数但字段非法则抛出 [SparseFormatException]。
         */
        fun parseOrNull(b: ByteArray): SparseHeader? {
            if (b.size < SparseFormat.FILE_HEADER_SIZE) return null
            if (SparseFormat.i32(b, 0) != SparseFormat.MAGIC) return null
            val header =
                SparseHeader(
                    majorVersion = SparseFormat.u16(b, 4),
                    fileHeaderSize = SparseFormat.u16(b, 8),
                    chunkHeaderSize = SparseFormat.u16(b, 10),
                    blockSize = SparseFormat.i32(b, 12),
                    totalBlocks = SparseFormat.u32(b, 16),
                    totalChunks = SparseFormat.u32(b, 20),
                )
            if (header.majorVersion != SparseFormat.MAJOR_VERSION) {
                throw SparseFormatException("Unsupported sparse major version ${header.majorVersion}")
            }
            if (header.fileHeaderSize < SparseFormat.FILE_HEADER_SIZE || header.chunkHeaderSize < SparseFormat.CHUNK_HEADER_SIZE) {
                throw SparseFormatException("Bad sparse header sizes (${header.fileHeaderSize}/${header.chunkHeaderSize})")
            }
            if (header.blockSize <= 0 || header.blockSize % 4 != 0) {
                throw SparseFormatException("Bad sparse block size ${header.blockSize}")
            }
            return header
        }
    }
}
