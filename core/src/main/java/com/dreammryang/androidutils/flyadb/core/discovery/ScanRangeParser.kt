package com.dreammryang.androidutils.flyadb.core.discovery

import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.AppText

/**
 * 局域网扫描网段（私有 IPv4 CIDR `/24`~`/32`）解析与合法性校验器。
 */
object ScanRangeParser {
    private const val MaxConfiguredRanges = 6
    private const val DefaultPrefixLength = 24
    private val RangeDelimiters = arrayOf("\n", ",", "，", ";", "；")

    /**
     * 解析用户手动配置的多行/多分隔符扫描网段文本，去重后最多保留 [MaxConfiguredRanges] 个。
     */
    fun parseConfiguredRanges(value: String): List<LocalNetwork> =
        splitEntries(value)
            .mapNotNull { parseEntry(it, sourceLabelRes = R.string.discovery_source_manual_config) }
            .distinctBy { it.subnetLabel }
            .take(MaxConfiguredRanges)

    /**
     * 校验手动配置的网段文本；全部合法返回 `null`，否则返回本地化错误描述。
     */
    fun validationError(value: String): AppText.Res? {
        val entries = splitEntries(value)
        if (entries.size > MaxConfiguredRanges) {
            return AppText.Res(R.string.scan_range_error_too_many, MaxConfiguredRanges)
        }
        val invalid =
            entries.firstOrNull {
                parseEntry(it, sourceLabelRes = R.string.discovery_source_manual_config) == null
            }
        return if (invalid == null) null else AppText.Res(R.string.scan_range_error_invalid, invalid)
    }

    /**
     * 根据单个私有 IPv4 主机地址推断其所在的 `/24` 网段。
     */
    fun subnetForHost(host: String, @StringRes sourceLabelRes: Int): LocalNetwork? =
        if (host.isPrivateIpv4()) {
            createSubnet(address = host, prefixLength = DefaultPrefixLength, sourceLabelRes = sourceLabelRes, excludedHost = null)
        } else {
            null
        }

    /**
     * 根据本机网卡私有 IPv4 地址生成对应的 `/24` 扫描网段（自动排除本机自身地址）。
     */
    fun subnetForLocalAddress(address: String, @StringRes sourceLabelRes: Int): LocalNetwork? {
        if (!address.isPrivateIpv4()) return null
        return createSubnet(address = address, prefixLength = DefaultPrefixLength, sourceLabelRes = sourceLabelRes)
    }

    private fun splitEntries(value: String): List<String> =
        value
            .split(*RangeDelimiters)
            .map { it.trim() }
            .filter { it.isNotBlank() }

    private fun parseEntry(entry: String, @StringRes sourceLabelRes: Int): LocalNetwork? {
        val parts = entry.split("/")
        val address = parts.firstOrNull()?.trim().orEmpty()
        if (!address.isPrivateIpv4()) return null
        val prefix =
            when (parts.size) {
                1 -> DefaultPrefixLength
                2 -> parts[1].toIntOrNull() ?: return null
                else -> return null
            }
        if (prefix !in 24..32) return null
        return createSubnet(address = address, prefixLength = prefix, sourceLabelRes = sourceLabelRes, excludedHost = null)
    }

    private fun createSubnet(
        address: String,
        prefixLength: Int,
        @StringRes sourceLabelRes: Int,
        excludedHost: String? = address,
    ): LocalNetwork? {
        val addressInt = address.toIpv4IntOrNull() ?: return null
        val mask = prefixLength.toMask()
        val network = addressInt and mask
        val broadcast = network or mask.inv()
        val rawCount =
            when (prefixLength) {
                32 -> 1
                31 -> 2
                else -> (broadcast - network - 1).coerceAtLeast(0)
            }
        val excludedInRange =
            excludedHost != null &&
                when (prefixLength) {
                    32 -> excludedHost == address
                    31 -> {
                        val excludedInt = excludedHost.toIpv4IntOrNull()
                        excludedInt == network || excludedInt == broadcast
                    }
                    else -> {
                        val excludedInt = excludedHost.toIpv4IntOrNull()
                        excludedInt != null && excludedInt in (network + 1) until broadcast
                    }
                }
        val hostCount = if (excludedInRange) (rawCount - 1).coerceAtLeast(0) else rawCount

        return LocalNetwork(
            deviceIp = address,
            subnetLabel = "${network.toIpv4String()}/$prefixLength",
            sourceLabelRes = sourceLabelRes,
            hostCount = hostCount,
            networkInt = network,
            broadcastInt = broadcast,
            prefixLength = prefixLength,
            excludedHost = excludedHost,
        )
    }

    private fun String.isPrivateIpv4(): Boolean {
        val parts = split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        return parts[0] == 10 ||
            parts[0] == 192 && parts[1] == 168 ||
            parts[0] == 172 && parts[1] in 16..31
    }

    private fun String.toIpv4IntOrNull(): Int? {
        val parts = split('.')
        if (parts.size != 4) return null
        var value = 0
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            value = (value shl 8) or octet
        }
        return value
    }

    private fun Int.toMask(): Int = if (this == 0) 0 else -1 shl (32 - this)
}
