package com.dreammryang.androidutils.flyadb.scrcpy

import android.content.Context
import android.view.Surface
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.flyfishxu.kadb.Kadb
import com.flyfishxu.kadb.stream.AdbStream
import java.io.EOFException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 单次 Scrcpy 投屏会话生命周期管理器。
 *
 * 负责协调远端服务端进程、视频流解码、音频流解码、控制通道以及服务端日志收集。
 */
class ScrcpySession
private constructor(
    private val serverStream: AdbStream,
    private val controlStream: AdbStream,
    private val pendingAudioStream: AdbStream?,
    val controlClient: ScrcpyControlClient,
    private val decoder: ScrcpyVideoDecoder,
    private val scope: CoroutineScope,
    private val logLines: ArrayDeque<String>,
    private val onError: (Throwable, String) -> Unit,
    private val onAudioError: (Throwable) -> Unit,
) {
    @Volatile private var audioDecoder: ScrcpyAudioDecoder? = null

    @Volatile private var stopping = false

    /**
     * 启动服务端日志读取、视频解码及可选的音频解码协程。
     */
    fun start() {
        scope.launch { readServerLogs() }
        scope.launch {
            runCatching { decoder.start() }
                .onFailure { error ->
                    if (!stopping && error !is CancellationException) {
                        onError(error, serverLogTail())
                    }
                }
        }
        val audioStream = pendingAudioStream ?: return
        scope.launch {
            runCatching {
                val audioCodecId = audioStream.source.readInt()
                ScrcpyAudioDecoder(audioStream, audioCodecId).also {
                    audioDecoder = it
                    it.start()
                }
            }
                .onFailure { error ->
                    runCatching { audioStream.close() }
                    if (!stopping && error !is CancellationException) onAudioError(error)
                }
        }
    }

    /**
     * 更新渲染目标 [Surface] 并向远端发送重置视频请求以刷新关键帧。
     */
    fun setSurface(surface: Surface) {
        decoder.setSurface(surface)
        // RESET_VIDEO 需要写入 ADB socket，必须在 IO 协程中执行
        scope.launch { controlClient.resetVideo() }
    }

    /**
     * 清除当前视频渲染目标。
     */
    fun clearSurface() {
        decoder.clearSurface()
    }

    /**
     * 停止所有解码器、关闭全部 ADB 流并等待内部协程作用域退出。
     */
    suspend fun stop() =
        withContext(NonCancellable) {
            stopping = true
            decoder.stop()
            val audio = audioDecoder
            if (audio != null) {
                audio.stop()
            } else {
                runCatching { pendingAudioStream?.close() }
            }
            runCatching { controlStream.close() }
            runCatching { serverStream.close() }
            scope.cancel()
            scope.coroutineContext[Job]?.join()
        }

    /**
     * 获取最近的服务端标准输出日志尾部文本，用于错误诊断。
     */
    private fun serverLogTail(): String =
        synchronized(logLines) {
            logLines.takeLast(ServerLogTailLines).joinToString("\n")
        }

    /**
     * 持续读取远端服务端输出并缓存在环形队列中。
     */
    private suspend fun readServerLogs() =
        withContext(Dispatchers.IO) {
            while (isActive) {
                val line =
                    try {
                        serverStream.source.readUtf8Line() ?: break
                    } catch (_: EOFException) {
                        break
                    } catch (_: Throwable) {
                        break
                    }
                synchronized(logLines) {
                    if (logLines.size >= ServerLogMaxLines) logLines.removeFirst()
                    logLines.addLast(line)
                }
            }
        }

    companion object {
        private const val ServerLogTailLines = 20
        private const val ServerLogMaxLines = 120

        /**
         * 推送服务端 JAR、启动远端 Scrcpy 进程并依次建立视频/音频/控制三条抽象套接字连接。
         *
         * @param context Android 上下文。
         * @param kadb 已连接的 Kadb 实例。
         * @param surface 视频渲染 Surface。
         * @param options 编码画质参数。
         * @param audioEnabled 是否开启音频流。
         * @param onVideoSize 视频分辨率变更回调。
         * @param onError 视频流异常回调（附带服务端日志）。
         * @param onAudioError 音频流异常回调。
         */
        suspend fun start(
            context: Context,
            kadb: Kadb,
            surface: Surface,
            options: ScrcpyOptions = ScrcpyOptions(),
            audioEnabled: Boolean,
            onVideoSize: (Int, Int) -> Unit,
            onError: (Throwable, String) -> Unit,
            onAudioError: (Throwable) -> Unit,
        ): ScrcpySession =
            withContext(Dispatchers.IO) {
                val serverManager = ScrcpyServerManager(context)
                val logs = ArrayDeque<String>()
                serverManager.pushServer(kadb)
                val opened = mutableListOf<AdbStream>()
                var transferred = false
                try {
                    val scid = generateScid()
                    val socketName = "scrcpy_${ScrcpyConstants.formatScid(scid)}"
                    val serverStream =
                        kadb
                            .open(
                                "shell:${serverManager.buildStartCommand(scid, options, audioEnabled)} 2>&1",
                            )
                            .also { opened += it }

                    // 严格遵循官方握手顺序：video → audio → control；仅首条流携带 dummy byte
                    val videoStream =
                        openLocalAbstractWithRetry(kadb, socketName, expectDummyByte = true).also {
                            opened += it
                        }
                    val audioStream =
                        if (audioEnabled) {
                            openLocalAbstractWithRetry(
                                kadb,
                                socketName,
                                expectDummyByte = false,
                            )
                                .also { opened += it }
                        } else {
                            null
                        }
                    val controlStream =
                        openLocalAbstractWithRetry(kadb, socketName, expectDummyByte = false).also {
                            opened += it
                        }

                    // 消费设备名与视频编码器 ID 后再移交解码器
                    skipDeviceName(videoStream)
                    val videoCodecId = videoStream.source.readInt()
                    val controlClient = ScrcpyControlClient(controlStream)
                    val videoDecoder =
                        ScrcpyVideoDecoder(
                            stream = videoStream,
                            codecId = videoCodecId,
                            surface = surface,
                            onVideoSize = { width, height ->
                                controlClient.updateVideoSize(width, height)
                                onVideoSize(width, height)
                            },
                        )

                    ScrcpySession(
                        serverStream = serverStream,
                        controlStream = controlStream,
                        pendingAudioStream = audioStream,
                        controlClient = controlClient,
                        decoder = videoDecoder,
                        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                        logLines = logs,
                        onError = onError,
                        onAudioError = onAudioError,
                    )
                        .also { transferred = true }
                } finally {
                    if (!transferred) {
                        opened.asReversed().forEach { stream -> runCatching { stream.close() } }
                    }
                }
            }

        /**
         * 生成 31 位随机正整数作为 Scrcpy 会话 ID（SCID）。
         */
        private fun generateScid(): UInt = (Random.nextInt() and 0x7fffffff).toUInt()

        /**
         * 轮询重试打开远端 `localabstract` 套接字，直到服务端监听就绪或达到重试上限。
         */
        private suspend fun openLocalAbstractWithRetry(
            kadb: Kadb,
            socketName: String,
            expectDummyByte: Boolean,
        ): AdbStream {
            var lastError: Throwable? = null
            repeat(ScrcpyConstants.ConnectRetryCount) {
                var pending: AdbStream? = null
                try {
                    val stream = kadb.open("localabstract:$socketName")
                    pending = stream
                    if (expectDummyByte) {
                        val dummy = stream.source.readByte().toInt()
                        if (dummy < 0) throw EOFException("scrcpy dummy byte missing")
                    }
                    return stream
                } catch (error: Throwable) {
                    runCatching { pending?.close() }
                    if (error is CancellationException) throw error
                    lastError = error
                    delay(ScrcpyConstants.ConnectRetryDelayMillis)
                }
            }
            throw IllegalStateException(
                appString(R.string.scrcpy_socket_connect_failed, socketName),
                lastError,
            )
        }

        /**
         * 跳过握手包中固定 64 字节的设备名称字段。
         */
        private fun skipDeviceName(stream: AdbStream) {
            stream.source.skip(ScrcpyProtocol.DeviceNameLength.toLong())
        }
    }
}
