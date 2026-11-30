package com.dreammryang.androidutils.flyadb.core.usb

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * USB 权限请求与设备热插拔事件分发器。
 *
 * 使用带缓冲的 [Channel] + [receiveAsFlow]，确保高并发下不会因缓冲区不足而丢弃授权或拔出事件。
 */
class UsbOtgActions(
    private val host: UsbOtgHost,
) {
    private val permissionEvents = Channel<UsbPermissionEvent>(Channel.BUFFERED)

    /** USB 权限与拔出事件流。 */
    val events: Flow<UsbPermissionEvent> = permissionEvents.receiveAsFlow()

    private val permissionResult = MutableStateFlow<UsbPermissionEvent?>(null)

    /** 最近一次 USB 权限/插拔事件状态流。 */
    val latestPermissionResult: StateFlow<UsbPermissionEvent?> = permissionResult.asStateFlow()

    /** 由宿主 Activity 注入的发起系统 USB 权限弹窗回调。 */
    var requestPermission: (deviceName: String) -> Unit = {}

    /** 刷新已连接的 USB 设备列表。 */
    fun refresh() {
        host.refresh()
    }

    /** 重置上次结果并向指定设备发起 USB 授权请求。 */
    fun askPermission(deviceName: String) {
        permissionResult.value = null
        requestPermission(deviceName)
    }

    /** 通知指定设备已获得 USB 权限。 */
    fun onPermissionGranted(deviceName: String) = dispatchEvent(UsbPermissionEvent.Granted(deviceName))

    /** 通知指定设备的 USB 权限请求被拒绝。 */
    fun onPermissionDenied(deviceName: String) = dispatchEvent(UsbPermissionEvent.Denied(deviceName))

    /** 通知指定 USB 设备已被物理拔出。 */
    fun onDeviceDetached(deviceName: String) = dispatchEvent(UsbPermissionEvent.Detached(deviceName))

    private fun dispatchEvent(event: UsbPermissionEvent) {
        host.refresh()
        permissionResult.value = event
        permissionEvents.trySend(event)
    }
}

/**
 * USB 权限与热插拔事件密封接口。
 */
sealed interface UsbPermissionEvent {
    /** 已授权。 */
    data class Granted(val deviceName: String) : UsbPermissionEvent

    /** 权限被拒绝。 */
    data class Denied(val deviceName: String) : UsbPermissionEvent

    /** 设备已断开/拔出。 */
    data class Detached(val deviceName: String) : UsbPermissionEvent
}
