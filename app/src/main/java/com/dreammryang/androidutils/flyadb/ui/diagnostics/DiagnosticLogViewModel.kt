package com.dreammryang.androidutils.flyadb.ui.diagnostics

import androidx.lifecycle.ViewModel
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticFormatter
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLog
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLogger
import kotlinx.coroutines.flow.StateFlow

/**
 * 诊断日志页面 ViewModel，提供诊断日志列表订阅、清空与导出格式化能力。
 */
class DiagnosticLogViewModel : ViewModel() {
    /** 诊断日志状态流。 */
    val logs: StateFlow<List<DiagnosticLog>> = DiagnosticLogger.logs

    /** 清空全部内存诊断日志。 */
    fun clear() {
        DiagnosticLogger.clear()
    }

    /** 将日志列表格式化为适合剪贴板复制的纯文本。 */
    fun copyText(logs: List<DiagnosticLog>): String = DiagnosticFormatter.format(logs)
}
