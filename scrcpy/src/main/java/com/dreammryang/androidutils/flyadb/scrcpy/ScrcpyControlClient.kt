package com.dreammryang.androidutils.flyadb.scrcpy

import android.view.KeyEvent
import com.flyfishxu.kadb.stream.AdbStream

/**
 * Scrcpy 控制通道同步写入客户端。
 *
 * 负责将本地触控、按键、剪贴板文本及视频重置等控制指令序列化并线程安全地发送至远端。
 *
 * @property stream 已建立的 Scrcpy 控制 ADB 流。
 */
class ScrcpyControlClient(
    private val stream: AdbStream,
) {
    private val lock = Any()

    @Volatile
    private var videoWidth: Int = 0

    @Volatile
    private var videoHeight: Int = 0

    /**
     * 更新当前远端视频流分辨率，用于触控坐标的等比映射。
     *
     * @param width 远端视频宽度。
     * @param height 远端视频高度。
     */
    fun updateVideoSize(width: Int, height: Int) {
        videoWidth = width
        videoHeight = height
    }

    /**
     * 将本地触控事件快照映射为远端屏幕坐标并发送触控注入包。
     *
     * @param event 触控事件快照。
     */
    fun sendTouch(event: MirrorTouchEvent) {
        val width = videoWidth
        val height = videoHeight
        val action = ScrcpyProtocol.motionAction(event.actionMasked) ?: return
        val point =
            MirrorCoordinateMapper.map(
                x = event.x,
                y = event.y,
                surfaceWidth = event.surfaceWidth,
                surfaceHeight = event.surfaceHeight,
                videoWidth = width,
                videoHeight = height,
            ) ?: return

        send(
            ScrcpyProtocol.touch(
                action = action,
                pointerId = event.pointerId.toLong(),
                x = point.x,
                y = point.y,
                screenWidth = point.screenWidth,
                screenHeight = point.screenHeight,
                pressure = event.pressure,
                actionButton = event.actionButton,
                buttons = event.buttons,
            ),
        )
    }

    /**
     * 向远端设备注入一次完整按键点击（按下并抬起）。
     *
     * @param keyCode Android 键码（如 `KeyEvent.KEYCODE_HOME`）。
     */
    fun sendKey(keyCode: Int) {
        send(
            ScrcpyProtocol.keyEvent(KeyEvent.ACTION_DOWN, keyCode),
            ScrcpyProtocol.keyEvent(KeyEvent.ACTION_UP, keyCode),
        )
    }

    /**
     * 通过剪贴板同步并粘贴方式向远端设备发送文本内容。
     *
     * @param text 待发送文本；空字符串直接忽略。
     */
    fun sendText(text: String) {
        if (text.isEmpty()) return
        send(ScrcpyProtocol.setClipboard(text = text, paste = true))
    }

    /**
     * 请求远端服务端重置视频编码器并立即输出新的配置帧与关键帧。
     */
    fun resetVideo() {
        send(ScrcpyProtocol.resetVideo())
    }

    /**
     * 发送返回键或唤醒亮屏指令（若远端处于息屏状态则优先唤醒屏幕）。
     */
    fun sendBackOrScreenOn() {
        send(
            ScrcpyProtocol.backOrScreenOn(KeyEvent.ACTION_DOWN),
            ScrcpyProtocol.backOrScreenOn(KeyEvent.ACTION_UP),
        )
    }

    /**
     * 在互斥锁保护下依次写入一个或多个控制包并刷新输出流。
     */
    private fun send(vararg packets: ByteArray) {
        synchronized(lock) {
            for (bytes in packets) {
                stream.sink.write(bytes)
            }
            stream.sink.flush()
        }
    }
}
