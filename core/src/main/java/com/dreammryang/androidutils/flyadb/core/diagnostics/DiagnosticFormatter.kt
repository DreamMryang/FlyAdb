package com.dreammryang.androidutils.flyadb.core.diagnostics

import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 诊断日志本地化文本导出格式化器。
 */
object DiagnosticFormatter {
    private val timeFormatter =
        object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        }

    /**
     * 将多条诊断日志格式化为可复制分享的纯文本；空列表返回空状态提示。
     */
    fun format(logs: List<DiagnosticLog>): String {
        return if (logs.isEmpty()) {
            appString(R.string.diagnostic_format_empty)
        } else {
            logs.joinToString(separator = "\n\n") { format(it) }
        }
    }

    /**
     * 将单条 [DiagnosticLog] 格式化为多行可读诊断信息。
     */
    fun format(log: DiagnosticLog): String {
        return buildString {
            appendLine(appString(R.string.diagnostic_format_time, formatTime(log.timeMillis)))
            appendLine(appString(R.string.diagnostic_format_module, appString(log.module.labelRes)))
            appendLine(appString(R.string.diagnostic_format_operation, log.operation))
            log.target?.let { appendLine(appString(R.string.diagnostic_format_target, it)) }
            appendLine(appString(R.string.diagnostic_format_reason, log.message))
            appendLine(appString(R.string.diagnostic_format_suggestion, log.suggestion))
            if (log.errorClass != null || log.errorMessage != null) {
                append(appString(R.string.diagnostic_format_error))
                append(log.errorClass.orEmpty())
                log.errorMessage?.takeIf { it.isNotBlank() }?.let {
                    append(": ")
                    append(it)
                }
            }
        }
    }

    /**
     * 将毫秒时间戳格式化为 `yyyy-MM-dd HH:mm:ss` 字符串。
     */
    fun formatTime(timeMillis: Long): String {
        return requireNotNull(timeFormatter.get()).format(Date(timeMillis))
    }
}
