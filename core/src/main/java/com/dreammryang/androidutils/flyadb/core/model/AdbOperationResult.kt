package com.dreammryang.androidutils.flyadb.core.model

/**
 * 统一封装 ADB / Fastboot 业务操作的执行结果。
 */
sealed interface AdbOperationResult<out T> {
    /**
     * 操作成功结果，携带返回数据 [data]。
     */
    data class Success<T>(val data: T) : AdbOperationResult<T>

    /**
     * 操作失败结果。
     *
     * @property message 面向用户的简明失败原因。
     * @property suggestion 可执行的排查或解决建议。
     * @property cause 底层异常实例（如有）。
     * @property output 失败前已产生的部分输出文本（如有）。
     */
    data class Failure(
        val message: String,
        val suggestion: String,
        val cause: Throwable? = null,
        val output: String? = null,
    ) : AdbOperationResult<Nothing>
}

/**
 * 远端 Shell 命令执行结果。
 *
 * @property output 标准输出文本。
 * @property errorOutput 标准错误输出文本。
 * @property exitCode 进程退出码（`0` 通常表示成功，`-1` 表示未知）。
 */
data class ShellCommandResult(
    val output: String,
    val errorOutput: String,
    val exitCode: Int,
)
