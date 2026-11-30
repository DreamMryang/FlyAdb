package com.dreammryang.androidutils.flyadb.ui.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.DeviceInfo
import com.dreammryang.androidutils.flyadb.core.model.FastbootDeviceSummary
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.model.RebootMode
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 工作台（设备详情页）UI 状态快照。
 */
data class DeviceUiState(
    val activeDevice: AdbDevice? = null,
    val deviceName: String = appString(R.string.device_no_device_selected),
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val sessionKind: AdbSessionKind = AdbSessionKind.None,
    val info: DeviceInfo = DeviceInfo(),
    val fastbootSummary: FastbootDeviceSummary? = null,
    val refreshing: Boolean = false,
    val rebooting: Boolean = false,
    val rebootStatus: OperationStatus = OperationStatus.Idle,
    val refreshStatus: OperationStatus = OperationStatus.Idle,
)

/**
 * 设备详情与工作台页面 ViewModel。
 *
 * 订阅当前活跃设备及硬件信息，支持重启设备与手动刷新 ADB 系统属性或 Fastboot 变量摘要。
 */
class DeviceViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(DeviceUiState())

    /** 工作台页面 UI 状态流。 */
    val uiState: StateFlow<DeviceUiState> = state.asStateFlow()
    private var currentDeviceId: String? = null

    init {
        viewModelScope.launch {
            adbRepository.selectedDeviceInfo.collect { info ->
                state.update { it.copy(info = info) }
            }
        }

        viewModelScope.launch {
            adbRepository.recentDevices.collect { devices ->
                val connected = devices.firstOrNull { it.connectionState == ConnectionState.Connected }
                if (connected != null) {
                    val wasConnected = currentDeviceId == connected.id
                    currentDeviceId = connected.id
                    val kind = adbRepository.sessionKind()
                    state.update { snapshot ->
                        snapshot.copy(
                            activeDevice = connected,
                            deviceName = connected.displayName,
                            connectionState = connected.connectionState,
                            sessionKind = kind,
                            rebootStatus =
                                if (snapshot.connectionState != ConnectionState.Connected && !snapshot.rebooting) {
                                    OperationStatus.Idle
                                } else {
                                    snapshot.rebootStatus
                                },
                        )
                    }
                    if (!wasConnected && kind == AdbSessionKind.UsbFastboot) {
                        refreshDeviceInfo()
                    }
                } else {
                    currentDeviceId = null
                    state.update { snapshot ->
                        snapshot.copy(
                            activeDevice = null,
                            deviceName = appString(R.string.device_no_device_selected),
                            connectionState = ConnectionState.Disconnected,
                            sessionKind = AdbSessionKind.None,
                            info = DeviceInfo(),
                            fastbootSummary = null,
                            refreshing = false,
                            refreshStatus = OperationStatus.Idle,
                        )
                    }
                }
            }
        }
    }

    /**
     * 按指定 [mode] 重启当前已连接设备。
     */
    fun reboot(mode: RebootMode) {
        if (state.value.rebooting || state.value.connectionState != ConnectionState.Connected) return
        val deviceId = currentDeviceId ?: return
        state.update {
            it.copy(
                rebooting = true,
                rebootStatus = OperationStatus.Running(appString(R.string.device_rebooting)),
            )
        }
        viewModelScope.launch {
            when (val result = adbRepository.reboot(mode, deviceId)) {
                is AdbOperationResult.Success ->
                    state.update {
                        it.copy(
                            rebooting = false,
                            rebootStatus = OperationStatus.Success(appString(R.string.fastboot_reboot_sent)),
                        )
                    }
                is AdbOperationResult.Failure ->
                    state.update {
                        it.copy(
                            rebooting = false,
                            rebootStatus = OperationStatus.Failed(result.message, result.suggestion),
                        )
                    }
            }
        }
    }

    /**
     * 刷新当前已连接设备的系统信息（ADB 模式）或 Bootloader 变量摘要（Fastboot 模式）。
     */
    fun refreshDeviceInfo() {
        if (state.value.refreshing || state.value.connectionState != ConnectionState.Connected) return
        state.update {
            it.copy(
                refreshing = true,
                refreshStatus = OperationStatus.Running(appString(R.string.device_refreshing)),
            )
        }
        viewModelScope.launch {
            if (state.value.sessionKind == AdbSessionKind.UsbFastboot) {
                when (val result = adbRepository.fastbootSummary()) {
                    is AdbOperationResult.Success ->
                        state.update {
                            it.copy(
                                refreshing = false,
                                fastbootSummary = result.data,
                                refreshStatus = OperationStatus.Success(appString(R.string.device_refresh_success)),
                            )
                        }
                    is AdbOperationResult.Failure ->
                        state.update {
                            it.copy(
                                refreshing = false,
                                refreshStatus = OperationStatus.Failed(result.message, result.suggestion),
                            )
                        }
                }
                return@launch
            }
            when (val result = adbRepository.refreshDeviceInfo()) {
                is AdbOperationResult.Success ->
                    state.update {
                        it.copy(
                            refreshing = false,
                            info = result.data,
                            refreshStatus = OperationStatus.Success(appString(R.string.device_refresh_success)),
                        )
                    }
                is AdbOperationResult.Failure ->
                    state.update {
                        it.copy(
                            refreshing = false,
                            refreshStatus = OperationStatus.Failed(result.message, result.suggestion),
                        )
                    }
            }
        }
    }
}
