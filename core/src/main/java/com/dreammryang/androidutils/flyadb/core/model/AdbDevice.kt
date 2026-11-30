package com.dreammryang.androidutils.flyadb.core.model

import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.R

enum class AdbLinkKind(val label: String) {
    Wifi("Wi-Fi"),
    UsbOtg("USB OTG"),
}

data class AdbDevice(
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    val connectionState: ConnectionState,
    val linkKind: AdbLinkKind = AdbLinkKind.Wifi,
    val alias: String = "",
    val pinned: Boolean = false,
) {
    val displayName: String
        get() = alias.trim().ifEmpty { name }
}

enum class ConnectionState(@param:StringRes val labelRes: Int) {
    Disconnected(R.string.connection_state_disconnected),
    Connected(R.string.connection_state_connected),
    Offline(R.string.connection_state_offline),
}
