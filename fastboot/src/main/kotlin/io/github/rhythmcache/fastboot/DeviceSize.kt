package io.github.rhythmcache.fastboot

/**
 * 按 AOSP fastboot 的规则解析设备返回的容量变量（例如 `max-download-size`）。
 *
 * 解析规则：
 * 1. 去除首尾空白字符；
 * 2. 若以 `0x` 或 `0X` 开头则按十六进制解析，否则按十进制解析；
 * 3. 空字符串、格式非法或非正数均返回 `null`，由调用方决定回退默认值。
 *
 * @param raw 设备返回的原始字符串。
 * @return 解析后的正整数字节数；无效时返回 `null`。
 */
internal fun parseDeviceSize(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val value =
        if (trimmed.startsWith("0x", ignoreCase = true)) {
            trimmed.substring(2).toLongOrNull(16)
        } else {
            trimmed.toLongOrNull(10)
        }
    return value?.takeIf { it > 0 }
}
