package io.github.rhythmcache.fastboot.sparse

import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * 支持按绝对位置随机读取（类似 `pread`）的镜像数据源接口。
 *
 * 实现类必须对读取位置无状态，以便传输失败时可以安全地重新读取任意片段。
 */
interface RandomAccessSource {
    /** 数据源的总字节数。 */
    val size: Long

    /**
     * 从 [position] 偏移处读取最多 [length] 个字节到 [dest] 的 [offset] 位置。
     *
     * @param position 数据源中的读取起始位置（字节）。
     * @param dest 目标缓冲区。
     * @param offset 目标缓冲区起始偏移量。
     * @param length 期望读取的最大字节数。
     * @return 实际读取到的字节数；若已到末尾则返回 `-1`。
     */
    fun read(
        position: Long,
        dest: ByteArray,
        offset: Int,
        length: Int,
    ): Int
}

/**
 * 从 [RandomAccessSource] 的 [position] 处读取恰好 [length] 个字节到 [dest]，未读满遇到 EOF 时抛出 [EOFException]。
 */
fun RandomAccessSource.readFully(
    position: Long,
    dest: ByteArray,
    offset: Int,
    length: Int,
) {
    var done = 0
    while (done < length) {
        val n = read(position + done, dest, offset + done, length - done)
        if (n <= 0) {
            throw EOFException("Unexpected EOF at ${position + done} (wanted $length bytes at $position)")
        }
        done += n
    }
}

/**
 * 基于内存字节数组的 [RandomAccessSource] 实现。
 */
class ByteArraySource(private val bytes: ByteArray) : RandomAccessSource {
    override val size: Long get() = bytes.size.toLong()

    /** 从内存数组指定位置拷贝字节到目标缓冲区。 */
    override fun read(
        position: Long,
        dest: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (position >= bytes.size) return -1
        val n = minOf(length.toLong(), bytes.size - position).toInt()
        System.arraycopy(bytes, position.toInt(), dest, offset, n)
        return n
    }
}

/**
 * 基于 [FileChannel] 的随机读取数据源实现。
 *
 * 由于部分 Android DocumentProvider 返回的通道大小不准确，此处由调用方显式传入真实 [size]。
 */
class FileChannelSource(
    private val channel: FileChannel,
    override val size: Long,
) : RandomAccessSource {
    /** 通过 `FileChannel.read(ByteBuffer, position)` 执行无状态定位读取。 */
    override fun read(
        position: Long,
        dest: ByteArray,
        offset: Int,
        length: Int,
    ): Int {
        if (position >= size) return -1
        val want = minOf(length.toLong(), size - position).toInt()
        return channel.read(ByteBuffer.wrap(dest, offset, want), position)
    }

    companion object {
        /**
         * 校验 [channel] 是否支持随机定位；若为管道或套接字等不可定位描述符将抛出 [IOException]。
         */
        fun requireSeekable(channel: FileChannel) {
            channel.position()
        }
    }
}
