package com.dreammryang.androidutils.flyadb.core.usb

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import com.flyfishxu.kadb.usb.KadbUsb

enum class UsbOtgMode {
    Adb,
    Fastboot,
}

object AndroidUsbInterface {
    private const val ClassVendorSpecific = 0xFF
    private const val SubclassAndroid = 0x42
    private const val ProtocolFastboot = 0x03

    fun modeOf(device: UsbDevice): UsbOtgMode? =
        when {
            KadbUsb.isAdbDevice(device) -> UsbOtgMode.Adb
            findFastbootInterface(device) != null -> UsbOtgMode.Fastboot
            else -> null
        }

    fun findFastbootInterface(device: UsbDevice): UsbInterface? {
        for (index in 0 until device.interfaceCount) {
            val usbInterface = device.getInterface(index)
            if (
                usbInterface.interfaceClass == ClassVendorSpecific &&
                    usbInterface.interfaceSubclass == SubclassAndroid &&
                    usbInterface.interfaceProtocol == ProtocolFastboot
            ) {
                return usbInterface
            }
        }
        return null
    }
}
