package com.dreammryang.androidutils.flyadb.scrcpy

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import com.flyfishxu.kadb.stream.AdbStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Scrcpy 视频流解复用与硬件解码器。
 *
 * 负责读取视频流帧头与负载，处理远端分辨率动态切换、CSD 配置帧缓存、
 * 丢弃非关键帧门控以及 Surface 重建时的无感切换。
 *
 * @property stream 视频数据 ADB 流。
 * @property codecId 握手阶段协商的视频编码标识。
 * @property surface 初始渲染目标 Surface。
 * @property onVideoSize 分辨率变更回调。
 */
class ScrcpyVideoDecoder(
    private val stream: AdbStream,
    private val codecId: Int,
    surface: Surface,
    private val onVideoSize: (Int, Int) -> Unit,
) {
    @Volatile private var running = true
    @Volatile private var surface: Surface = surface
    @Volatile private var surfaceValid = surface.isValid
    @Volatile private var pump: MediaCodecPump? = null
    @Volatile private var decoderError: Throwable? = null
    private var width = 0
    private var height = 0
    private var config: ByteArray? = null
    @Volatile private var awaitingKeyFrame = true
    private val surfaceEpoch = AtomicLong()
    private var decoderEpoch = -1L

    /**
     * 启动视频流读取与解码循环，直到流结束、收到停止信号或发生解码异常。
     */
    suspend fun start() =
        withContext(Dispatchers.IO) {
            val header = ByteArray(ScrcpyProtocol.PacketHeaderLength)
            val fields = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            try {
                while (running) {
                    currentCoroutineContext().ensureActive()
                    stream.source.readFully(header)
                    fields.rewind()
                    val ptsAndFlags = fields.long
                    val size = fields.int
                    if ((ptsAndFlags and ScrcpyProtocol.PacketFlagSession) != 0L) {
                        handleSessionPacket(fields)
                        continue
                    }
                    require(size in 1..MaxVideoPacketBytes) { "Invalid video packet length: $size" }
                    val data = stream.source.readByteArray(size.toLong())
                    val isConfig = (ptsAndFlags and ScrcpyProtocol.PacketFlagConfig) != 0L
                    val isKeyFrame = (ptsAndFlags and ScrcpyProtocol.PacketFlagKeyFrame) != 0L
                    if (isConfig) config = data

                    val epoch = surfaceEpoch.get()
                    if (decoderEpoch != epoch) {
                        release()
                        awaitingKeyFrame = true
                    }
                    if (width == 0 || height == 0 || !surfaceValid || !surface.isValid) continue
                    if (!isConfig && awaitingKeyFrame && !isKeyFrame) continue

                    submitPacket(epoch, data, ptsAndFlags, isConfig)
                }
            } catch (error: Exception) {
                throw decoderError ?: error
            } finally {
                withContext(NonCancellable) { release() }
                runCatching { stream.close() }
            }
        }

    /**
     * 解析服务端下发的会话配置包（当前用于同步视频宽高变化）。
     */
    private suspend fun handleSessionPacket(fields: ByteBuffer) {
        fields.position(4)
        val nextWidth = fields.int
        val nextHeight = fields.int
        require(nextWidth in 1..MaxVideoDimension && nextHeight in 1..MaxVideoDimension) {
            "Invalid video size"
        }
        if (nextWidth != width || nextHeight != height) {
            release()
            width = nextWidth
            height = nextHeight
            config = null
            awaitingKeyFrame = true
            onVideoSize(width, height)
        }
    }

    /**
     * 将视频配置帧或媒体帧送入解码泵，并妥善处理旧 Surface 失效引起的异步异常。
     */
    private suspend fun submitPacket(
        epoch: Long,
        data: ByteArray,
        ptsAndFlags: Long,
        isConfig: Boolean,
    ) {
        try {
            val existing = pump
            val decoder = existing ?: configure(epoch)
            if (!isConfig) {
                awaitingKeyFrame = false
                decoder.queue(data, ptsAndFlags and ScrcpyProtocol.PacketPtsMask)
            } else if (existing != null) {
                // configure() 首次创建时已自动提交过缓存的 CSD，仅已存在的解码器需要补发
                decoder.queue(data, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
            }
        } catch (error: Exception) {
            // 部分硬件解码器会异步上报旧 Surface 已销毁的异常；若已切换到新 Surface 则忽略并重建解码器
            if (epoch == surfaceEpoch.get() && surfaceValid) throw error
            release()
            awaitingKeyFrame = true
        }
    }

    /**
     * 绑定新的渲染目标 [Surface] 并递增代次标记，触发下一关键帧到来时重建解码器。
     */
    fun setSurface(next: Surface) {
        awaitingKeyFrame = true
        surface = next
        surfaceValid = next.isValid
        surfaceEpoch.incrementAndGet()
    }

    /**
     * 清除当前渲染目标状态，暂停向 Surface 输出帧。
     */
    fun clearSurface() {
        surfaceValid = false
        awaitingKeyFrame = true
        surfaceEpoch.incrementAndGet()
    }

    /**
     * 停止视频解码并关闭底层流以唤醒可能阻塞的读取操作。
     */
    fun stop() {
        running = false
        runCatching { stream.close() }
    }

    /**
     * 根据当前视频尺寸和 [codecId] 创建并配置新的 [MediaCodecPump]。
     */
    private suspend fun configure(epoch: Long): MediaCodecPump {
        val mime =
            when (codecId) {
                ScrcpyProtocol.CodecH264 -> MediaFormat.MIMETYPE_VIDEO_AVC
                ScrcpyProtocol.CodecH265 -> MediaFormat.MIMETYPE_VIDEO_HEVC
                ScrcpyProtocol.CodecAv1 -> "video/av01"
                ScrcpyProtocol.CodecVp8 -> MediaFormat.MIMETYPE_VIDEO_VP8
                ScrcpyProtocol.CodecVp9 -> MediaFormat.MIMETYPE_VIDEO_VP9
                else -> error("Unsupported video codec: $codecId")
            }
        val decoder =
            MediaCodecPump(
                onOutput = { codec, index, info ->
                    codec.releaseOutputBuffer(
                        index,
                        surfaceValid &&
                            epoch == surfaceEpoch.get() &&
                            surface.isValid &&
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0,
                    )
                },
                onError = { error ->
                    if (epoch == surfaceEpoch.get() && surfaceValid) {
                        decoderError = error
                        stop()
                    }
                },
            )
        pump = decoder
        decoderEpoch = epoch
        decoder.configure(MediaFormat.createVideoFormat(mime, width, height), surface)
        config?.let { decoder.queue(it, 0L, MediaCodec.BUFFER_FLAG_CODEC_CONFIG) }
        return decoder
    }

    /**
     * 释放当前关联的解码泵实例。
     */
    private suspend fun release() {
        val decoder = pump
        pump = null
        decoder?.close()
    }

    private companion object {
        const val MaxVideoDimension = 32_768
        const val MaxVideoPacketBytes = 10_000_000
    }
}
