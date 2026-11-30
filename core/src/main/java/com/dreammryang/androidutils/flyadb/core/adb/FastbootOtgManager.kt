package com.dreammryang.androidutils.flyadb.core.adb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.FastbootDeviceSummary
import com.dreammryang.androidutils.flyadb.core.usb.AndroidUsbInterface
import io.github.rhythmcache.fastboot.FastbootClient
import io.github.rhythmcache.fastboot.FastbootConnection
import io.github.rhythmcache.fastboot.FastbootException
import io.github.rhythmcache.fastboot.Progress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import kotlin.coroutines.CoroutineContext

/**
 * USB OTG Fastboot 会话管理器。
 *
 * 通过协程互斥锁 [mutex] 串行化设备连接、命令交互、变量摘要读取、镜像刷写/启动/暂存及分区回读操作，
 * 并在每次阻塞 USB 轮询期间注入协程活跃度检查以确保取消及时生效。
 */
class FastbootOtgManager {
    private val mutex = Mutex()
    private var channel: FastbootUsbChannel? = null
    private var connection: FastbootConnection? = null
    @Volatile private var activeDeviceName: String? = null
    @Volatile private var sessionId: String? = null

    // 捕获当前操作所属协程上下文，使同步阻塞的 USB 轮询能够感知协程取消
    private var operationContext: CoroutineContext? = null

    private fun currentContextCheck() {
        operationContext?.ensureActive()
    }

    /**
     * 打开指定 USB OTG 设备的 Fastboot 接口并完成一次握手探测。
     *
     * @param usbManager 系统 USB 服务管理器。
     * @param device 已授权的 USB 设备。
     * @return 成功时返回形如 `fastboot:<deviceName>` 的端点标识。
     */
    suspend fun connect(usbManager: UsbManager, device: UsbDevice): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                disconnectLocked()
                val iface =
                    AndroidUsbInterface.findFastbootInterface(device)
                        ?: return@withLock AdbOperationResult.Failure(
                            appString(R.string.fastboot_interface_not_found),
                            appString(R.string.fastboot_interface_suggestion),
                        )
                val usb =
                    usbManager.openDevice(device)
                        ?: return@withLock AdbOperationResult.Failure(
                            appString(R.string.usb_cannot_open_device),
                            appString(R.string.usb_replug_allow_access_suggestion),
                        )
                try {
                    val opened =
                        FastbootUsbChannel(usb, iface) {
                            usbManager.deviceList.containsKey(device.deviceName)
                        }
                    channel = opened
                    connection = FastbootConnection(opened)
                    operationContext = currentCoroutineContext()
                    opened.checkActive = { currentContextCheck() }
                    opened.deadlineNanos = System.nanoTime() + ConnectTimeoutNanos
                    try {
                        connection!!.rawCommand("getvar:product")
                    } catch (_: FastbootException.DeviceFail) {
                        // 设备可能不支持 getvar:product，只要协议交互成功即视为连接可用
                    }
                    opened.deadlineNanos = Long.MAX_VALUE
                    operationContext = null
                    activeDeviceName = device.deviceName
                    sessionId = UUID.randomUUID().toString()
                    AdbOperationResult.Success("fastboot:${device.deviceName}")
                } catch (e: Exception) {
                    operationContext = null
                    disconnectLocked()
                    usb.close()
                    if (e is CancellationException) throw e
                    AdbOperationResult.Failure(
                        appString(R.string.fastboot_connect_failed),
                        appString(R.string.fastboot_connect_failed_suggestion),
                        e,
                    )
                }
            }
        }

    /**
     * 发送一条原始 Fastboot 命令并返回收集到的过程输出与终端状态。
     * 若执行重启、继续启动或关机命令，将在完成后自动断开当前会话。
     */
    suspend fun sendCommand(command: String): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val conn = connection ?: return@withLock notConnected()
                operationContext = currentCoroutineContext()
                channel?.deadlineNanos = System.nanoTime() + CommandTimeoutNanos
                val output = StringBuilder()
                var truncated = false

                fun append(s: String) {
                    val remaining = MaxCommandOutputChars - output.length
                    if (s.length > remaining) truncated = true
                    if (remaining > 0) output.append(s.take(remaining))
                }

                fun terminal(s: String) {
                    if (truncated) output.append("\n…")
                    if (output.isNotEmpty() && output.last() != '\n') output.append('\n')
                    output.append(s.take(TerminalSuffixMaxChars))
                }

                try {
                    val trimmed = command.trim()
                    val result =
                        conn.rawCommand(
                            trimmed,
                            onInfo = { append("(bootloader) $it\n") },
                            onText = { append(it) },
                        )
                    terminal("OKAY" + if (result.response.isEmpty()) "" else ": ${result.response}")
                    if (isDisconnectCommand(trimmed)) disconnectLocked()
                    AdbOperationResult.Success(output.toString())
                } catch (e: CancellationException) {
                    disconnectLocked()
                    throw e
                } catch (e: Exception) {
                    if (e !is FastbootException.DeviceFail) disconnectLocked()
                    else terminal("FAIL: ${e.message}")
                    AdbOperationResult.Failure(
                        appString(R.string.fastboot_command_failed),
                        e.message ?: appString(R.string.fastboot_command_failed_suggestion),
                        e,
                        output.toString(),
                    )
                } finally {
                    operationContext = null
                    channel?.deadlineNanos = Long.MAX_VALUE
                }
            }
        }

    /**
     * 批量读取设备 Fastboot 核心变量并构造设备摘要信息。
     */
    suspend fun readSummary(): AdbOperationResult<FastbootDeviceSummary> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val conn = connection ?: return@withLock notConnected()
                operationContext = currentCoroutineContext()
                try {
                    val values =
                        FastbootDeviceSummary.Variables.associateWith { variable ->
                            channel?.deadlineNanos = System.nanoTime() + ConnectTimeoutNanos
                            try {
                                conn.rawCommand("getvar:$variable").response.takeIf { it.isNotBlank() }
                            } catch (_: FastbootException.DeviceFail) {
                                null
                            }
                        }
                    AdbOperationResult.Success(FastbootDeviceSummary(values))
                } catch (e: CancellationException) {
                    disconnectLocked()
                    throw e
                } catch (e: Exception) {
                    disconnectLocked()
                    AdbOperationResult.Failure(
                        appString(R.string.fastboot_summary_failed),
                        e.message ?: appString(R.string.fastboot_connect_failed_suggestion),
                        e,
                    )
                } finally {
                    operationContext = null
                    channel?.deadlineNanos = Long.MAX_VALUE
                }
            }
        }

    /**
     * 执行镜像发送类操作（`flash` 刷写、`boot` 引导或 `stage` 暂存）。
     *
     * @param action 操作类型（`flash` / `boot` / `stage`）。
     * @param partition 目标分区名（仅 `flash` 时校验）。
     * @param stream 镜像输入流。
     * @param size 镜像总字节数。
     * @param maxChunkSize 可选的 Sparse 分片大小上限。
     * @param expectedSession 预期会话 ID，防止跨设备误操作。
     * @param onProgress 进度回调。
     */
    suspend fun image(
        action: String,
        partition: String,
        stream: FileInputStream,
        size: Long,
        maxChunkSize: Long?,
        expectedSession: String,
        onProgress: (Long, Long) -> Unit,
    ): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val conn = connection ?: return@withLock notConnected()
                check(sessionId == expectedSession) { "Fastboot device changed" }
                require(action in ImageActions) { "Invalid image action" }
                require(action != "flash" || partition.matches(PartitionNameRegex)) { "Invalid partition" }
                operationContext = currentCoroutineContext()
                val log = StringBuilder()

                fun info(line: String) {
                    log.append(line.take(InfoLineMaxChars)).append('\n')
                    if (log.length > MaxImageLogChars) log.delete(0, log.length - MaxImageLogChars)
                }

                try {
                    val client = FastbootClient(conn)
                    val progress: (Progress) -> Unit = { onProgress(it.current, it.total) }
                    val result =
                        when (action) {
                            "flash" -> client.flash(partition, stream, size, ::info, progress, maxChunkSize)
                            "boot" -> client.boot(stream, size, progress, ::info)
                            else -> client.stage(stream, size, progress)
                        }
                    if (action == "boot") disconnectLocked()
                    AdbOperationResult.Success("${log}OKAY: ${result.response}")
                } catch (e: CancellationException) {
                    disconnectLocked()
                    throw e
                } catch (e: Exception) {
                    if (e !is FastbootException.DeviceFail) disconnectLocked()
                    AdbOperationResult.Failure(
                        appString(R.string.fastboot_command_failed),
                        e.message ?: "Image operation failed",
                        e,
                        log.toString(),
                    )
                } finally {
                    operationContext = null
                    channel?.deadlineNanos = Long.MAX_VALUE
                }
            }
        }

    /**
     * 从设备拉取数据到本地文件（支持 `fetch` 指定分区与 `upload` 回读）。
     */
    suspend fun pull(
        action: String,
        partition: String,
        file: File,
        expectedSession: String,
        onProgress: (Long, Long) -> Unit,
    ): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val conn = connection ?: return@withLock notConnected()
                check(sessionId == expectedSession) { "Fastboot device changed" }
                require(action == "upload" || action == "fetch") { "Invalid transfer action" }
                require(action != "fetch" || partition.matches(PartitionNameRegex)) { "Invalid partition" }
                operationContext = currentCoroutineContext()
                try {
                    val client = FastbootClient(conn)
                    file.outputStream().use { output ->
                        val sink: (ByteArray, Int) -> Unit = { data, length -> output.write(data, 0, length) }
                        val progress: (Progress) -> Unit = { onProgress(it.current, it.total) }
                        if (action == "fetch") client.fetch(partition, sink, onProgress = progress)
                        else client.upload(sink, progress)
                    }
                    AdbOperationResult.Success(file.absolutePath)
                } catch (e: CancellationException) {
                    disconnectLocked()
                    throw e
                } catch (e: Exception) {
                    if (e !is FastbootException.DeviceFail) disconnectLocked()
                    AdbOperationResult.Failure(
                        appString(R.string.fastboot_command_failed),
                        e.message ?: "Transfer failed",
                        e,
                    )
                } finally {
                    operationContext = null
                    channel?.deadlineNanos = Long.MAX_VALUE
                }
            }
        }

    /**
     * 断开当前 Fastboot USB 连接并释放资源。
     */
    suspend fun disconnect() =
        withContext(Dispatchers.IO) {
            mutex.withLock { disconnectLocked() }
        }

    /** 返回当前已连接的 USB 设备名称，未连接时为 `null`。 */
    fun currentDeviceName(): String? = activeDeviceName

    /** 返回当前会话唯一标识，未连接时为 `null`。 */
    fun currentSessionId(): String? = sessionId

    private fun isDisconnectCommand(command: String): Boolean =
        command == "reboot" || command.startsWith("reboot-") || command == "continue" || command == "shutdown"

    private fun notConnected() =
        AdbOperationResult.Failure(
            appString(R.string.fastboot_not_connected),
            appString(R.string.fastboot_connect_via_usb_otg_suggestion),
        )

    private fun disconnectLocked() {
        runCatching { connection?.close() }
        connection = null
        channel = null
        activeDeviceName = null
        sessionId = null
    }

    private companion object {
        const val ConnectTimeoutNanos = 3_000_000_000L
        const val CommandTimeoutNanos = 10_000_000_000L
        const val MaxCommandOutputChars = 64 * 1024 - 512
        const val TerminalSuffixMaxChars = 480
        const val InfoLineMaxChars = 512
        const val MaxImageLogChars = 4096
        val ImageActions = setOf("flash", "boot", "stage")
        val PartitionNameRegex = Regex("[A-Za-z0-9_.-]+")
    }
}
