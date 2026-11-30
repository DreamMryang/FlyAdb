package com.dreammryang.androidutils.flyadb.core.diagnostics

import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.R

data class DiagnosticLog(
    val id: Long,
    val timeMillis: Long,
    val module: DiagnosticModule,
    val operation: String,
    val target: String? = null,
    val message: String,
    val suggestion: String,
    val errorClass: String? = null,
    val errorMessage: String? = null,
)

enum class DiagnosticModule(@param:StringRes val labelRes: Int) {
    WifiAdb(R.string.diagnostic_module_wifi_adb),
    UsbOtg(R.string.diagnostic_module_usb_otg),
    Fastboot(R.string.diagnostic_module_fastboot),
    Pairing(R.string.diagnostic_module_pairing),
    Files(R.string.diagnostic_module_files),
    Apps(R.string.diagnostic_module_apps),
    Install(R.string.diagnostic_module_install),
    Shell(R.string.diagnostic_module_shell),
    Screenshot(R.string.diagnostic_module_screenshot),
    Logs(R.string.diagnostic_module_logs),
    Mirror(R.string.diagnostic_module_mirror),
    Download(R.string.diagnostic_module_download),
}
