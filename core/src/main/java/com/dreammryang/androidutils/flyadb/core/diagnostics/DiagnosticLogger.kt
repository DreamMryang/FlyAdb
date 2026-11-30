package com.dreammryang.androidutils.flyadb.core.diagnostics

import com.dreammryang.androidutils.flyadb.core.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

/**
 * 应用内错误诊断日志环形缓冲区。
 *
 * 线程安全地记录各业务模块的异常事件（上限 500 条，1 秒内相同事件自动去重），
 * 并通过 [logs] 状态流实时暴露给诊断页面。
 */
object DiagnosticLogger {
    private const val MaxLogs = 500
    private const val DedupWindowMillis = 1_000L
    private const val MaxTargetLength = 160
    private const val MaxTextLength = 500
    private const val MaxErrorMessageLength = 300

    private val lock = Any()
    private val buffer = ArrayDeque<DiagnosticLog>(MaxLogs)
    private val logsState = MutableStateFlow<List<DiagnosticLog>>(emptyList())
    private var nextId = 1L

    /** 诊断日志列表状态流（按时间倒序排列）。 */
    val logs: StateFlow<List<DiagnosticLog>> = logsState.asStateFlow()

    /**
     * 记录一条诊断日志。若 1 秒内同一模块、操作、目标和原因重复触发，则自动去重忽略。
     *
     * @param module 所属业务模块。
     * @param operation 具体操作名称。
     * @param target 关联目标（如设备地址或文件路径）。
     * @param message 错误摘要说明。
     * @param suggestion 排查建议。
     * @param cause 原始异常（如有）。
     */
    fun record(
        module: DiagnosticModule,
        operation: String,
        target: String? = null,
        message: String,
        suggestion: String,
        cause: Throwable? = null,
    ) {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val normalizedTarget = target?.trim()?.take(MaxTargetLength)?.takeIf { it.isNotBlank() }
            val normalizedMessage = message.trim().take(MaxTextLength)
            val normalizedOperation = operation.trim().take(MaxTargetLength)
            val previous = buffer.firstOrNull()
            if (
                previous != null &&
                now - previous.timeMillis < DedupWindowMillis &&
                previous.module == module &&
                previous.operation == normalizedOperation &&
                previous.target == normalizedTarget &&
                previous.message == normalizedMessage
            ) {
                return
            }

            val log =
                DiagnosticLog(
                    id = nextId++,
                    timeMillis = now,
                    module = module,
                    operation = normalizedOperation,
                    target = normalizedTarget,
                    message = normalizedMessage,
                    suggestion = suggestion.trim().take(MaxTextLength),
                    errorClass = cause?.javaClass?.name,
                    errorMessage = cause?.message?.trim()?.take(MaxErrorMessageLength),
                )
            if (buffer.size >= MaxLogs) {
                buffer.removeLast()
            }
            buffer.addFirst(log)
            logsState.value = buffer.toList()
            if (BuildConfig.DEBUG) {
                Timber.e(cause, "%s / %s: %s", module.name, log.operation, log.message)
            }
        }
    }

    /**
     * 清空内存中的所有诊断日志记录。
     */
    fun clear() {
        synchronized(lock) {
            buffer.clear()
            logsState.value = emptyList()
        }
    }
}
