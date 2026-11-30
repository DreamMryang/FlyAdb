package com.dreammryang.androidutils.flyadb.core.adb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.os.Build
import io.github.rhythmcache.fastboot.FastbootTransport
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 基于 Android USB Host 批量传输端点的 [FastbootTransport] 实现，保留响应数据包边界。
 *
 * @property connection 已打开的 USB 设备连接。
 * @property usbInterface 声明占用并用于通信的 Fastboot USB 接口。
 * @property isPresent 用于轮询检查 USB 设备是否仍物理在线的回调。
 */
internal class FastbootUsbChannel(
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val isPresent: () -> Boolean,
) : FastbootTransport {
    /** 每次轮询读写前调用的协程活跃度检查钩子。 */
    var checkActive: () -> Unit = {}

    /** 单次读取操作的绝对截止时间戳（纳秒）。 */
    var deadlineNanos: Long = Long.MAX_VALUE

    private val closed = AtomicBoolean()
    private val input = endpoint(UsbConstants.USB_DIR_IN)
    private val output = endpoint(UsbConstants.USB_DIR_OUT)

    init {
        check(connection.claimInterface(usbInterface, true)) {
            "Cannot claim Fastboot USB interface"
        }
    }

    /**
     * 在当前 USB 接口中查找指定方向的批量传输端点（Bulk Endpoint）。
     */
    private fun endpoint(direction: Int): UsbEndpoint =
        (0 until usbInterface.endpointCount)
            .asSequence()
            .map(usbInterface::getEndpoint)
            .firstOrNull {
                it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == direction
            } ?: error("Missing Fastboot bulk endpoint")

    /**
     * 按系统版本兼容的切片上限将 [buffer] 分段批量写入 USB OUT 端点。
     */
    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        checkActive()
        check(!closed.get()) { "Fastboot USB closed" }
        val limit =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) LegacyWriteChunkBytes
            else ModernWriteChunkBytes
        var sent = 0
        while (sent < length) {
            checkActive()
            val amount = minOf(length - sent, limit)
            val written = connection.bulkTransfer(output, buffer, offset + sent, amount, BulkWriteTimeoutMillis)
            if (written != amount) throw IOException("Fastboot USB short write: $written/$amount")
            sent += written
        }
    }

    /**
     * 通过短超时分片轮询从 USB IN 端点读取响应数据，同时响应协程取消、设备拔出和截止时间。
     */
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val deadline = System.nanoTime() + ReadTimeoutNanos
        while (true) {
            checkActive()
            if (System.nanoTime() >= minOf(deadline, deadlineNanos)) {
                throw SocketTimeoutException("Fastboot USB read timed out")
            }
            check(!closed.get()) { "Fastboot USB closed" }
            val count = connection.bulkTransfer(input, buffer, offset, length, BulkReadSliceMillis)
            if (count > 0) return count
            if (!isPresent()) throw IOException("Fastboot USB disconnected")
            if (System.nanoTime() >= minOf(deadline, deadlineNanos)) {
                throw SocketTimeoutException("Fastboot USB read timed out")
            }
            if (count < 0) Thread.sleep(RetrySleepMillis)
        }
    }

    /**
     * 释放占用的 USB 接口并关闭底层设备连接。
     */
    override fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { connection.releaseInterface(usbInterface) }
            connection.close()
        }
    }

    private companion object {
        const val LegacyWriteChunkBytes = 16 * 1024
        const val ModernWriteChunkBytes = 256 * 1024
        const val BulkWriteTimeoutMillis = 10_000
        const val BulkReadSliceMillis = 250
        const val RetrySleepMillis = 10L
        const val ReadTimeoutNanos = 300_000_000_000L
    }
}
