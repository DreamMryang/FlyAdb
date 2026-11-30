package com.dreammryang.androidutils.flyadb.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import com.dreammryang.androidutils.flyadb.core.adb.KadbManager
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.AppInfo
import com.dreammryang.androidutils.flyadb.scrcpy.ScrcpyConstants
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.stream.AdbStream
import java.io.EOFException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.source

/**
 * 远端设备应用探针客户端。
 *
 * 在远端应用管理页面生命周期内维持一个基于 `app_process` 的长连接进程，
 * 通过轻量行协议快速拉取全部已安装应用的显示名称及按需读取 PNG 图标（带 4 MiB LRU 内存缓存）。
 */
internal class DeviceAppsProbe private constructor(private val stream: AdbStream) {
    private val commands = Mutex()
    private val icons =
        object : LruCache<String, Bitmap>(IconCacheSizeBytes) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }
    private var closed = false

    /**
     * 通过探针读取远端设备所有已安装应用列表，按启用状态优先及名称不区分大小写排序。
     */
    suspend fun list(): List<AppInfo> =
        withContext(Dispatchers.IO + NonCancellable) {
            commands.withLock {
                send("LIST")
                buildList {
                    while (true) {
                        val line = readLine()
                        if (line == "END") break
                        val fields = line.split('\t')
                        check(fields.size == 5 && fields[0] == "APP") { "Invalid probe response" }
                        add(
                            AppInfo(
                                packageName = fields[1],
                                label = String(Base64.decode(fields[2], Base64.DEFAULT), Charsets.UTF_8),
                                isSystem = fields[3] == "1",
                                enabled = fields[4] == "1",
                            ),
                        )
                    }
                }.sortedWith(
                    compareBy<AppInfo> { !it.enabled }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label },
                )
            }
        }

    /**
     * 获取指定包名的应用图标；优先命中本地 LRU 缓存，未命中时向远端探针请求并解码。
     */
    suspend fun icon(packageName: String): Bitmap? =
        withContext(Dispatchers.IO) {
            commands.withLock {
                withContext(NonCancellable) iconRequest@{
                    if (closed) return@iconRequest null
                    icons.get(packageName)?.let { return@iconRequest it }
                    send("ICON\t$packageName")
                    val line = readLine()
                    if (!line.startsWith("ICON\t")) return@iconRequest null
                    val bytes = Base64.decode(line.substringAfter('\t'), Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { icons.put(packageName, it) }
                }
            }
        }

    /**
     * 发送退出指令并等待探针进程结束，关闭流、清空图标缓存并释放全局互斥锁。
     */
    suspend fun close() =
        withContext(Dispatchers.IO + NonCancellable) {
            commands.withLock {
                if (!closed) {
                    closed = true
                    try {
                        send("QUIT")
                        while (stream.source.readUtf8Line() != null) { }
                    } finally {
                        try {
                            stream.close()
                        } finally {
                            icons.evictAll()
                            owner.unlock()
                        }
                    }
                }
            }
        }

    private fun send(command: String) {
        stream.sink.writeUtf8(command).writeByte('\n'.code).flush()
    }

    private fun readLine(): String = stream.source.readUtf8Line() ?: throw EOFException("Probe closed")

    companion object {
        private const val IconCacheSizeBytes = 4 * 1024 * 1024
        private const val PushFileMode = 420
        private const val DEX = "/data/local/tmp/flyadb-app-probe.dex"
        private const val SERVER = "/data/local/tmp/flyadb-app-probe.jar"
        private val owner = Mutex()

        /**
         * 向目标设备推送探针 DEX 与 Scrcpy 辅助 JAR，并启动 `FlyAppsProbe` 进程等待 `READY` 握手。
         */
        suspend fun open(context: Context, manager: KadbManager): DeviceAppsProbe =
            withContext(Dispatchers.IO + NonCancellable) {
                owner.lock()
                var client: Kadb? = null
                var stream: AdbStream? = null
                try {
                    client =
                        when (val result = manager.mirrorClient()) {
                            is AdbOperationResult.Success -> result.data
                            is AdbOperationResult.Failure -> error(result.message)
                        }
                    context.assets.open("probe/classes.dex").use {
                        client.push(it.source(), DEX, PushFileMode, System.currentTimeMillis())
                    }
                    context.assets.open(ScrcpyConstants.ServerAssetPath).use {
                        client.push(it.source(), SERVER, PushFileMode, System.currentTimeMillis())
                    }
                    val command =
                        "trap 'rm -f $DEX $SERVER' EXIT; CLASSPATH=$DEX:$SERVER app_process / FlyAppsProbe 2>/dev/null"
                    stream = client.open("shell:$command")
                    val greeting = stream.source.readUtf8Line()
                    check(greeting == "READY") { "Probe failed to start: $greeting" }
                    DeviceAppsProbe(stream)
                } catch (error: Throwable) {
                    runCatching { stream?.close() }
                    if (client != null) runCatching { client.shell("rm -f $DEX $SERVER") }
                    owner.unlock()
                    throw error
                }
            }
    }
}
