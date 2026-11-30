package com.dreammryang.androidutils.flyadb.core.repository

import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.adb.FastbootOtgManager
import com.dreammryang.androidutils.flyadb.core.adb.KadbManager
import com.dreammryang.androidutils.flyadb.core.data.AppSettingsStore
import com.dreammryang.androidutils.flyadb.core.data.RecentDeviceStore
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticModule
import com.dreammryang.androidutils.flyadb.core.diagnostics.alsoLog
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.AdbLinkKind
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.ApkInstallOptions
import com.dreammryang.androidutils.flyadb.core.model.AppInfo
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.DeviceInfo
import com.dreammryang.androidutils.flyadb.core.model.FastbootDeviceSummary
import com.dreammryang.androidutils.flyadb.core.model.RebootMode
import com.dreammryang.androidutils.flyadb.core.model.RemoteFileEntry
import com.dreammryang.androidutils.flyadb.core.model.ShellCommandResult
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgHost
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgMode
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import okio.Source
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 统一协调 ADB / USB OTG / Fastboot 连接、设备信息、应用管理、文件传输与最近设备列表的业务仓库接口。
 */
interface AdbRepository {
    /** 最近连接与当前活跃设备列表流。 */
    val recentDevices: Flow<List<AdbDevice>>

    /** 当前已连接设备的硬件与系统信息流。 */
    val selectedDeviceInfo: Flow<DeviceInfo>

    /** 连接指定 IP 与端口的 Wi-Fi ADB 设备。 */
    suspend fun connect(host: String, port: Int): AdbOperationResult<String>

    /** 连接指定设备名的 USB OTG 设备（自动识别 ADB 或 Fastboot 模式）。 */
    suspend fun connectUsbOtg(deviceName: String): AdbOperationResult<String>

    /** 在当前 USB Fastboot 会话上执行一条原始 Fastboot 命令。 */
    suspend fun runFastbootCommand(command: String): AdbOperationResult<String>

    /** 按指定重启模式重启当前设备并断开会话。 */
    suspend fun reboot(mode: RebootMode, deviceId: String): AdbOperationResult<String>

    /** 读取当前 Fastboot 设备的变量摘要信息。 */
    suspend fun fastbootSummary(): AdbOperationResult<FastbootDeviceSummary>

    /** 使用 Android 11+ 无线调试配对码配对远端设备。 */
    suspend fun pair(host: String, port: Int, pairingCode: String): AdbOperationResult<Unit>

    /** 刷新当前连接设备的硬件与系统属性信息。 */
    suspend fun refreshDeviceInfo(): AdbOperationResult<DeviceInfo>

    /** 在远端设备执行 Shell 命令。 */
    suspend fun runShell(command: String, timeoutMillis: Long? = 30_000): AdbOperationResult<ShellCommandResult>

    /** 将本地 APK 文件安装到远端设备。 */
    suspend fun install(
        apkFile: File,
        options: ApkInstallOptions = ApkInstallOptions(),
        onProgress: ((transferred: Long, total: Long) -> Unit)? = null,
    ): AdbOperationResult<Unit>

    /** 通过 Okio [Source] 流式安装 APK 到远端设备。 */
    suspend fun install(
        source: Source,
        totalBytes: Long,
        targetName: String,
        options: ApkInstallOptions = ApkInstallOptions(),
        onProgress: ((transferred: Long, total: Long) -> Unit)? = null,
    ): AdbOperationResult<Unit>

    /** 将多个拆分 APK（Split APKs）安装到远端设备。 */
    suspend fun installMultiple(
        apkFiles: List<File>,
        targetName: String,
        options: ApkInstallOptions = ApkInstallOptions(),
    ): AdbOperationResult<Unit>

    /** 列出远端设备已安装的应用列表。 */
    suspend fun listPackages(): AdbOperationResult<List<AppInfo>>

    /** 启动远端设备上的指定应用。 */
    suspend fun launchApp(packageName: String): AdbOperationResult<Unit>

    /** 强制停止远端设备上的指定应用。 */
    suspend fun forceStopApp(packageName: String): AdbOperationResult<Unit>

    /** 启用或冻结（禁用）远端设备上的指定应用。 */
    suspend fun setAppEnabled(packageName: String, enabled: Boolean): AdbOperationResult<Unit>

    /** 导出远端设备应用的安装包到本地文件。 */
    suspend fun exportAppApk(packageName: String, localFile: File): AdbOperationResult<File>

    /** 从远端设备卸载指定应用。 */
    suspend fun uninstall(packageName: String): AdbOperationResult<Unit>

    /** 列出远端指定目录的文件与子目录。 */
    suspend fun listFiles(remotePath: String): AdbOperationResult<List<RemoteFileEntry>>

    /** 在远端设备上创建目录。 */
    suspend fun makeDirectory(remotePath: String): AdbOperationResult<Unit>

    /** 删除远端设备上的文件或空目录。 */
    suspend fun deleteFile(remotePath: String, isDirectory: Boolean): AdbOperationResult<Unit>

    /** 重命名远端设备上的文件或目录。 */
    suspend fun renameFile(remotePath: String, newName: String): AdbOperationResult<Unit>

    /** 推送本地文件到远端指定路径。 */
    suspend fun push(
        localFile: File,
        remotePath: String,
        onProgress: ((transferred: Long, total: Long) -> Unit)? = null,
    ): AdbOperationResult<Unit>

    /** 从远端拉取文件到本地路径。 */
    suspend fun pull(remotePath: String, localFile: File): AdbOperationResult<Unit>

    /** 截取远端设备屏幕并保存至本地文件。 */
    suspend fun captureScreenshot(localFile: File): AdbOperationResult<File>

    /** 断开当前活跃的 ADB / Fastboot 会话。 */
    suspend fun disconnect()

    /** 从最近连接记录中移除指定设备。 */
    suspend fun removeRecentDevice(id: String)

    /** 恢复一条已移除的最近 Wi-Fi 设备记录。 */
    suspend fun restoreRecentDevice(device: AdbDevice)

    /** 更新最近连接设备的自定义别名。 */
    suspend fun updateRecentDeviceAlias(id: String, alias: String)

    /** 设置最近连接设备的置顶状态。 */
    suspend fun setRecentDevicePinned(id: String, pinned: Boolean)

    /** 获取当前会话的传输类型。 */
    fun sessionKind(): AdbSessionKind

    /** 判断指定 USB 设备名称是否为当前活跃会话设备。 */
    fun isActiveUsbDevice(deviceName: String): Boolean
}

/**
 * [AdbRepository] 的默认实现，协调 [KadbManager]、[FastbootOtgManager]、[UsbOtgHost]、
 * 本地持久化存储与诊断日志。
 */
class DefaultAdbRepository(
    private val kadbManager: KadbManager,
    private val fastbootOtgManager: FastbootOtgManager,
    private val usbOtgHost: UsbOtgHost,
    private val recentDeviceStore: RecentDeviceStore,
    private val settingsStore: AppSettingsStore,
) : AdbRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val connectionMutex = Mutex()
    private val recentDeviceState = MutableStateFlow(emptyList<AdbDevice>())
    private val deviceInfoState = MutableStateFlow(DeviceInfo())

    override val recentDevices: Flow<List<AdbDevice>> = recentDeviceState.asStateFlow()
    override val selectedDeviceInfo: Flow<DeviceInfo> = deviceInfoState.asStateFlow()

    init {
        scope.launch {
            recentDeviceStore.devices.collect { devices ->
                connectionMutex.withLock {
                    val connectedIds =
                        recentDeviceState.value
                            .filter { it.connectionState == ConnectionState.Connected }
                            .map { it.id }
                            .toSet()
                    val activeUsb =
                        recentDeviceState.value.filter {
                            it.linkKind == AdbLinkKind.UsbOtg &&
                                it.connectionState == ConnectionState.Connected
                        }
                    recentDeviceState.value =
                        activeUsb +
                            devices.map { device ->
                                if (device.id in connectedIds) {
                                    device.copy(connectionState = ConnectionState.Connected)
                                } else {
                                    device
                                }
                            }.sortedWith(
                                compareByDescending<AdbDevice> { it.connectionState == ConnectionState.Connected }
                                    .thenByDescending { it.pinned },
                            )
                }
            }
        }
    }

    /** 连接 Wi-Fi ADB 设备并在成功后持久化最近记录与读取设备信息。 */
    override suspend fun connect(host: String, port: Int): AdbOperationResult<String> =
        connectionMutex.withLock {
            disconnectLocked()
            val settings = settingsStore.settings.first()
            val result =
                kadbManager.connect(
                    host = host,
                    port = port,
                    connectTimeoutMillis = settings.connectionTimeoutSeconds * 1_000,
                    socketTimeoutMillis = settings.commandTimeoutSeconds * 1_000,
                )
            if (result is AdbOperationResult.Success) {
                persistConnectedDevice(
                    AdbDevice(
                        id = "$host:$port",
                        name = appString(R.string.repo_device_name_android),
                        host = host,
                        port = port,
                        connectionState = ConnectionState.Connected,
                        linkKind = AdbLinkKind.Wifi,
                    ),
                )
            }
            return@withLock result.logFailure(DiagnosticModule.WifiAdb, "连接设备", "$host:$port")
        }

    /** 连接 USB OTG 设备（自动分发至 ADB 或 Fastboot 通道）。 */
    override suspend fun connectUsbOtg(deviceName: String): AdbOperationResult<String> =
        connectionMutex.withLock {
            val device =
                usbOtgHost.getDevice(deviceName)
                    ?: return@withLock AdbOperationResult.Failure(
                        message = appString(R.string.repo_usb_device_disconnected),
                        suggestion = appString(R.string.repo_usb_device_disconnected_suggestion),
                    )
            if (!usbOtgHost.hasPermission(device)) {
                return@withLock AdbOperationResult.Failure(
                    message = appString(R.string.repo_usb_permission_missing),
                    suggestion = appString(R.string.repo_usb_permission_missing_suggestion),
                )
            }

            disconnectLocked()
            val settings = settingsStore.settings.first()
            val mode =
                usbOtgHost.attachments.value.firstOrNull { it.deviceName == deviceName }?.mode
                    ?: return@withLock AdbOperationResult.Failure(
                        message = appString(R.string.repo_usb_mode_unknown),
                        suggestion = appString(R.string.repo_usb_mode_unknown_suggestion),
                    )

            val result =
                when (mode) {
                    UsbOtgMode.Adb ->
                        kadbManager.connectUsb(
                            usbManager = usbOtgHost.usbManager(),
                            device = device,
                            connectTimeoutMillis = settings.connectionTimeoutSeconds * 1_000,
                            socketTimeoutMillis = settings.commandTimeoutSeconds * 1_000,
                        )
                    UsbOtgMode.Fastboot ->
                        fastbootOtgManager.connect(
                            usbManager = usbOtgHost.usbManager(),
                            device = device,
                        )
                }

            if (result is AdbOperationResult.Success) {
                when (mode) {
                    UsbOtgMode.Adb ->
                        persistConnectedDevice(
                            AdbDevice(
                                id = "usb-otg:$deviceName",
                                name = appString(R.string.repo_device_name_usb),
                                host = "usb-otg",
                                port = 0,
                                connectionState = ConnectionState.Connected,
                                linkKind = AdbLinkKind.UsbOtg,
                            ),
                        )
                    UsbOtgMode.Fastboot -> {
                        kadbManager.markUsbFastbootSession(deviceName)
                        persistConnectedDevice(
                            AdbDevice(
                                id = "fastboot:$deviceName",
                                name = appString(R.string.repo_device_name_fastboot),
                                host = "fastboot",
                                port = 0,
                                connectionState = ConnectionState.Connected,
                                linkKind = AdbLinkKind.UsbOtg,
                            ),
                        )
                    }
                }
            }

            return@withLock result.logFailure(DiagnosticModule.UsbOtg, "USB OTG 连接", deviceName)
        }

    /** 在当前 Fastboot 会话上执行命令并记录诊断日志。 */
    override suspend fun runFastbootCommand(command: String): AdbOperationResult<String> =
        withFastbootSession(expectedSession = null) {
            fastbootOtgManager
                .sendCommand(command)
                .logFailure(DiagnosticModule.Fastboot, "Fastboot 命令", command.take(80))
        }

    /** 在校验会话 ID 一致后执行指定 Fastboot 命令。 */
    suspend fun fastbootCommand(command: String, expectedSession: String): AdbOperationResult<String> =
        withFastbootSession(expectedSession) {
            fastbootOtgManager.sendCommand(command)
        }

    /** 在校验会话 ID 一致后执行 Fastboot 镜像刷写/启动/暂存操作。 */
    suspend fun fastbootImage(
        action: String,
        partition: String,
        stream: FileInputStream,
        size: Long,
        maxChunkSize: Long?,
        expectedSession: String,
        onProgress: (Long, Long) -> Unit,
    ): AdbOperationResult<String> =
        withFastbootSession(expectedSession) {
            fastbootOtgManager.image(action, partition, stream, size, maxChunkSize, expectedSession, onProgress)
        }

    /** 在校验会话 ID 一致后执行 Fastboot 分区回读或数据拉取操作。 */
    suspend fun fastbootPull(
        action: String,
        partition: String,
        file: File,
        expectedSession: String,
        onProgress: (Long, Long) -> Unit,
    ): AdbOperationResult<String> =
        withFastbootSession(expectedSession) {
            fastbootOtgManager.pull(action, partition, file, expectedSession, onProgress)
        }

    /** 在互斥锁内统一校验 Fastboot 会话状态（及可选的会话令牌），并在结束后清理已关闭的 Fastboot 会话。 */
    private suspend inline fun <T> withFastbootSession(
        expectedSession: String?,
        block: () -> AdbOperationResult<T>,
    ): AdbOperationResult<T> =
        connectionMutex.withLock {
            val sessionMismatch =
                expectedSession != null && fastbootOtgManager.currentSessionId() != expectedSession
            if (kadbManager.sessionKind() != AdbSessionKind.UsbFastboot || sessionMismatch) {
                return@withLock AdbOperationResult.Failure(
                    message = appString(R.string.repo_not_fastboot),
                    suggestion = appString(R.string.fastboot_connect_via_usb_otg_suggestion),
                )
            }
            try {
                block()
            } finally {
                clearClosedFastbootSession()
            }
        }

    /** 按指定模式重启当前已连接设备，成功后断开本地连接状态。 */
    override suspend fun reboot(mode: RebootMode, deviceId: String): AdbOperationResult<String> =
        connectionMutex.withLock {
            if (recentDeviceState.value.none { it.id == deviceId && it.connectionState == ConnectionState.Connected }) {
                return@withLock AdbOperationResult.Failure(
                    appString(R.string.kadb_not_connected),
                    appString(R.string.kadb_connect_before_shell_suggestion),
                )
            }
            val result =
                when (kadbManager.sessionKind()) {
                    AdbSessionKind.UsbFastboot -> fastbootOtgManager.sendCommand(mode.fastbootCommand)
                    AdbSessionKind.Wifi, AdbSessionKind.UsbAdb -> kadbManager.reboot(mode.adbTarget)
                    AdbSessionKind.None ->
                        return@withLock AdbOperationResult.Failure(
                            appString(R.string.kadb_not_connected),
                            appString(R.string.kadb_connect_before_shell_suggestion),
                        )
                }
            if (result is AdbOperationResult.Success) {
                withContext(NonCancellable) { disconnectLocked() }
            } else {
                clearClosedFastbootSession()
            }
            result
        }

    /** 读取 Fastboot 设备摘要变量。 */
    override suspend fun fastbootSummary(): AdbOperationResult<FastbootDeviceSummary> =
        connectionMutex.withLock {
            try {
                fastbootOtgManager.readSummary().logFailure(DiagnosticModule.Fastboot, "读取设备摘要")
            } finally {
                clearClosedFastbootSession()
            }
        }

    private suspend fun clearClosedFastbootSession() {
        if (
            kadbManager.sessionKind() == AdbSessionKind.UsbFastboot &&
                fastbootOtgManager.currentDeviceName() == null
        ) {
            withContext(NonCancellable) { disconnectLocked() }
        }
    }

    /** 执行无线调试配对并记录失败日志。 */
    override suspend fun pair(
        host: String,
        port: Int,
        pairingCode: String,
    ): AdbOperationResult<Unit> =
        kadbManager
            .pair(host, port, pairingCode)
            .logFailure(DiagnosticModule.Pairing, "无线配对", "$host:$port")

    /** 加锁刷新当前连接设备的系统详情。 */
    override suspend fun refreshDeviceInfo(): AdbOperationResult<DeviceInfo> =
        connectionMutex.withLock {
            refreshDeviceInfoLocked()
        }

    private suspend fun refreshDeviceInfoLocked(): AdbOperationResult<DeviceInfo> {
        if (kadbManager.sessionKind() == AdbSessionKind.UsbFastboot) {
            return AdbOperationResult.Failure(
                message = appString(R.string.repo_fastboot_no_device_info),
                suggestion = appString(R.string.repo_fastboot_no_device_info_suggestion),
            )
        }
        val result = kadbManager.fetchDeviceInfo()
        if (result is AdbOperationResult.Success) {
            deviceInfoState.value = result.data
        } else {
            deviceInfoState.value = DeviceInfo()
            markConnectedDevices(ConnectionState.Offline)
        }
        return result.logFailure(DiagnosticModule.WifiAdb, "刷新设备信息")
    }

    /** 在非 Fastboot 会话下执行 ADB Shell 命令。 */
    override suspend fun runShell(command: String, timeoutMillis: Long?): AdbOperationResult<ShellCommandResult> {
        if (kadbManager.sessionKind() == AdbSessionKind.UsbFastboot) {
            return AdbOperationResult.Failure(
                message = appString(R.string.repo_fastboot_no_shell),
                suggestion = appString(R.string.repo_fastboot_no_shell_suggestion),
            )
        }
        return kadbManager
            .shell(command, timeoutMillis = timeoutMillis)
            .logFailure(DiagnosticModule.Shell, "执行 Shell", command.take(80))
    }

    /** 安装本地 APK 文件。 */
    override suspend fun install(
        apkFile: File,
        options: ApkInstallOptions,
        onProgress: ((transferred: Long, total: Long) -> Unit)?,
    ): AdbOperationResult<Unit> =
        kadbManager
            .install(apkFile, options, onProgress)
            .logFailure(DiagnosticModule.Install, "安装 APK", apkFile.name)

    /** 通过 Okio [Source] 流式安装 APK。 */
    override suspend fun install(
        source: Source,
        totalBytes: Long,
        targetName: String,
        options: ApkInstallOptions,
        onProgress: ((transferred: Long, total: Long) -> Unit)?,
    ): AdbOperationResult<Unit> =
        kadbManager
            .install(source, totalBytes, options, onProgress)
            .logFailure(DiagnosticModule.Install, "安装 APK", targetName)

    /** 安装多包 APK（Split APKs）。 */
    override suspend fun installMultiple(
        apkFiles: List<File>,
        targetName: String,
        options: ApkInstallOptions,
    ): AdbOperationResult<Unit> =
        kadbManager
            .installMultiple(apkFiles, options)
            .logFailure(DiagnosticModule.Install, "安装 Split APK", targetName)

    /** 查询远端设备包名列表。 */
    override suspend fun listPackages(): AdbOperationResult<List<AppInfo>> = kadbManager.listPackages()

    /** 启动远端指定应用。 */
    override suspend fun launchApp(packageName: String): AdbOperationResult<Unit> =
        kadbManager
            .launchApp(packageName)
            .logFailure(DiagnosticModule.Apps, "启动应用", packageName)

    /** 强行停止远端指定应用。 */
    override suspend fun forceStopApp(packageName: String): AdbOperationResult<Unit> =
        kadbManager
            .forceStopApp(packageName)
            .logFailure(DiagnosticModule.Apps, "停止应用", packageName)

    /** 启用或冻结远端指定应用。 */
    override suspend fun setAppEnabled(
        packageName: String,
        enabled: Boolean,
    ): AdbOperationResult<Unit> =
        kadbManager
            .setAppEnabled(packageName, enabled)
            .logFailure(DiagnosticModule.Apps, if (enabled) "启用应用" else "冻结应用", packageName)

    /** 导出远端指定应用 APK。 */
    override suspend fun exportAppApk(
        packageName: String,
        localFile: File,
    ): AdbOperationResult<File> =
        kadbManager
            .exportAppApk(packageName, localFile)
            .logFailure(DiagnosticModule.Apps, "导出 APK", packageName)

    /** 卸载远端指定应用。 */
    override suspend fun uninstall(packageName: String): AdbOperationResult<Unit> =
        kadbManager
            .uninstall(packageName)
            .logFailure(DiagnosticModule.Apps, "卸载应用", packageName)

    /** 列出远端目录项。 */
    override suspend fun listFiles(remotePath: String): AdbOperationResult<List<RemoteFileEntry>> =
        kadbManager
            .listFiles(remotePath)
            .logFailure(DiagnosticModule.Files, "读取目录", remotePath)

    /** 创建远端目录。 */
    override suspend fun makeDirectory(remotePath: String): AdbOperationResult<Unit> =
        kadbManager
            .makeDirectory(remotePath)
            .logFailure(DiagnosticModule.Files, "新建文件夹", remotePath)

    /** 删除远端文件或目录。 */
    override suspend fun deleteFile(
        remotePath: String,
        isDirectory: Boolean,
    ): AdbOperationResult<Unit> =
        kadbManager
            .deleteFile(remotePath, isDirectory)
            .logFailure(DiagnosticModule.Files, if (isDirectory) "删除目录" else "删除文件", remotePath)

    /** 重命名远端文件或目录。 */
    override suspend fun renameFile(remotePath: String, newName: String): AdbOperationResult<Unit> =
        kadbManager
            .renameFile(remotePath, newName)
            .logFailure(DiagnosticModule.Files, "重命名", remotePath)

    /** 推送本地文件到远端设备。 */
    override suspend fun push(
        localFile: File,
        remotePath: String,
        onProgress: ((transferred: Long, total: Long) -> Unit)?,
    ): AdbOperationResult<Unit> =
        kadbManager
            .push(localFile, remotePath, onProgress)
            .logFailure(DiagnosticModule.Files, "推送文件", remotePath)

    /** 从远端拉取文件到本地。 */
    override suspend fun pull(remotePath: String, localFile: File): AdbOperationResult<Unit> =
        kadbManager
            .pull(remotePath, localFile)
            .logFailure(DiagnosticModule.Files, "拉取文件", remotePath)

    /** 抓取远端屏幕截图。 */
    override suspend fun captureScreenshot(localFile: File): AdbOperationResult<File> =
        kadbManager
            .captureScreenshot(localFile)
            .logFailure(DiagnosticModule.Screenshot, "截图")

    /** 断开所有活跃连接。 */
    override suspend fun disconnect() = connectionMutex.withLock { disconnectLocked() }

    /** 移除一条最近设备记录。 */
    override suspend fun removeRecentDevice(id: String) {
        recentDeviceStore.remove(id)
    }

    /** 恢复一条最近 Wi-Fi 设备记录。 */
    override suspend fun restoreRecentDevice(device: AdbDevice) {
        if (device.linkKind == AdbLinkKind.Wifi) {
            recentDeviceStore.upsert(device.copy(connectionState = ConnectionState.Disconnected))
        }
    }

    /** 更新最近设备别名。 */
    override suspend fun updateRecentDeviceAlias(id: String, alias: String) {
        recentDeviceStore.updateAlias(id, alias)
    }

    /** 设置最近设备置顶状态。 */
    override suspend fun setRecentDevicePinned(id: String, pinned: Boolean) {
        recentDeviceStore.setPinned(id, pinned)
    }

    private suspend fun disconnectLocked() {
        kadbManager.disconnect()
        fastbootOtgManager.disconnect()
        kadbManager.clearUsbFastbootSession()
        val next =
            recentDeviceState.value
                .filter { it.linkKind == AdbLinkKind.Wifi }
                .map { it.copy(connectionState = ConnectionState.Disconnected) }
                .sortedByDescending { it.pinned }
        recentDeviceState.value = next
        deviceInfoState.value = DeviceInfo()
    }

    /** 返回当前会话类型。 */
    override fun sessionKind(): AdbSessionKind = kadbManager.sessionKind()

    /** 判断指定 USB 设备是否为当前活跃会话设备。 */
    override fun isActiveUsbDevice(deviceName: String): Boolean {
        return kadbManager.isActiveUsbDevice(deviceName) ||
            fastbootOtgManager.currentDeviceName() == deviceName
    }

    /**
     * 更新并持久化已连接设备信息；若是 ADB 设备则顺带拉取品牌型号刷新设备展示名称。
     */
    private suspend fun persistConnectedDevice(connectedDevice: AdbDevice) {
        val existing = recentDeviceState.value.firstOrNull { it.id == connectedDevice.id }
        val mergedDevice =
            connectedDevice.copy(
                alias = connectedDevice.alias.ifBlank { existing?.alias.orEmpty() },
                pinned = connectedDevice.pinned || (existing?.pinned == true),
            )
        recentDeviceState.value = upsertRecentDevice(mergedDevice)

        val unknown = appString(R.string.unknown)
        if (mergedDevice.linkKind == AdbLinkKind.Wifi || mergedDevice.host == "usb-otg") {
            val infoResult = refreshDeviceInfoLocked()
            if (infoResult is AdbOperationResult.Success) {
                val deviceName =
                    listOf(infoResult.data.brand, infoResult.data.model)
                        .filter { it != unknown }
                        .joinToString(" ")
                        .ifBlank { appString(R.string.repo_device_name_android) }

                if (mergedDevice.linkKind == AdbLinkKind.Wifi) {
                    val serial = infoResult.data.serial.trim().takeIf { it.isNotBlank() && it != unknown }
                    val stableId = if (serial != null) "wifi:$serial" else "wifi:${mergedDevice.host}"
                    val obsoleteIds =
                        recentDeviceState.value
                            .filter {
                                it.id != stableId &&
                                    (
                                        it.id == mergedDevice.id ||
                                            (it.linkKind == AdbLinkKind.Wifi &&
                                                !it.id.startsWith("wifi:") &&
                                                it.host == mergedDevice.host)
                                    )
                            }
                            .mapTo(mutableSetOf()) { it.id }
                    val idsToMerge = obsoleteIds + stableId
                    val candidates = recentDeviceState.value.filter { it.id in idsToMerge }
                    val primaryExisting = candidates.firstOrNull { it.id == stableId }
                    val mergedAlias =
                        mergedDevice.alias.ifBlank {
                            primaryExisting?.alias?.takeIf(String::isNotBlank)
                                ?: candidates.firstNotNullOfOrNull { it.alias.takeIf(String::isNotBlank) }.orEmpty()
                        }
                    val mergedPinned = mergedDevice.pinned || candidates.any { it.pinned }
                    val namedDevice =
                        mergedDevice.copy(
                            id = stableId,
                            name = deviceName,
                            alias = mergedAlias,
                            pinned = mergedPinned,
                        )
                    saveDeviceState(namedDevice, replaceIds = obsoleteIds)
                } else {
                    val latestExisting = recentDeviceState.value.firstOrNull { it.id == mergedDevice.id }
                    val namedDevice =
                        mergedDevice.copy(
                            name = deviceName,
                            alias = latestExisting?.alias ?: mergedDevice.alias,
                            pinned = latestExisting?.pinned ?: mergedDevice.pinned,
                        )
                    saveDeviceState(namedDevice)
                }
            } else if (mergedDevice.linkKind == AdbLinkKind.Wifi) {
                recentDeviceStore.upsert(mergedDevice.copy(connectionState = ConnectionState.Disconnected))
            }
        }
    }

    /**
     * 更新内存中的最近设备列表并将 Wi-Fi 设备写入持久化存储。
     */
    private suspend fun saveDeviceState(
        device: AdbDevice,
        replaceIds: Set<String> = emptySet(),
    ) {
        recentDeviceState.value = upsertRecentDevice(device, replaceIds)
        if (device.linkKind == AdbLinkKind.Wifi) {
            recentDeviceStore.upsert(
                device = device.copy(connectionState = ConnectionState.Disconnected),
                replaceIds = replaceIds,
            )
        }
    }

    private fun upsertRecentDevice(
        device: AdbDevice,
        replaceIds: Set<String> = emptySet(),
    ): List<AdbDevice> {
        val excludedIds = replaceIds + device.id
        val activeUsb =
            recentDeviceState.value.filter {
                it.linkKind == AdbLinkKind.UsbOtg &&
                    it.id !in excludedIds &&
                    it.connectionState == ConnectionState.Connected
            }
        val wifiOthers =
            recentDeviceState.value.filter { it.id !in excludedIds && it.linkKind == AdbLinkKind.Wifi }
        return if (device.linkKind == AdbLinkKind.UsbOtg) {
            listOf(device) +
                activeUsb +
                wifiOthers.sortedByDescending { it.pinned }.take(RecentDeviceStore.MaxRecentDevices)
        } else {
            activeUsb +
                (listOf(device) + wifiOthers)
                    .sortedWith(
                        compareByDescending<AdbDevice> { it.connectionState == ConnectionState.Connected }
                            .thenByDescending { it.pinned },
                    )
                    .take(RecentDeviceStore.MaxRecentDevices)
        }
    }

    private fun markConnectedDevices(connectionState: ConnectionState) {
        recentDeviceState.value =
            recentDeviceState.value.map { device ->
                if (device.connectionState == ConnectionState.Connected) {
                    device.copy(connectionState = connectionState)
                } else {
                    device
                }
            }
    }
}

private fun <T> AdbOperationResult<T>.logFailure(
    module: DiagnosticModule,
    operation: String,
    target: String? = null,
): AdbOperationResult<T> {
    if (this is AdbOperationResult.Failure) {
        alsoLog(module, operation, target)
    }
    return this
}
