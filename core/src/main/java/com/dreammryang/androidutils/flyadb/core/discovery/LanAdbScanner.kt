package com.dreammryang.androidutils.flyadb.core.discovery

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 基于信号量限流的局域网 ADB 并发端口扫描器。
 *
 * @property probe 单个主机端口的 TCP + ADB 协议探测器。
 */
class LanAdbScanner(
    private val probe: AdbProtocolProbe = AdbProtocolProbe(),
) {
    /**
     * 并发探测 [hosts] 与 [ports] 组合中的所有目标，并按进度与可见性回调结果。
     *
     * @param hosts 待扫描的 IP 地址列表。
     * @param ports 待扫描的端口列表（自动去重）。
     * @param concurrency 最大并发协程数（限制在 `1..64` 之间）。
     * @param timeoutMillis 单次探测超时时间（毫秒）。
     * @param onProgress 扫描进度节流回调。
     * @param onResult 发现可见（开放或 ADB 响应）目标时的回调。
     */
    suspend fun scan(
        hosts: List<String>,
        ports: List<Int>,
        concurrency: Int = DefaultConcurrency,
        timeoutMillis: Int = DefaultTimeoutMillis,
        onProgress: suspend (AdbScanProgress) -> Unit,
        onResult: suspend (AdbScanResult) -> Unit,
    ) = coroutineScope {
        val uniquePorts = ports.distinct()
        val targets = hosts.flatMap { host -> uniquePorts.map { port -> host to port } }
        val total = targets.size
        val scanned = AtomicInteger(0)
        val lastProgressAt = AtomicLong(0L)
        val semaphore = Semaphore(concurrency.coerceIn(1, MaxConcurrency))

        onProgress(AdbScanProgress(scanned = 0, total = total))

        targets.map { (host, port) ->
            async {
                ensureActive()
                semaphore.withPermit {
                    ensureActive()
                    val result = probe.probe(host = host, port = port, timeoutMillis = timeoutMillis)
                    val current = scanned.incrementAndGet()
                    val now = System.currentTimeMillis()
                    val previous = lastProgressAt.get()
                    if (
                        current == total ||
                        current % ProgressUpdateStep == 0 ||
                        (now - previous >= ProgressUpdateIntervalMillis && lastProgressAt.compareAndSet(previous, now))
                    ) {
                        onProgress(AdbScanProgress(scanned = current, total = total))
                    }
                    if (result.state.visible) {
                        onResult(result)
                    }
                }
            }
        }.awaitAll()
    }

    private companion object {
        const val DefaultConcurrency = 48
        const val MaxConcurrency = 64
        const val DefaultTimeoutMillis = 600
        const val ProgressUpdateStep = 8
        const val ProgressUpdateIntervalMillis = 120L
    }
}
