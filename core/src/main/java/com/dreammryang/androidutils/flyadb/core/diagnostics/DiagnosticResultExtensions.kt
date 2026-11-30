package com.dreammryang.androidutils.flyadb.core.diagnostics

import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult

/**
 * 便捷扩展：在返回 [AdbOperationResult.Failure] 时顺便将其写入 [DiagnosticLogger] 并原样返回。
 *
 * @param module 所属业务模块。
 * @param operation 操作名称。
 * @param target 关联目标（可选）。
 */
fun AdbOperationResult.Failure.alsoLog(
    module: DiagnosticModule,
    operation: String,
    target: String? = null,
): AdbOperationResult.Failure {
    DiagnosticLogger.record(
        module = module,
        operation = operation,
        target = target,
        message = message,
        suggestion = suggestion,
        cause = cause,
    )
    return this
}
