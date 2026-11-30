package com.dreammryang.androidutils.flyadb.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.data.AppSettingsStore
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsDiscovery
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.AdbLinkKind
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.DeviceInfo
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.model.RebootMode
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgAttachment
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgMode
import com.dreammryang.androidutils.flyadb.core.usb.UsbPermissionEvent
import com.dreammryang.androidutils.flyadb.core.validation.NetworkInputValidator
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 首页（连接页）UI 状态快照。
 */
data class HomeUiState(
    val endpoint: String = "",
    val defaultPort: Int = 5555,
    val activeDevice: AdbDevice? = null,
    val activeDeviceInfo: DeviceInfo = DeviceInfo(),
    val sessionKind: AdbSessionKind = AdbSessionKind.None,
    val recentDevices: List<AdbDevice> = emptyList(),
    val usbAttachments: List<UsbOtgAttachment> = emptyList(),
    val endpointError: String? = null,
    val connectEnabled: Boolean = false,
    val canDisconnect: Boolean = false,
    val operationStatus: OperationStatus = OperationStatus.Idle,
    val connectingUsbDeviceName: String? = null,
)

/**
 * 首页 ViewModel：管理 Wi-Fi ADB 手动/历史/mDNS 连接、USB OTG 授权与直连、设备重启及断开。
 */
class HomeViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
    private val settingsStore: AppSettingsStore = CoreServices.settingsStore,
    private val mdnsDiscovery: AdbMdnsDiscovery = CoreServices.adbMdnsDiscovery,
) : ViewModel() {
    private val state = MutableStateFlow(HomeUiState())

    /** 首页 UI 状态流。 */
    val uiState: StateFlow<HomeUiState> = state.asStateFlow()
    private var defaultPort: Int = 5555

    private var connectionJob: Job? = null

    init {
        viewModelScope.launch {
            adbRepository.recentDevices.collect { devices ->
                val active = devices.firstOrNull { it.connectionState == ConnectionState.Connected }
                val kind = adbRepository.sessionKind()
                state.update { snapshot ->
                    snapshot.copy(
                        activeDevice = active,
                        sessionKind = kind,
                        recentDevices = devices.filter { it.linkKind == AdbLinkKind.Wifi },
                        canDisconnect = active != null || kind != AdbSessionKind.None,
                    )
                }
            }
        }
        viewModelScope.launch {
            adbRepository.selectedDeviceInfo.collect { info ->
                state.update { it.copy(activeDeviceInfo = info) }
            }
        }
        viewModelScope.launch {
            CoreServices.usbOtgHost.attachments.collect { attachments ->
                state.update { it.copy(usbAttachments = attachments) }
            }
        }
        viewModelScope.launch {
            CoreServices.usbOtgActions.events.collect { event ->
                when (event) {
                    is UsbPermissionEvent.Granted -> {
                        if (state.value.connectingUsbDeviceName == event.deviceName) {
                            connectUsbOtg(event.deviceName)
                        }
                    }
                    is UsbPermissionEvent.Denied -> {
                        if (state.value.connectingUsbDeviceName == event.deviceName) {
                            state.update {
                                it.copy(
                                    connectingUsbDeviceName = null,
                                    connectEnabled = validateForm(it.endpoint, defaultPort).isValid,
                                    operationStatus =
                                        OperationStatus.Failed(
                                            text = appString(R.string.home_usb_permission_denied),
                                            suggestion = appString(R.string.home_usb_permission_hint),
                                        ),
                                )
                            }
                        }
                    }
                    is UsbPermissionEvent.Detached -> onUsbDeviceDetached(event.deviceName)
                }
            }
        }
        refreshUsbDevices()
    }

    /** 刷新当前接入的 USB OTG 设备列表。 */
    fun refreshUsbDevices() {
        CoreServices.usbOtgActions.refresh()
    }

    /** 处理连接地址输入框内容变更。 */
    fun onEndpointChanged(value: String) {
        updateForm(value)
    }

    /** 选中最近设备：填充地址并在未连接时立即尝试连接（支持 mDNS 端口回退发现）。 */
    fun onRecentDeviceSelected(device: AdbDevice) {
        val target = "${device.host}:${device.port}"
        updateForm(target)
        if (device.connectionState != ConnectionState.Connected) {
            connectEndpoint(
                host = device.host,
                port = device.port,
                allowMdnsFallback = device.linkKind == AdbLinkKind.Wifi,
            )
        }
    }

    /** 仅将最近设备的 `host:port` 填充到输入框。 */
    fun onRecentDeviceFillInput(device: AdbDevice) {
        updateForm("${device.host}:${device.port}")
    }

    /** 移除指定的最近连接设备记录。 */
    fun onRemoveRecentDevice(device: AdbDevice) {
        viewModelScope.launch { adbRepository.removeRecentDevice(device.id) }
    }

    /** 恢复被误删的最近连接设备记录。 */
    fun onRestoreRecentDevice(device: AdbDevice) {
        viewModelScope.launch { adbRepository.restoreRecentDevice(device) }
    }

    /** 更新最近连接设备的自定义别名。 */
    fun onUpdateDeviceAlias(deviceId: String, alias: String) {
        viewModelScope.launch { adbRepository.updateRecentDeviceAlias(deviceId, alias) }
    }

    /** 切换最近连接设备的置顶状态。 */
    fun onToggleDevicePin(device: AdbDevice) {
        viewModelScope.launch { adbRepository.setRecentDevicePinned(device.id, !device.pinned) }
    }

    /** 按指定模式重启当前已连接设备。 */
    fun onRebootActiveDevice(mode: RebootMode) {
        val active = state.value.activeDevice ?: return
        state.update {
            it.copy(operationStatus = OperationStatus.Running(appString(R.string.device_rebooting)))
        }
        viewModelScope.launch {
            when (val result = adbRepository.reboot(mode, active.id)) {
                is AdbOperationResult.Success -> {
                    state.update {
                        it.copy(
                            operationStatus = OperationStatus.Success(appString(R.string.fastboot_reboot_sent)),
                        )
                    }
                }
                is AdbOperationResult.Failure -> {
                    state.update {
                        it.copy(
                            operationStatus = OperationStatus.Failed(result.message, result.suggestion),
                        )
                    }
                }
            }
        }
    }

    /** 从发现页回填目标端点并立即触发连接。 */
    fun onDiscoveredEndpointSelected(host: String, port: Int) {
        updateForm("$host:$port")
        onConnectClicked()
    }

    /** 配对成功后自动填充目标主机 IP 并提示用户。 */
    fun onPairedHostPrepared(host: String) {
        val current = state.value
        val port = NetworkInputValidator.endpoint(current.endpoint, defaultPort).port ?: defaultPort
        updateForm("$host:$port")
        state.update {
            it.copy(
                operationStatus = OperationStatus.Success(appString(R.string.home_pairing_success_ip_filled)),
            )
        }
    }

    /** 断开当前活跃连接或取消正在进行的连接尝试。 */
    fun onDisconnectClicked() {
        connectionJob?.cancel()
        viewModelScope.launch {
            adbRepository.disconnect()
            state.update {
                it.copy(
                    canDisconnect = false,
                    activeDevice = null,
                    sessionKind = AdbSessionKind.None,
                    connectingUsbDeviceName = null,
                    operationStatus = OperationStatus.Idle,
                )
            }
        }
    }

    /** 校验输入端点并启动 Wi-Fi ADB 连接。 */
    fun onConnectClicked() {
        val current = state.value
        val validation = validateForm(current.endpoint, defaultPort)
        if (!validation.isValid) {
            state.update {
                it.copy(
                    endpointError = validation.error,
                    connectEnabled = false,
                    operationStatus =
                        OperationStatus.Failed(
                            text = appString(R.string.home_cannot_connect),
                            suggestion = appString(R.string.home_check_ip_port),
                        ),
                )
            }
            return
        }

        state.update { it.copy(endpointError = validation.error) }
        connectEndpoint(
            host = validation.host,
            port = requireNotNull(validation.port),
            allowMdnsFallback = false,
        )
    }

    /**
     * 连接指定 Wi-Fi ADB 端点；当历史记录端口失效且允许 mDNS 回退时，自动查询设备最新无线调试端口重试。
     */
    private fun connectEndpoint(
        host: String,
        port: Int,
        allowMdnsFallback: Boolean,
    ) {
        state.update {
            it.copy(
                connectEnabled = false,
                operationStatus =
                    OperationStatus.Running(appString(R.string.home_connecting, host, port.toString())),
            )
        }

        connectionJob?.cancel()
        connectionJob =
            viewModelScope.launch {
                val firstResult = adbRepository.connect(host, port)
                val finalResult =
                    if (firstResult is AdbOperationResult.Failure && allowMdnsFallback) {
                        state.update {
                            it.copy(
                                operationStatus = OperationStatus.Running(appString(R.string.pairing_finding_port)),
                            )
                        }
                        val discoveredPort = mdnsDiscovery.findConnectPort(host)
                        if (discoveredPort != null && discoveredPort != port) {
                            updateForm("$host:$discoveredPort")
                            state.update {
                                it.copy(
                                    connectEnabled = false,
                                    operationStatus =
                                        OperationStatus.Running(
                                            appString(R.string.home_connecting, host, discoveredPort.toString()),
                                        ),
                                )
                            }
                            adbRepository.connect(host, discoveredPort)
                        } else {
                            firstResult
                        }
                    } else {
                        firstResult
                    }

                when (finalResult) {
                    is AdbOperationResult.Success -> {
                        state.update {
                            it.copy(
                                connectEnabled = validateForm(it.endpoint, defaultPort).isValid,
                                canDisconnect = true,
                                sessionKind = adbRepository.sessionKind(),
                                operationStatus =
                                    OperationStatus.Success(
                                        appString(R.string.home_connect_success, finalResult.data),
                                    ),
                            )
                        }
                    }
                    is AdbOperationResult.Failure -> {
                        state.update {
                            it.copy(
                                connectEnabled = validateForm(it.endpoint, defaultPort).isValid,
                                operationStatus = OperationStatus.Failed(finalResult.message, finalResult.suggestion),
                            )
                        }
                    }
                }
            }
    }

    /** 点击连接 USB OTG 设备：若尚未授予系统 USB 权限则先发起授权请求。 */
    fun onUsbConnectClicked(deviceName: String) {
        val attachment =
            state.value.usbAttachments.firstOrNull { it.deviceName == deviceName } ?: return
        if (!attachment.hasPermission) {
            state.update {
                it.copy(
                    connectingUsbDeviceName = deviceName,
                    operationStatus = OperationStatus.Running(appString(R.string.home_waiting_usb_permission)),
                )
            }
            CoreServices.usbOtgActions.askPermission(deviceName)
            return
        }
        connectUsbOtg(deviceName)
    }

    private suspend fun onUsbDeviceDetached(deviceName: String) {
        val connecting = state.value.connectingUsbDeviceName == deviceName
        if (adbRepository.isActiveUsbDevice(deviceName)) {
            adbRepository.disconnect()
            state.update {
                it.copy(
                    connectingUsbDeviceName = null,
                    activeDevice = null,
                    sessionKind = AdbSessionKind.None,
                    canDisconnect = false,
                    operationStatus = OperationStatus.Success(appString(R.string.repo_usb_device_disconnected)),
                )
            }
            return
        }
        if (connecting) {
            connectionJob?.cancel()
            state.update {
                it.copy(
                    connectingUsbDeviceName = null,
                    connectEnabled = validateForm(it.endpoint, defaultPort).isValid,
                    operationStatus =
                        OperationStatus.Failed(
                            appString(R.string.repo_usb_device_disconnected),
                            appString(R.string.usb_connection_hint),
                        ),
                )
            }
        }
    }

    private fun connectUsbOtg(deviceName: String) {
        val attachment = state.value.usbAttachments.firstOrNull { it.deviceName == deviceName }
        val modeLabel =
            when (attachment?.mode) {
                UsbOtgMode.Adb -> "ADB"
                UsbOtgMode.Fastboot -> "Fastboot"
                null -> "USB"
            }
        state.update {
            it.copy(
                connectingUsbDeviceName = deviceName,
                connectEnabled = false,
                operationStatus = OperationStatus.Running(appString(R.string.home_usb_otg_connecting, modeLabel)),
            )
        }
        connectionJob?.cancel()
        connectionJob =
            viewModelScope.launch {
                when (val result = adbRepository.connectUsbOtg(deviceName)) {
                    is AdbOperationResult.Success -> {
                        state.update {
                            it.copy(
                                connectingUsbDeviceName = null,
                                connectEnabled = validateForm(it.endpoint, defaultPort).isValid,
                                canDisconnect = true,
                                sessionKind = adbRepository.sessionKind(),
                                operationStatus =
                                    OperationStatus.Success(
                                        appString(R.string.home_usb_connect_success, result.data),
                                    ),
                            )
                        }
                    }
                    is AdbOperationResult.Failure -> {
                        state.update {
                            it.copy(
                                connectingUsbDeviceName = null,
                                connectEnabled = validateForm(it.endpoint, defaultPort).isValid,
                                operationStatus = OperationStatus.Failed(result.message, result.suggestion),
                            )
                        }
                    }
                }
            }
    }

    private fun updateForm(endpoint: String) {
        if (connectionJob?.isActive == true) return
        val validation = validateForm(endpoint, defaultPort)
        state.update {
            it.copy(
                endpoint = endpoint,
                endpointError = validation.error,
                connectEnabled = validation.isValid,
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    private fun validateForm(endpoint: String, defaultPort: Int): ValidationResult {
        val input = endpoint.trim()
        if (input.isNotBlank() && ':' !in input) {
            val ipError = NetworkInputValidator.ipv4Error(input)
            return ValidationResult(
                host = input,
                port = null,
                error = ipError?.let(::appString) ?: appString(R.string.home_endpoint_port_required),
                isValid = false,
            )
        }
        val result = NetworkInputValidator.endpoint(input, defaultPort)
        return ValidationResult(
            host = result.host,
            port = result.port,
            error = result.ipError?.let(::appString) ?: result.portError?.resolve(CoreServices.context),
            isValid = result.isValid,
        )
    }
}

private data class ValidationResult(
    val host: String,
    val port: Int?,
    val error: String?,
    val isValid: Boolean,
)
