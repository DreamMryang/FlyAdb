package com.dreammryang.androidutils.flyadb.core.model

import kotlinx.coroutines.CancellationException

/**
 * 安全执行业务代码块并将非取消异常封装为 [Result]。
 *
 * 协程取消异常（[CancellationException]）属于生命周期控制信号，会直接向外重新抛出。
 *
 * @param block 待执行的业务逻辑块。
 * @return 执行结果封装。
 */
inline fun <T> operationCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }
