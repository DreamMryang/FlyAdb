package com.dreammryang.androidutils.flyadb.scrcpy

import android.view.KeyEvent
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Scrcpy v5.0.1 音视频帧头常量及控制通道二进制消息序列化器。
 */
object ScrcpyProtocol {
    /** H.264 视频编码标识。 */
    const val CodecH264 = 0x68323634

    /** H.265 / HEVC 视频编码标识。 */
    const val CodecH265 = 0x68323635

    /** AV1 视频编码标识。 */
    const val CodecAv1 = 0x00617631

    /** VP8 视频编码标识。 */
    const val CodecVp8 = 0x00767038

    /** VP9 视频编码标识。 */
    const val CodecVp9 = 0x00767039

    /** Opus 音频编码标识。 */
    const val CodecOpus = 0x6f707573

    /** AAC 音频编码标识。 */
    const val CodecAac = 0x00616163

    /** FLAC 音频编码标识。 */
    const val CodecFlac = 0x666c6163

    /** PCM 原始音频流标识。 */
    const val CodecRaw = 0x00726177

    /** 握手阶段设备名称字段长度（字节）。 */
    const val DeviceNameLength = 64

    /** 媒体数据包头长度（8 字节 PTS+Flags + 4 字节 Payload 长度）。 */
    const val PacketHeaderLength = 12

    /** 帧头标志位：会话配置变更包（例如视频分辨率变化）。 */
    const val PacketFlagSession = 1L shl 63

    /** 帧头标志位：编解码器配置数据（CSD / SPS / PPS）。 */
    const val PacketFlagConfig = 1L shl 62

    /** 帧头标志位：视频关键帧（IDR）。 */
    const val PacketFlagKeyFrame = 1L shl 61

    /** 从 64 位头部字段中提取 PTS 时间戳的掩码。 */
    const val PacketPtsMask = (1L shl 61) - 1

    /** 剪贴板文本同步允许的最大 UTF-8 字节长度。 */
    const val ClipboardTextMaxBytes = 240_000

    private const val TypeInjectKeycode = 0
    private const val TypeInjectTouchEvent = 2
    private const val TypeBackOrScreenOn = 4
    private const val TypeSetClipboard = 9
    private const val TypeResetVideo = 17

    /**
     * 编码按键注入控制包。
     *
     * @param action 按键动作（`KeyEvent.ACTION_DOWN` / `KeyEvent.ACTION_UP`）。
     * @param keyCode Android 键码。
     * @param repeat 重复次数。
     * @param metaState 修饰键状态掩码。
     */
    fun keyEvent(
        action: Int,
        keyCode: Int,
        repeat: Int = 0,
        metaState: Int = 0,
    ): ByteArray =
        ByteBuffer.allocate(14).order(ByteOrder.BIG_ENDIAN)
            .put(TypeInjectKeycode.toByte())
            .put(action.toByte())
            .putInt(keyCode)
            .putInt(repeat)
            .putInt(metaState)
            .array()

    /**
     * 编码设置远端剪贴板控制包（支持自动触发粘贴），并在超长时按 UTF-8 字符边界安全截断。
     *
     * @param text 要同步的文本内容。
     * @param paste 是否同步后立即触发粘贴。
     * @param sequence 请求序号。
     */
    fun setClipboard(
        text: String,
        paste: Boolean = true,
        sequence: Long = 0L,
    ): ByteArray {
        val encoded = text.toByteArray(Charsets.UTF_8)
        var length = minOf(encoded.size, ClipboardTextMaxBytes)
        // 截断时必须回退到多字节 UTF-8 序列起始位置，避免破坏字符编码
        if (length < encoded.size) {
            while (length > 0 && (encoded[length].toInt() and 0xc0) == 0x80) length--
        }
        val bytes = if (length == encoded.size) encoded else encoded.copyOf(length)
        return ByteBuffer.allocate(14 + bytes.size).order(ByteOrder.BIG_ENDIAN)
            .put(TypeSetClipboard.toByte())
            .putLong(sequence)
            .put(if (paste) 1 else 0)
            .putInt(bytes.size)
            .put(bytes)
            .array()
    }

    /**
     * 编码触控事件注入控制包。
     *
     * @param action Scrcpy 触控动作码（由 [motionAction] 转换）。
     * @param pointerId 指针 ID。
     * @param x 远端屏幕 X 坐标。
     * @param y 远端屏幕 Y 坐标。
     * @param screenWidth 远端屏幕宽度。
     * @param screenHeight 远端屏幕高度。
     * @param pressure 归一化的触控压力（`0.0..1.0`）。
     * @param actionButton 触发动作的按键。
     * @param buttons 当前按下的按键状态掩码。
     */
    fun touch(
        action: Int,
        pointerId: Long,
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int,
        pressure: Float,
        actionButton: Int = 0,
        buttons: Int = 0,
    ): ByteArray =
        ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN)
            .put(TypeInjectTouchEvent.toByte())
            .put(action.toByte())
            .putLong(pointerId)
            .putInt(x)
            .putInt(y)
            .putShort(screenWidth.toShort())
            .putShort(screenHeight.toShort())
            .putShort(unsignedFixedPoint16(pressure))
            .putInt(actionButton)
            .putInt(buttons)
            .array()

    /**
     * 编码返回键或唤醒亮屏控制包。
     */
    fun backOrScreenOn(action: Int = KeyEvent.ACTION_DOWN): ByteArray =
        byteArrayOf(TypeBackOrScreenOn.toByte(), action.toByte())

    /**
     * 编码重置视频编码器控制包（用于 Surface 重建后强制刷新关键帧）。
     */
    fun resetVideo(): ByteArray = byteArrayOf(TypeResetVideo.toByte())

    /**
     * 将 Android [MotionEvent] 动作码映射为 Scrcpy 协议触控动作码；不支持的动作返回 `null`。
     */
    fun motionAction(action: Int): Int? =
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 1
            MotionEvent.ACTION_MOVE -> 2
            MotionEvent.ACTION_CANCEL -> 3
            else -> null
        }

    /**
     * 将 `[0.0, 1.0]` 范围的浮点压力值量化为 16 位无符号定点数（u16）。
     */
    private fun unsignedFixedPoint16(value: Float): Short {
        val clamped = value.coerceIn(0f, 1f)
        return if (clamped >= 1f) {
            0xffff.toShort()
        } else {
            (clamped * 65536f).roundToInt().coerceIn(0, 0xfffe).toShort()
        }
    }
}
