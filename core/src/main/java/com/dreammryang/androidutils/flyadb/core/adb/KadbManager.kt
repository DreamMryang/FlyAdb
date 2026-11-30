package com.dreammryang.androidutils.flyadb.core.adb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.ApkInstallOptions
import com.dreammryang.androidutils.flyadb.core.model.AppInfo
import com.dreammryang.androidutils.flyadb.core.model.DeviceInfo
import com.dreammryang.androidutils.flyadb.core.model.RemoteFileEntry
import com.dreammryang.androidutils.flyadb.core.model.ShellCommandResult
import com.dreammryang.androidutils.flyadb.core.model.operationCatching
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.stream.AdbStream
import com.flyfishxu.kadb.usb.KadbUsb
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.net.SocketTimeoutException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okio.Source
import okio.source

/**
 * 当前设备会话传输模式枚举。
 */
enum class AdbSessionKind {
    /** 无活跃会话。 */
    None,

    /** Wi-Fi TCP/TLS 无线 ADB 会话。 */
    Wifi,

    /** USB OTG ADB 会话。 */
    UsbAdb,

    /** USB OTG Fastboot 会话。 */
    UsbFastboot,
}

/**
 * 解析 `getprop` 命令输出的 `[key]: [value]` 属性文本为键值对映射。
 */
internal fun parseDeviceProperties(output: String): Map<String, String> =
    output.lineSequence().mapNotNull { line ->
        val separator = line.indexOf("]: [")
        if (!line.startsWith('[') || separator < 1 || !line.endsWith(']')) return@mapNotNull null
        line.substring(1, separator) to line.substring(separator + 4, line.lastIndex).trim()
    }.toMap()

/**
 * ADB 会话核心管理器，统一封装 Wi-Fi TCP/TLS 与 USB OTG 的连接、配对、流式 Shell、
 * 应用安装卸载、文件同步、系统信息读取与截图能力。
 */
class KadbManager {
    private val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionMutex = Mutex()
    @Volatile private var activeKadb: Kadb? = null
    @Volatile private var activeEndpoint: String? = null
    @Volatile private var sessionKind: AdbSessionKind = AdbSessionKind.None

    /** 获取当前活跃的底层 Kadb 会话令牌，用于跨操作校验设备是否切换。 */
    fun sessionToken(): Any? = activeKadb

    /** 判断当前是否已建立且保持有效的 ADB 连接。 */
    fun isConnected(): Boolean = activeKadb?.connectionCheck() == true

    /**
     * 在会话互斥锁保护下执行 [action]，并校验会话令牌未被替换。
     */
    suspend fun <T> withSession(token: Any, action: suspend () -> T): T =
        sessionMutex.withLock {
            check(activeKadb === token) { "ADB session changed" }
            action()
        }

    /**
     * 通过 Wi-Fi TCP/TLS 连接远端 ADB 设备。
     *
     * @param host 目标 IP 或主机名。
     * @param port 目标端口号。
     * @param connectTimeoutMillis 建立 TCP 连接的超时时间（毫秒）。
     * @param socketTimeoutMillis Socket 读写超时时间（毫秒）。
     */
    suspend fun connect(
        host: String,
        port: Int,
        connectTimeoutMillis: Int = DefaultConnectTimeoutMillis,
        socketTimeoutMillis: Int = DefaultSocketTimeoutMillis,
    ): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                disconnectAdbOnlyLocked()
                openKadbSessionLocked(
                    host = host,
                    port = port,
                    connectTimeoutMillis = connectTimeoutMillis,
                    socketTimeoutMillis = socketTimeoutMillis,
                    sessionKind = AdbSessionKind.Wifi,
                    endpoint = "$host:$port",
                )
            }
        }

    /**
     * 在已持有 [sessionMutex] 的前提下创建 Kadb 会话并完成授权探活。
     */
    private suspend fun openKadbSessionLocked(
        host: String,
        port: Int,
        connectTimeoutMillis: Int,
        socketTimeoutMillis: Int,
        sessionKind: AdbSessionKind,
        endpoint: String,
    ): AdbOperationResult<String> {
        activeKadb?.close()
        activeKadb = null
        return operationCatching {
            val kadb = Kadb.create(host, port, connectTimeoutMillis, socketTimeoutMillis)
            try {
                probeConnection(kadb, maxOf(connectTimeoutMillis, socketTimeoutMillis))
                activeKadb = kadb
                activeEndpoint = endpoint
                this.sessionKind = sessionKind
                AdbOperationResult.Success(endpoint)
            } catch (error: Throwable) {
                kadb.close()
                throw error
            }
        }
            .getOrElse { error ->
                AdbOperationResult.Failure(
                    message = appString(R.string.kadb_cannot_connect_device),
                    suggestion = appString(R.string.kadb_cannot_connect_suggestion),
                    cause = error,
                )
            }
    }

    /**
     * 通过 USB OTG 直连已授权的 ADB 设备。
     *
     * @param usbManager 系统 USB 管理器。
     * @param device 目标 USB 设备。
     * @param connectTimeoutMillis 握手超时时间（毫秒）。
     * @param socketTimeoutMillis 读写超时时间（毫秒）。
     */
    suspend fun connectUsb(
        usbManager: UsbManager,
        device: UsbDevice,
        connectTimeoutMillis: Int = DefaultConnectTimeoutMillis,
        socketTimeoutMillis: Int = DefaultSocketTimeoutMillis,
    ): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                disconnectLocked()
                operationCatching {
                    check(usbManager.hasPermission(device)) {
                        appString(R.string.repo_usb_permission_missing)
                    }
                    val client = KadbUsb.create(CoreServices.context, device)
                    try {
                        probeConnection(client, maxOf(connectTimeoutMillis, socketTimeoutMillis))
                        activeKadb = client
                        activeEndpoint = "usb-otg:${device.deviceName}"
                        sessionKind = AdbSessionKind.UsbAdb
                        AdbOperationResult.Success(activeEndpoint!!)
                    } catch (error: Throwable) {
                        client.close()
                        throw error
                    }
                }
                    .getOrElse { error ->
                        AdbOperationResult.Failure(
                            message = appString(R.string.kadb_usb_otg_connect_failed),
                            suggestion = appString(R.string.usb_connection_hint),
                            cause = error,
                        )
                    }
            }
        }

    /**
     * 通过轻量 Shell 命令探测 ADB 授权状态；取消或超时时主动关闭 [client] 以中止阻塞的底层请求。
     */
    private suspend fun probeConnection(client: Kadb, timeoutMillis: Int) {
        try {
            withTimeout(timeoutMillis.toLong()) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    continuation.invokeOnCancellation { client.close() }
                    connectionScope.launch {
                        val result =
                            operationCatching {
                                check(client.shell("echo kadb_ready").exitCode == 0) {
                                    "ADB probe failed"
                                }
                            }
                        if (continuation.isActive) continuation.resumeWith(result)
                        else client.close()
                    }
                }
            }
        } catch (error: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw SocketTimeoutException("ADB authorization timed out after ${timeoutMillis}ms")
                .apply { initCause(error) }
        }
    }

    /**
     * 使用 Android 11+ 无线调试配对码配对目标设备。
     */
    suspend fun pair(
        host: String,
        port: Int,
        pairingCode: String,
        name: String = "FlyAdb",
    ): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            operationCatching {
                Kadb.pair(host, port, pairingCode, name)
                AdbOperationResult.Success(Unit)
            }
                .getOrElse { error ->
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_pair_failed),
                        suggestion = appString(R.string.kadb_pair_failed_suggestion),
                        cause = error,
                    )
                }
        }

    /**
     * 在远端设备执行 Shell 命令，采用有界分块流式读取以避免大输出导致内存溢出。
     * 自动适配 `shell_v2` 协议与传统 `shell:` 协议。
     *
     * @param command 要执行的 Shell 命令。
     * @param maxOutputBytes 单个输出流最多保留的字节数，超出部分自动截断。
     * @param timeoutMillis 可选的执行超时时间（毫秒）。
     */
    suspend fun shell(
        command: String,
        maxOutputBytes: Int = DefaultShellMaxOutputBytes,
        timeoutMillis: Long? = DefaultShellTimeoutMillis,
    ): AdbOperationResult<ShellCommandResult> =
        withContext(Dispatchers.IO) {
            val client =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        appString(R.string.kadb_not_connected),
                        appString(R.string.kadb_connect_before_shell_suggestion),
                    )
            operationCatching {
                withTimeoutOrNull(timeoutMillis ?: Long.MAX_VALUE) {
                    val v2 = client.supportsFeature("shell_v2")
                    val exitMarker = "\n__flyadb_exit_${UUID.randomUUID()}__"
                    val legacyCommand =
                        "sh -c ${shellQuote(command)}; printf '${exitMarker.replace("\n", "\\n")}%d\\n' \$?"
                    val stream =
                        client.open(if (v2) "shell,v2,raw:$command" else "shell:$legacyCommand")
                    coroutineScope {
                        val watcher =
                            launch(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    awaitCancellation()
                                } finally {
                                    runCatching { stream.close() }
                                }
                            }
                        try {
                            val result =
                                if (v2) {
                                    readShellV2(stream, maxOutputBytes)
                                } else {
                                    readShellLegacy(stream, maxOutputBytes, exitMarker)
                                }
                            AdbOperationResult.Success(result)
                        } finally {
                            watcher.cancel()
                            stream.close()
                        }
                    }
                } ?: throw SocketTimeoutException("Shell command timed out")
            }.getOrElse { error ->
                AdbOperationResult.Failure(
                    appString(R.string.kadb_command_failed),
                    appString(R.string.kadb_command_failed_suggestion),
                    error,
                )
            }
        }

    /**
     * 读取 ADB `shell_v2` 多路复用流（分离标准输出、标准错误与退出码包）。
     */
    private suspend fun readShellV2(
        stream: AdbStream,
        maxOutputBytes: Int,
    ): ShellCommandResult {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val buffer = ByteArray(ShellBufferSize)
        val readContext = currentCoroutineContext()
        var truncated = false
        var exit = -1

        fun consume(length: Long, destination: ByteArrayOutputStream) {
            var left = length
            while (left > 0) {
                readContext.ensureActive()
                val n = stream.source.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                if (n < 0) throw EOFException()
                val keep = minOf(n, (maxOutputBytes - destination.size()).coerceAtLeast(0))
                if (keep > 0) destination.write(buffer, 0, keep)
                if (keep < n) truncated = true
                left -= n
            }
        }

        while (true) {
            val id = stream.source.readByte().toInt() and 0xff
            val length = stream.source.readIntLe()
            require(length >= 0 && (id == ShellV2Stdout || id == ShellV2Stderr || id == ShellV2Exit)) {
                "Invalid shell packet"
            }
            if (id == ShellV2Exit) {
                require(length == 1)
                exit = stream.source.readByte().toInt() and 0xff
                break
            }
            consume(length.toLong(), if (id == ShellV2Stdout) out else err)
        }

        val suffix = if (truncated) "\n[output truncated]" else ""
        return ShellCommandResult(out.toString("UTF-8") + suffix, err.toString("UTF-8"), exit)
    }

    /**
     * 读取传统单流 `shell:` 输出，并通过尾部滑动窗口剥离并解析自定义的退出码标记。
     */
    private suspend fun readShellLegacy(
        stream: AdbStream,
        maxOutputBytes: Int,
        exitMarker: String,
    ): ShellCommandResult {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(ShellBufferSize)
        var tail = ByteArray(0)
        var truncated = false
        var exit = -1

        fun keepOutput(bytes: ByteArray, length: Int) {
            val keep = minOf(length, (maxOutputBytes - out.size()).coerceAtLeast(0))
            if (keep > 0) out.write(bytes, 0, keep)
            if (keep < length) truncated = true
        }

        while (true) {
            currentCoroutineContext().ensureActive()
            val n = stream.source.read(buffer, 0, buffer.size)
            if (n < 0) break
            val combined = tail + buffer.copyOf(n)
            val emit = (combined.size - LegacyTailWindowBytes).coerceAtLeast(0)
            keepOutput(combined, emit)
            tail = combined.copyOfRange(emit, combined.size)
        }

        val text = tail.toString(Charsets.ISO_8859_1)
        val marker = text.lastIndexOf(exitMarker)
        val code =
            if (marker >= 0) text.substring(marker + exitMarker.length).trim().toIntOrNull() else null
        if (code != null && code in 0..255) {
            exit = code
            keepOutput(tail, marker)
        } else {
            keepOutput(tail, tail.size)
        }

        val suffix = if (truncated) "\n[output truncated]" else ""
        return ShellCommandResult(out.toString("UTF-8") + suffix, "", exit)
    }

    /**
     * 向设备发送重启请求（如 `""`、`bootloader`、`recovery`）。
     */
    suspend fun reboot(target: String): AdbOperationResult<String> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                val client =
                    activeKadb
                        ?: return@withLock AdbOperationResult.Failure(
                            appString(R.string.kadb_not_connected),
                            appString(R.string.kadb_connect_before_shell_suggestion),
                        )
                operationCatching {
                    withTimeoutOrNull(RebootTimeoutMillis) {
                        runInterruptible {
                            val stream = client.open("reboot:$target")
                            runCatching { stream.close() }
                        }
                        true
                    } ?: throw SocketTimeoutException("Reboot request timed out")
                    AdbOperationResult.Success("")
                }.getOrElse { error ->
                    AdbOperationResult.Failure(
                        appString(R.string.kadb_command_failed),
                        error.message ?: appString(R.string.kadb_command_failed_suggestion),
                        error,
                    )
                }
            }
        }

    /**
     * 采集目标设备的系统属性、屏幕分辨率与电池电量，汇总为 [DeviceInfo]。
     */
    suspend fun fetchDeviceInfo(): AdbOperationResult<DeviceInfo> =
        withContext(Dispatchers.IO) {
            val kadb =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        message = appString(R.string.kadb_not_connected),
                        suggestion = appString(R.string.kadb_connect_before_device_info_suggestion),
                    )

            operationCatching {
                val unknown = appString(R.string.unknown)
                val properties = parseDeviceProperties(kadb.shell("getprop").output)
                fun property(key: String) = properties[key]?.takeIf { it.isNotBlank() } ?: unknown
                val serial =
                    listOf("ro.serialno", "ro.boot.serialno")
                        .firstNotNullOfOrNull { key ->
                            properties[key]
                                ?.trim()
                                ?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
                        }
                        ?: runCatching {
                            kadb.shell("settings get secure android_id").output.trim()
                                .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) && !it.contains(' ') }
                        }.getOrNull()
                        ?: unknown
                val resolution = parseResolution(kadb.shell("wm size").output)
                val battery = parseBatteryLevel(kadb.shell("dumpsys battery").output)

                AdbOperationResult.Success(
                    DeviceInfo(
                        brand = property("ro.product.brand"),
                        manufacturer = property("ro.product.manufacturer"),
                        model = property("ro.product.model"),
                        device = property("ro.product.device"),
                        androidVersion = property("ro.build.version.release"),
                        sdk = property("ro.build.version.sdk"),
                        abi = property("ro.product.cpu.abi"),
                        buildId = property("ro.build.id"),
                        securityPatch = property("ro.build.version.security_patch"),
                        resolution = resolution,
                        battery = battery,
                        serial = serial,
                    ),
                )
            }
                .getOrElse { error ->
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_read_device_info_failed),
                        suggestion = appString(R.string.kadb_read_device_info_suggestion),
                        cause = error,
                    )
                }
        }

    /**
     * 安装本地 APK 文件到远端设备，可选参数与进度回调。
     */
    suspend fun install(
        apkFile: File,
        options: ApkInstallOptions = ApkInstallOptions(),
        onProgress: ((transferred: Long, total: Long) -> Unit)? = null,
    ): AdbOperationResult<Unit> =
        install(
            source = apkFile.source(),
            totalBytes = apkFile.length(),
            options = options,
            onProgress = onProgress,
        )

    /**
     * 通过 Okio [Source] 流式安装 APK 到远端设备，避免不必要的本地二次拷贝。
     */
    suspend fun install(
        source: Source,
        totalBytes: Long,
        options: ApkInstallOptions = ApkInstallOptions(),
        onProgress: ((transferred: Long, total: Long) -> Unit)? = null,
    ): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            val kadb =
                activeKadb
                    ?: run {
                        runCatching { source.close() }
                        return@withContext AdbOperationResult.Failure(
                            message = appString(R.string.kadb_not_connected),
                            suggestion = appString(R.string.kadb_connect_before_install_suggestion),
                        )
                    }

            val cancelHandle =
                currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                    if (cause is CancellationException) {
                        runCatching { source.close() }
                    }
                }
            try {
                operationCatching {
                    source.use { raw ->
                        val counted =
                            if (onProgress == null) raw else CountingSource(raw, totalBytes, onProgress)
                        kadb.install(counted, totalBytes, *options.toAdbFlags())
                    }
                    AdbOperationResult.Success(Unit)
                }
                    .getOrElse { error ->
                        currentCoroutineContext().ensureActive()
                        AdbOperationResult.Failure(
                            message = appString(R.string.kadb_apk_install_failed),
                            suggestion =
                                adbFailureSuggestion(
                                    error = error,
                                    fallback = appString(R.string.kadb_apk_install_fallback_suggestion),
                                ),
                            cause = error,
                        )
                    }
            } finally {
                cancelHandle?.dispose()
            }
        }

    /**
     * 安装多包 APK（Split APKs）到远端设备。
     */
    suspend fun installMultiple(
        apkFiles: List<File>,
        options: ApkInstallOptions = ApkInstallOptions(),
    ): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            val kadb =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        message = appString(R.string.kadb_not_connected),
                        suggestion = appString(R.string.kadb_connect_before_install_suggestion),
                    )

            operationCatching {
                require(apkFiles.isNotEmpty()) { appString(R.string.kadb_apk_install_failed) }
                kadb.installMultiple(apkFiles, *options.toAdbFlags())
                AdbOperationResult.Success(Unit)
            }
                .getOrElse { error ->
                    currentCoroutineContext().ensureActive()
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_apk_install_failed),
                        suggestion =
                            adbFailureSuggestion(
                                error = error,
                                fallback = appString(R.string.kadb_apk_install_fallback_suggestion),
                            ),
                        cause = error,
                    )
                }
        }

    /**
     * 从远端设备卸载指定包名的应用。
     */
    suspend fun uninstall(packageName: String): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            val kadb =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        message = appString(R.string.kadb_not_connected),
                        suggestion = appString(R.string.kadb_connect_before_uninstall_suggestion),
                    )

            operationCatching {
                kadb.uninstall(packageName)
                AdbOperationResult.Success(Unit)
            }
                .getOrElse { error ->
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_app_uninstall_failed),
                        suggestion = appString(R.string.kadb_app_uninstall_suggestion),
                        cause = error,
                    )
                }
        }

    /**
     * 强制停止远端设备上指定包名的应用进程。
     */
    suspend fun forceStopApp(packageName: String): AdbOperationResult<Unit> =
        runShellUnit(
            command = "am force-stop ${shellQuote(packageName)}",
            failureMessageRes = R.string.kadb_app_stop_failed,
            fallbackSuggestionRes = R.string.kadb_app_stop_suggestion,
        )

    /**
     * 通过 Monkey 启动远端设备上指定包名的应用主界面。
     */
    suspend fun launchApp(packageName: String): AdbOperationResult<Unit> =
        runShellUnit(
            command = "monkey -p ${shellQuote(packageName)} 1",
            failureMessageRes = R.string.kadb_app_launch_failed,
            fallbackSuggestionRes = R.string.kadb_app_launch_suggestion,
        )

    /**
     * 启用或冻结（禁用）远端设备上指定包名的应用。
     */
    suspend fun setAppEnabled(packageName: String, enabled: Boolean): AdbOperationResult<Unit> =
        runShellUnit(
            command =
                if (enabled) "pm enable ${shellQuote(packageName)}"
                else "pm disable-user --user 0 ${shellQuote(packageName)}",
            failureMessageRes =
                if (enabled) R.string.kadb_app_enable_failed else R.string.kadb_app_disable_failed,
            fallbackSuggestionRes = R.string.kadb_app_toggle_suggestion,
        )

    /**
     * 导出远端设备指定应用的单包 base APK 到本地文件。
     */
    suspend fun exportAppApk(packageName: String, localFile: File): AdbOperationResult<File> =
        withContext(Dispatchers.IO) {
            val pathResult =
                when (val result = shell("pm path ${shellQuote(packageName)}")) {
                    is AdbOperationResult.Failure -> return@withContext result
                    is AdbOperationResult.Success -> result.data
                }
            if (pathResult.exitCode != 0) {
                return@withContext AdbOperationResult.Failure(
                    message = appString(R.string.kadb_apk_export_failed),
                    suggestion =
                        pathResult.errorOutput.ifBlank {
                            appString(R.string.kadb_apk_export_check_exist_suggestion)
                        },
                )
            }

            val apkPath =
                parseApkPaths(pathResult.output).singleOrNull()
                    ?: return@withContext AdbOperationResult.Failure(
                        message = appString(R.string.kadb_apk_export_failed),
                        suggestion = appString(R.string.kadb_apk_export_single_only_suggestion),
                    )

            localFile.parentFile?.mkdirs()
            when (val pullResult = pull(apkPath, localFile)) {
                is AdbOperationResult.Success -> AdbOperationResult.Success(localFile)
                is AdbOperationResult.Failure ->
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_apk_export_failed),
                        suggestion = pullResult.suggestion,
                        cause = pullResult.cause,
                    )
            }
        }

    /**
     * 通过 `pm list packages` 查询远端应用列表（当轻量元数据探针不可用时作为兜底）。
     */
    suspend fun listPackages(): AdbOperationResult<List<AppInfo>> =
        withContext(Dispatchers.IO) {
            val client =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        appString(R.string.kadb_not_connected),
                        appString(R.string.kadb_connect_before_list_apps_suggestion),
                    )
            operationCatching {
                fun names(command: String): List<String> {
                    val result = client.shell(command)
                    check(result.exitCode == 0) { "Package listing failed" }
                    return result.output.lineSequence()
                        .filter { it.startsWith("package:") }
                        .map { it.removePrefix("package:").trim() }
                        .filter { it.isNotEmpty() }
                        .toList()
                }
                val disabled = names("pm list packages -d").toSet()
                val users = names("pm list packages -3").map { AppInfo(it, it, false, it !in disabled) }
                val system = names("pm list packages -s").map { AppInfo(it, it, true, it !in disabled) }
                AdbOperationResult.Success((users + system).sortedBy { it.packageName })
            }.getOrElse { error ->
                AdbOperationResult.Failure(
                    appString(R.string.kadb_list_apps_failed),
                    appString(R.string.kadb_list_apps_suggestion),
                    error,
                )
            }
        }

    /**
     * 通过 ADB Sync 协议列出远端指定目录的子项（自动解析符号链接目标类型）。
     */
    suspend fun listFiles(remotePath: String): AdbOperationResult<List<RemoteFileEntry>> =
        withContext(Dispatchers.IO) {
            val client =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        appString(R.string.kadb_not_connected),
                        appString(R.string.kadb_connect_before_list_apps_suggestion),
                    )
            val parent = remotePath.trimEnd('/').ifBlank { "/" }
            operationCatching {
                client.openSync().use { sync ->
                    val entries = sync.list(parent).filter { it.name != "." && it.name != ".." }
                    val result =
                        entries
                            .map { entry ->
                                check(entry.errorCode == null || entry.errorCode == 0) {
                                    "Cannot stat ${entry.name}: ${entry.errorCode}"
                                }
                                val path =
                                    if (parent == "/") "/${entry.name}" else "$parent/${entry.name}"
                                val mode =
                                    if (
                                        entry.mode and FileTypeMask == SymlinkTypeBits &&
                                            client.supportsFeature("stat_v2")
                                    ) {
                                        sync.statV2(path).mode
                                    } else {
                                        entry.mode
                                    }
                                RemoteFileEntry(
                                    name = entry.name,
                                    path = path,
                                    isDirectory = mode and FileTypeMask == DirectoryTypeBits,
                                    sizeBytes = entry.size,
                                )
                            }
                            .sortedWith(
                                compareBy<RemoteFileEntry> { !it.isDirectory }
                                    .thenBy { it.name.lowercase() },
                            )
                    AdbOperationResult.Success(result)
                }
            }
                .getOrElse { error ->
                    AdbOperationResult.Failure(
                        appString(R.string.kadb_list_dir_failed),
                        error.message ?: appString(R.string.kadb_list_dir_suggestion),
                        error,
                    )
                }
        }

    /**
     * 在远端设备上创建目录。
     */
    suspend fun makeDirectory(remotePath: String): AdbOperationResult<Unit> =
        runShellUnit(
            command = "mkdir ${shellQuote(remotePath)}",
            failureMessageRes = R.string.kadb_mkdir_failed,
            fallbackSuggestionRes = R.string.kadb_mkdir_suggestion,
        )

    /**
     * 删除远端设备上的文件或空目录。
     */
    suspend fun deleteFile(remotePath: String, isDirectory: Boolean): AdbOperationResult<Unit> =
        runShellUnit(
            command =
                if (isDirectory) "rmdir ${shellQuote(remotePath)}"
                else "rm -f ${shellQuote(remotePath)}",
            failureMessageRes = R.string.error_delete_failed,
            fallbackSuggestionRes = R.string.kadb_delete_suggestion,
        )

    /**
     * 重命名远端设备上的文件或目录。
     */
    suspend fun renameFile(remotePath: String, newName: String): AdbOperationResult<Unit> {
        val parent =
            remotePath.trimEnd('/').substringBeforeLast('/', missingDelimiterValue = "/")
        val target = if (parent == "/") "/$newName" else "$parent/$newName"
        return runShellUnit(
            command = "mv ${shellQuote(remotePath)} ${shellQuote(target)}",
            failureMessageRes = R.string.error_rename_failed,
            fallbackSuggestionRes = R.string.kadb_rename_suggestion,
        )
    }

    /**
     * 统一执行仅关注退出码的 Shell 操作并在失败时映射为本地化 [AdbOperationResult.Failure]。
     */
    private suspend fun runShellUnit(
        command: String,
        @StringRes failureMessageRes: Int,
        @StringRes fallbackSuggestionRes: Int,
    ): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            when (val result = shell(command)) {
                is AdbOperationResult.Failure -> result
                is AdbOperationResult.Success -> {
                    if (result.data.exitCode == 0) {
                        AdbOperationResult.Success(Unit)
                    } else {
                        AdbOperationResult.Failure(
                            message = appString(failureMessageRes),
                            suggestion =
                                result.data.errorOutput.ifBlank {
                                    appString(fallbackSuggestionRes)
                                },
                        )
                    }
                }
            }
        }

    /**
     * 将本地文件推送到远端指定路径，可选回调传输进度。
     */
    suspend fun push(
        localFile: File,
        remotePath: String,
        onProgress: ((transferred: Long, total: Long) -> Unit)? = null,
    ): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            val kadb =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        message = appString(R.string.kadb_not_connected),
                        suggestion = appString(R.string.kadb_connect_before_push_suggestion),
                    )

            operationCatching {
                val total = localFile.length()
                localFile.source().use { raw ->
                    val source =
                        if (onProgress == null) raw else CountingSource(raw, total, onProgress)
                    kadb.push(
                        source = source,
                        remotePath = remotePath,
                        mode = DefaultPushMode,
                        lastModifiedMs = localFile.lastModified(),
                    )
                }
                AdbOperationResult.Success(Unit)
            }
                .getOrElse { error ->
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_push_failed),
                        suggestion =
                            adbFailureSuggestion(
                                error = error,
                                fallback = appString(R.string.kadb_push_fallback_suggestion),
                            ),
                        cause = error,
                    )
                }
        }

    /**
     * 从远端设备拉取文件到本地路径。
     */
    suspend fun pull(remotePath: String, localFile: File): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            val kadb =
                activeKadb
                    ?: return@withContext AdbOperationResult.Failure(
                        message = appString(R.string.kadb_not_connected),
                        suggestion = appString(R.string.kadb_connect_before_pull_suggestion),
                    )

            operationCatching {
                kadb.pull(localFile, remotePath)
                AdbOperationResult.Success(Unit)
            }
                .getOrElse { error ->
                    AdbOperationResult.Failure(
                        message = appString(R.string.kadb_pull_failed),
                        suggestion = appString(R.string.kadb_pull_suggestion),
                        cause = error,
                    )
                }
        }

    /**
     * 在远端执行 `screencap -p` 截图并拉取至本地 [localFile]，完成后清理远端临时文件。
     */
    suspend fun captureScreenshot(localFile: File): AdbOperationResult<File> =
        withContext(Dispatchers.IO) {
            val remotePath =
                "/sdcard/Download/adb-manager-screenshot-${System.currentTimeMillis()}.png"
            when (val captureResult = shell("screencap -p $remotePath")) {
                is AdbOperationResult.Failure -> captureResult
                is AdbOperationResult.Success -> {
                    if (captureResult.data.exitCode != 0) {
                        return@withContext AdbOperationResult.Failure(
                            message = appString(R.string.kadb_screenshot_failed),
                            suggestion =
                                captureResult.data.errorOutput.ifBlank {
                                    appString(R.string.kadb_screenshot_suggestion)
                                },
                        )
                    }
                    localFile.parentFile?.mkdirs()
                    val pullResult = pull(remotePath, localFile)
                    shell("rm ${shellQuote(remotePath)}")
                    when (pullResult) {
                        is AdbOperationResult.Success -> AdbOperationResult.Success(localFile)
                        is AdbOperationResult.Failure -> pullResult
                    }
                }
            }
        }

    /**
     * 断开所有活跃连接并重置会话状态。
     */
    suspend fun disconnect() =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock { disconnectLocked() }
        }

    private fun disconnectLocked() {
        activeKadb?.close()
        activeKadb = null
        activeEndpoint = null
        sessionKind = AdbSessionKind.None
    }

    private fun disconnectAdbOnlyLocked() {
        activeKadb?.close()
        activeKadb = null
        activeEndpoint = null
        if (sessionKind == AdbSessionKind.Wifi || sessionKind == AdbSessionKind.UsbAdb) {
            sessionKind = AdbSessionKind.None
        }
    }

    /** 获取当前会话类型。 */
    fun sessionKind(): AdbSessionKind = sessionKind

    /** 判断指定 USB 设备名称是否为当前活跃的 USB ADB 或 USB Fastboot 设备。 */
    fun isActiveUsbDevice(deviceName: String): Boolean {
        return when (sessionKind) {
            AdbSessionKind.UsbAdb -> activeEndpoint == "usb-otg:$deviceName"
            AdbSessionKind.UsbFastboot -> activeEndpoint == "fastboot:$deviceName"
            AdbSessionKind.None,
            AdbSessionKind.Wifi -> false
        }
    }

    /** 标记当前会话切换为 USB Fastboot 模式。 */
    suspend fun markUsbFastbootSession(deviceName: String) =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                disconnectAdbOnlyLocked()
                activeEndpoint = "fastboot:$deviceName"
                sessionKind = AdbSessionKind.UsbFastboot
            }
        }

    /** 清除 USB Fastboot 会话状态标记。 */
    suspend fun clearUsbFastbootSession() =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                if (sessionKind == AdbSessionKind.UsbFastboot) {
                    activeEndpoint = null
                    sessionKind = AdbSessionKind.None
                }
            }
        }

    /** 获取当前连接的端点描述（如 `192.168.1.10:5555` 或 `usb-otg:...`）。 */
    fun currentEndpoint(): String? = activeEndpoint

    /**
     * 查询远端设备系统 SDK 版本号（Android 11 / API 30 及以上才支持 Scrcpy 官方音频转发）。
     */
    suspend fun currentDeviceSdkInt(): Int? =
        withContext(Dispatchers.IO) {
            when (val result = shell("getprop ro.build.version.sdk")) {
                is AdbOperationResult.Failure -> null
                is AdbOperationResult.Success -> {
                    result.data.output
                        .lineSequence()
                        .map { it.trim() }
                        .firstOrNull { it.isNotEmpty() }
                        ?.toIntOrNull()
                }
            }
        }

    /**
     * 获取当前可用于 Scrcpy 多路复用投屏的底层 Kadb 客户端实例。
     */
    suspend fun mirrorClient(): AdbOperationResult<Kadb> =
        sessionMutex.withLock {
            val client = activeKadb
            if (client == null) {
                AdbOperationResult.Failure(
                    message = appString(R.string.kadb_not_connected),
                    suggestion = appString(R.string.kadb_connect_before_mirror_suggestion),
                )
            } else {
                AdbOperationResult.Success(client)
            }
        }

    private fun parseResolution(output: String): String {
        return output
            .lineSequence()
            .firstOrNull { it.contains("Physical size") || it.contains("Override size") }
            ?.substringAfter(":")
            ?.trim()
            ?.ifBlank { null } ?: appString(R.string.unknown)
    }

    private fun parseBatteryLevel(output: String): String {
        val level =
            output
                .lineSequence()
                .firstOrNull { it.trim().startsWith("level:") }
                ?.substringAfter(":")
                ?.trim()

        return if (level.isNullOrBlank()) appString(R.string.unknown) else "$level%"
    }

    private fun parseApkPaths(output: String): List<String> {
        return output
            .lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:") }
            .filter { it.endsWith(".apk", ignoreCase = true) }
            .toList()
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    private companion object {
        const val DefaultPushMode = 420
        const val DefaultConnectTimeoutMillis = 10_000
        const val DefaultSocketTimeoutMillis = 30_000
        const val DefaultShellMaxOutputBytes = 1_000_000
        const val DefaultShellTimeoutMillis = 30_000L
        const val RebootTimeoutMillis = 10_000L
        const val ShellBufferSize = 8192
        const val LegacyTailWindowBytes = 128
        const val ShellV2Stdout = 1
        const val ShellV2Stderr = 2
        const val ShellV2Exit = 3
        const val FileTypeMask = 0xF000
        const val SymlinkTypeBits = 0xA000
        const val DirectoryTypeBits = 0x4000
    }
}
