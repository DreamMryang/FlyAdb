package com.dreammryang.androidutils.flyadb.scrcpy

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import kotlinx.coroutines.CompletableDeferred

/**
 * 基于独立高优先级 [HandlerThread] 的异步 [MediaCodec] 解码泵。
 *
 * 将解码器回调与网络读流线程解耦，确保即便网络阻塞，已解码的输出帧仍能及时渲染与释放；
 * 同时通过单包挂起背压机制（[queue]）防止未解码数据包在内存中无限堆积。
 *
 * @property onFormat 解码器输出格式变更回调。
 * @property onOutput 收到可用输出缓冲区时的回调，由调用方负责释放缓冲区。
 * @property onError 解码器发生不可恢复错误时的回调。
 */
internal class MediaCodecPump(
    private val onFormat: (MediaFormat) -> Unit = {},
    private val onOutput: (MediaCodec, Int, MediaCodec.BufferInfo) -> Unit,
    private val onError: (Throwable) -> Unit,
) {
    private val thread =
        HandlerThread("flyadb-codec", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private var codec: MediaCodec? = null
    private val inputIndices = ArrayDeque<Int>()
    private var pending: Pending? = null
    private var failure: Throwable? = null
    @Volatile private var closed = false
    private val released = CompletableDeferred<Unit>()

    /**
     * 在解码线程上创建、配置并启动 [MediaCodec] 解码器。
     *
     * @param format 媒体格式（必须包含 `KEY_MIME`）。
     * @param surface 可选的视频渲染目标 Surface；音频解码时传 `null`。
     */
    suspend fun configure(format: MediaFormat, surface: Surface? = null) = execute {
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        val decoder = MediaCodec.createDecoderByType(mime)
        // 在 configure 前即记录所有权，确保配置失败时 close() 也能正确释放实例
        codec = decoder
        if (
            surface != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                decoder.codecInfo
                    .getCapabilitiesForType(mime)
                    .isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
        ) {
            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
        }
        format.setInteger(MediaFormat.KEY_PRIORITY, 0)
        decoder.setCallback(
            object : MediaCodec.Callback() {
                override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
                    if (closed || failure != null) return
                    inputIndices.addLast(index)
                    feed()
                }

                override fun onOutputBufferAvailable(
                    codec: MediaCodec,
                    index: Int,
                    info: MediaCodec.BufferInfo,
                ) {
                    if (closed || failure != null) return
                    try {
                        onOutput(codec, index, info)
                    } catch (error: Exception) {
                        fail(error)
                    }
                }

                override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                    if (!closed) {
                        try {
                            onFormat(format)
                        } catch (error: Exception) {
                            fail(error)
                        }
                    }
                }

                override fun onError(codec: MediaCodec, error: MediaCodec.CodecException) =
                    fail(error)
            },
            handler,
        )
        decoder.configure(format, surface, null, 0)
        decoder.start()
    }

    /**
     * 向解码器提交一帧编码数据并挂起等待其被送入输入缓冲区（实现自然背压，同一时刻至多保留一个待投递包）。
     *
     * @param data 编码帧字节数据。
     * @param pts 显示时间戳（微秒）。
     * @param flags `MediaCodec.BUFFER_FLAG_*` 标志位。
     */
    suspend fun queue(data: ByteArray, pts: Long, flags: Int = 0) {
        val submitted = CompletableDeferred<Unit>()
        check(!closed) { "Decoder closed" }
        check(
            handler.post {
                val error = failure
                when {
                    closed ->
                        submitted.completeExceptionally(IllegalStateException("Decoder closed"))
                    error != null -> submitted.completeExceptionally(error)
                    else -> {
                        check(pending == null)
                        pending = Pending(data, pts, flags, submitted)
                        feed()
                    }
                }
            },
        ) {
            "Decoder thread stopped"
        }
        submitted.await()
    }

    /**
     * 停止并释放底层 [MediaCodec] 及解码线程，挂起直至释放完成。
     */
    suspend fun close() {
        if (!closed) {
            closed = true
            handler.post {
                pending?.submitted?.completeExceptionally(IllegalStateException("Decoder closed"))
                pending = null
                inputIndices.clear()
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                codec = null
                released.complete(Unit)
                thread.quitSafely()
            }
        }
        released.await()
    }

    /**
     * 当同时存在待处理数据包与空闲输入缓冲区时，将数据拷贝并提交给解码器。
     */
    private fun feed() {
        val packet = pending ?: return
        if (inputIndices.isEmpty()) return
        try {
            val decoder = requireNotNull(codec)
            val index = inputIndices.removeFirst()
            val buffer = requireNotNull(decoder.getInputBuffer(index))
            check(buffer.capacity() >= packet.data.size) {
                "Encoded packet exceeds decoder input capacity"
            }
            buffer.clear()
            buffer.put(packet.data)
            decoder.queueInputBuffer(index, 0, packet.data.size, packet.pts, packet.flags)
            pending = null
            packet.submitted.complete(Unit)
        } catch (error: Exception) {
            fail(error)
        }
    }

    /**
     * 标记解码泵进入失败状态，唤醒挂起的提交协程并通知外部错误回调。
     */
    private fun fail(error: Throwable) {
        if (closed || failure != null) return
        failure = error
        pending?.submitted?.completeExceptionally(error)
        pending = null
        onError(error)
    }

    /**
     * 将阻塞逻辑投递到解码线程执行并挂起等待其结果。
     */
    private suspend fun execute(block: () -> Unit) {
        val result = CompletableDeferred<Unit>()
        check(
            handler.post {
                try {
                    block()
                    result.complete(Unit)
                } catch (error: Exception) {
                    result.completeExceptionally(error)
                }
            },
        )
        result.await()
    }

    private data class Pending(
        val data: ByteArray,
        val pts: Long,
        val flags: Int,
        val submitted: CompletableDeferred<Unit>,
    )
}
