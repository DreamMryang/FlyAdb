package com.dreammryang.androidutils.flyadb.core.usb

import android.app.PendingIntent
import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 已识别的 USB OTG 外设接入描述。
 *
 * @property deviceName 系统分配的 USB 设备路径标识。
 * @property vendorId 厂商 ID（VID）。
 * @property productId 产品 ID（PID）。
 * @property mode 识别出的接口模式（ADB 或 Fastboot）。
 * @property hasPermission 当前应用是否已获得该 USB 设备的访问授权。
 */
data class UsbOtgAttachment(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val mode: UsbOtgMode,
    val hasPermission: Boolean,
)

/**
 * Android USB OTG Host 设备枚举与权限管理封装。
 */
class UsbOtgHost(context: Context) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val state = MutableStateFlow<List<UsbOtgAttachment>>(emptyList())

    /** 当前已接入且支持 ADB/Fastboot 的 USB 设备列表流。 */
    val attachments: StateFlow<List<UsbOtgAttachment>> = state.asStateFlow()

    /**
     * 重新扫描系统 USB 设备列表并更新 [attachments]。
     */
    fun refresh() {
        state.value =
            usbManager.deviceList.values
                .mapNotNull(::toAttachment)
                .sortedBy { it.deviceName }
    }

    /** 根据设备名称查找对应的系统 [UsbDevice] 实例。 */
    fun getDevice(deviceName: String): UsbDevice? = usbManager.deviceList[deviceName]

    /** 检查是否已拥有访问 [device] 的权限。 */
    fun hasPermission(device: UsbDevice): Boolean = usbManager.hasPermission(device)

    /** 发起系统 USB 权限授权弹窗请求。 */
    fun requestPermission(device: UsbDevice, permissionIntent: PendingIntent) {
        usbManager.requestPermission(device, permissionIntent)
    }

    /** 获取底层系统 [UsbManager] 实例。 */
    fun usbManager(): UsbManager = usbManager

    private fun toAttachment(device: UsbDevice): UsbOtgAttachment? {
        val mode = AndroidUsbInterface.modeOf(device) ?: return null
        return UsbOtgAttachment(
            deviceName = device.deviceName,
            vendorId = device.vendorId,
            productId = device.productId,
            mode = mode,
            hasPermission = usbManager.hasPermission(device),
        )
    }
}
