package io.github.rhythmcache.fastboot

import java.io.Closeable

/**
 * Fastboot 底层字节传输通道抽象接口（例如 USB 批量传输或内存模拟通道）。
 */
interface FastbootTransport : Closeable {
    /**
     * 将 [buffer] 中从 [offset] 开始的恰好 [length] 个字节写入底层传输通道。
     *
     * @param buffer 待发送的数据缓冲区。
     * @param offset 缓冲区起始偏移量。
     * @param length 要写入的字节数。
     */
    fun write(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    )

    /**
     * 从底层传输通道读取最多 [length] 个字节到 [buffer] 的 [offset] 位置。
     *
     * @param buffer 接收数据的缓冲区。
     * @param offset 写入缓冲区的起始偏移量。
     * @param length 期望读取的最大字节数。
     * @return 实际读取到的字节数。
     */
    fun read(
        buffer: ByteArray,
        offset: Int,
        length: Int,
    ): Int

    /**
     * 关闭底层传输通道并释放关联资源。
     */
    override fun close()
}
