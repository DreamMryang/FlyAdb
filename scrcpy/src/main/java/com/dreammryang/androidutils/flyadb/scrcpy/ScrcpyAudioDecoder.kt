package com.dreammryang.androidutils.flyadb.scrcpy

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import com.flyfishxu.kadb.stream.AdbStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Scrcpy 音频流解复用与低延迟播放解码器。
 *
 * 支持 PCM 原始音频直通以及 AAC / Opus / FLAC 音频经由 [MediaCodecPump] 解码后直接写入 [AudioTrack]，
 * 避免每帧拷贝 PCM 字节数组。
 *
 * @property stream 音频数据 ADB 流。
 * @property codecId 握手阶段协商的音频编码标识（`0` 表示禁用，`1` 表示远端采集失败）。
 */
class ScrcpyAudioDecoder(
    private val stream: AdbStream,
    private val codecId: Int,
) {
    @Volatile private var running = true
    private var pump: MediaCodecPump? = null
    private var track: AudioTrack? = null
    private var sampleRate = 0
    private var channelCount = 0

    /**
     * 启动音频流读取、解码与播放循环，直至流结束或被停止。
     */
    suspend fun start() =
        withContext(Dispatchers.IO) {
            val header = ByteArray(ScrcpyProtocol.PacketHeaderLength)
            val fields = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
            try {
                // 0/1 为 Scrcpy 音频握手哨兵值（禁用/采集失败），并非真实编解码器 ID
                if (codecId == AudioCodecDisabled) return@withContext
                check(codecId != AudioCodecFailed) { "Device audio capture failed" }
                while (running) {
                    currentCoroutineContext().ensureActive()
                    stream.source.readFully(header)
                    fields.rewind()
                    val ptsAndFlags = fields.long
                    val size = fields.int
                    require(size in 1..MaxAudioPacketBytes) { "Invalid audio packet length: $size" }
                    val data = stream.source.readByteArray(size.toLong())
                    if (codecId == ScrcpyProtocol.CodecRaw) {
                        val audioTrack = ensureTrack(DefaultSampleRate, DefaultChannelCount)
                        val written = audioTrack.write(data, 0, data.size)
                        check(written == data.size) { "Audio write failed: $written" }
                        continue
                    }
                    val isConfig = (ptsAndFlags and ScrcpyProtocol.PacketFlagConfig) != 0L
                    if (pump == null) configure(if (isConfig) data else null)
                    if (!isConfig) pump?.queue(data, ptsAndFlags and ScrcpyProtocol.PacketPtsMask)
                }
            } finally {
                withContext(NonCancellable) { pump?.close() }
                pump = null
                releaseTrack()
                runCatching { stream.close() }
            }
        }

    /**
     * 停止音频解码并关闭底层流以唤醒可能阻塞的读取操作。
     */
    fun stop() {
        running = false
        runCatching { stream.close() }
    }

    /**
     * 根据 [codecId] 与可选的 CSD 配置帧初始化音频解码泵。
     */
    private suspend fun configure(config: ByteArray?) {
        val mime =
            when (codecId) {
                ScrcpyProtocol.CodecAac -> MediaFormat.MIMETYPE_AUDIO_AAC
                ScrcpyProtocol.CodecOpus -> MediaFormat.MIMETYPE_AUDIO_OPUS
                ScrcpyProtocol.CodecFlac -> MediaFormat.MIMETYPE_AUDIO_FLAC
                else -> error("Unsupported audio codec: $codecId")
            }
        val format = MediaFormat.createAudioFormat(mime, DefaultSampleRate, DefaultChannelCount)
        config?.let { format.setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
        val decoder =
            MediaCodecPump(
                onFormat = { output ->
                    ensureTrack(
                        output.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                        output.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                    )
                },
                onOutput = { codec, index, info ->
                    try {
                        val audioTrack = track
                        if (
                            audioTrack != null &&
                                (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                info.size > 0
                        ) {
                            val pcm = requireNotNull(codec.getOutputBuffer(index))
                            pcm.position(info.offset)
                            pcm.limit(info.offset + info.size)
                            while (running && pcm.hasRemaining()) {
                                val written =
                                    audioTrack.write(pcm, pcm.remaining(), AudioTrack.WRITE_BLOCKING)
                                check(written > 0) { "Audio write failed: $written" }
                            }
                        }
                    } finally {
                        codec.releaseOutputBuffer(index, false)
                    }
                },
                onError = { stop() },
            )
        pump = decoder
        decoder.configure(format)
    }

    /**
     * 确保存在匹配指定采样率与声道数的 [AudioTrack]；若参数变化则重建播放实例。
     */
    private fun ensureTrack(rate: Int, channels: Int): AudioTrack {
        val existing = track
        if (existing != null && sampleRate == rate && channelCount == channels) return existing
        releaseTrack()
        val mask =
            if (channels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val bufferSize = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        require(bufferSize > 0) { "Unsupported audio output format" }
        val created =
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setChannelMask(mask)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build(),
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    }
                }
                .build()
                .also { it.play() }
        track = created
        sampleRate = rate
        channelCount = channels
        return created
    }

    /**
     * 停止并释放当前持有的 [AudioTrack]。
     */
    private fun releaseTrack() {
        runCatching { track?.stop() }
        runCatching { track?.release() }
        track = null
    }

    private companion object {
        const val DefaultSampleRate = 48_000
        const val DefaultChannelCount = 2
        const val MaxAudioPacketBytes = 1_000_000
        const val AudioCodecDisabled = 0
        const val AudioCodecFailed = 1
    }
}
