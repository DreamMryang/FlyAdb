package com.dreammryang.androidutils.flyadb.core.validation

import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.AppText

/**
 * 网络连接端点（IPv4 地址与端口）输入校验器。
 */
object NetworkInputValidator {
    /**
     * 解析后的端点校验结果。
     *
     * @property host 主机 IPv4 字符串。
     * @property port 解析后的端口号（解析失败为 `null`）。
     * @property ipError IPv4 格式错误文案资源 ID（合法或为空时为 `null`）。
     * @property portError 端口格式或范围错误（合法或为空时为 `null`）。
     */
    data class Endpoint(
        val host: String,
        val port: Int?,
        val ipError: Int?,
        val portError: AppText.Res?,
    ) {
        /** 端点是否完整且合法。 */
        val isValid: Boolean get() = host.isNotBlank() && port != null && ipError == null && portError == null
    }

    /**
     * 解析 `host` 或 `host:port` 格式输入；未显式指定端口时使用 [defaultPort]。
     */
    fun endpoint(value: String, defaultPort: Int): Endpoint {
        val input = value.trim()
        val host = input.substringBefore(':').trim()
        val hasPort = ':' in input
        val portText = if (hasPort) input.substringAfter(':').trim() else defaultPort.toString()
        val portError =
            if (hasPort && portText.isEmpty()) {
                AppText.Res(R.string.error_port_not_number, AppText.Res(R.string.unit_port))
            } else {
                portError(portText)
            }
        return Endpoint(host, portText.toIntOrNull(), ipv4Error(host), portError)
    }

    /**
     * 校验 IPv4 地址格式；空白字符串不报错返回 `null`。
     */
    fun ipv4Error(value: String): Int? =
        when {
            value.isBlank() -> null
            !isValidIpv4(value) -> R.string.error_ipv4_invalid
            else -> null
        }

    /**
     * 校验端口号是否为 `1..65535` 范围内的整数；空白字符串不报错返回 `null`。
     */
    fun portError(value: String, @StringRes labelRes: Int = R.string.unit_port): AppText.Res? {
        val portNumber = value.toIntOrNull()
        return when {
            value.isBlank() -> null
            portNumber == null -> AppText.Res(R.string.error_port_not_number, AppText.Res(labelRes))
            portNumber !in 1..65535 -> AppText.Res(R.string.error_port_out_of_range, AppText.Res(labelRes))
            else -> null
        }
    }

    private fun isValidIpv4(value: String): Boolean {
        val parts = value.split(".")
        return parts.size == 4 &&
            parts.all { part ->
                part.isNotEmpty() &&
                    part.length <= 3 &&
                    part.all { it.isDigit() } &&
                    part.toIntOrNull()?.let { it in 0..255 } == true
            }
    }
}
