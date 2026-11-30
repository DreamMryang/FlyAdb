package com.dreammryang.androidutils.flyadb.core.adb

import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import okio.Buffer
import okio.Source
import okio.Timeout

/**
 * Okio [Source] 进度统计包装器，用于统计已读取字节数并按固定间隔节流回调进度，供 Kadb push/install 使用。
 *
 * @property delegate 被包装的原始数据流。
 * @property totalBytes 预期总字节数。
 * @property onProgress 进度更新回调。
 */
class CountingSource(
    private val delegate: Source,
    private val totalBytes: Long,
    private val onProgress: (transferred: Long, total: Long) -> Unit,
) : Source {
    private var transferred = 0L
    private var lastProgressAt = 0L

    /**
     * 读取数据并累加已传输字节数，满足节流时间间隔或到达末尾时触发 [onProgress]。
     */
    override fun read(sink: Buffer, byteCount: Long): Long {
        val read = delegate.read(sink, byteCount)
        if (read > 0L) {
            transferred += read
            val now = System.currentTimeMillis()
            val finished = totalBytes > 0L && transferred >= totalBytes
            if (finished || now - lastProgressAt >= ProgressUpdateIntervalMillis) {
                lastProgressAt = now
                onProgress(transferred.coerceAtMost(totalBytes.coerceAtLeast(transferred)), totalBytes)
            }
        }
        return read
    }

    /** 关闭底层数据流。 */
    override fun close() = delegate.close()

    /** 返回底层数据流的超时配置。 */
    override fun timeout(): Timeout = delegate.timeout()

    private companion object {
        const val ProgressUpdateIntervalMillis = 150L
    }
}

/**
 * 从异常链中提取可读的底层错误提示，剥离常见前缀后作为失败建议返回；若无可用信息则回退到 [fallback]。
 */
internal fun adbFailureSuggestion(error: Throwable, fallback: String): String {
    val raw =
        generateSequence(error) { it.cause }
            .mapNotNull { it.message?.trim()?.takeIf(String::isNotEmpty) }
            .firstOrNull()
            ?: return fallback
    return raw
        .removePrefix("Install failed: ")
        .removePrefix("Sync failed: ")
        .trim()
        .ifBlank { fallback }
}

/**
 * 根据当前已传输字节数与总字节数构建统一的运行中进度状态 [OperationStatus.Running]。
 *
 * @param transferringLabel 传输阶段提示前缀（如“正在推送”）。
 * @param finishingLabel 传输完成后收尾阶段提示（如“正在安装”）。
 * @param transferred 已传输字节数。
 * @param total 总字节数。
 */
fun adbTransferRunning(
    transferringLabel: String,
    finishingLabel: String,
    transferred: Long,
    total: Long,
): OperationStatus.Running {
    if (total <= 0L || transferred >= total) {
        return OperationStatus.Running(finishingLabel)
    }
    val progress = (transferred.toFloat() / total).coerceIn(0f, 1f)
    return OperationStatus.Running(
        text = "$transferringLabel ${(progress * 100).toInt()}%",
        progress = progress,
    )
}
