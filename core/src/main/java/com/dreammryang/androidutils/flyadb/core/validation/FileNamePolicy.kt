package com.dreammryang.androidutils.flyadb.core.validation

/**
 * 文件名安全策略校验与清洗器。
 *
 * 防止外部不可信文件名携带路径穿越分隔符（`/`、`\`）、保留目录名（`.`、`..`）或控制字符。
 */
object FileNamePolicy {
    private const val MaxNameChars = 180
    private const val MaxNameUtf8Bytes = 240
    private const val IllegalFileChars = ":*?\"<>|"

    /**
     * 清洗不可信文件名为安全单层文件名：剥离路径前缀、替换非法字符并按字符与 UTF-8 字节上限安全截断。
     */
    fun sanitize(value: String): String {
        val cleaned =
            buildString(value.length) {
                val base = value.substringAfterLast('/').substringAfterLast('\\')
                for (ch in base) {
                    append(if (ch.code < 32 || ch in IllegalFileChars) '_' else ch)
                }
            }.trim()

        val truncated = truncateUtf8Safe(cleaned)
        return truncated.takeUnless { it.isEmpty() || it == "." || it == ".." } ?: "download"
    }

    /**
     * 判断用户输入的文件/目录名称是否合法（非空、非 `.` / `..`、不含路径分隔符与控制字符）。
     */
    fun isValid(value: String): Boolean =
        value.isNotBlank() &&
            value != "." &&
            value != ".." &&
            value.none { it == '/' || it == '\\' || it.code < 32 }

    /**
     * 按字符数上限与 UTF-8 字节数上限截断字符串，同时确保不拆断 UTF-16 代理对。
     */
    private fun truncateUtf8Safe(name: String): String {
        val maxChars = name.length.coerceAtMost(MaxNameChars)
        var byteCount = 0
        var end = 0
        while (end < maxChars) {
            val codePoint = name.codePointAt(end)
            val charCount = Character.charCount(codePoint)
            val utf8Bytes =
                when {
                    codePoint <= 0x7F -> 1
                    codePoint <= 0x7FF -> 2
                    codePoint <= 0xFFFF -> 3
                    else -> 4
                }
            if (byteCount + utf8Bytes > MaxNameUtf8Bytes) break
            byteCount += utf8Bytes
            end += charCount
        }
        return name.substring(0, end)
    }
}
