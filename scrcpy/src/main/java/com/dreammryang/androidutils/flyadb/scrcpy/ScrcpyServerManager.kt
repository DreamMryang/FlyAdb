package com.dreammryang.androidutils.flyadb.scrcpy

import android.content.Context
import com.flyfishxu.kadb.Kadb
import okio.source

/**
 * Scrcpy 服务端部署与启动命令构造器。
 *
 * @property context Android 应用上下文，用于读取内置 assets 中的服务端 JAR。
 */
class ScrcpyServerManager(
    private val context: Context,
) {
    /**
     * 将内置的 Scrcpy 服务端 JAR 推送至目标设备 `/data/local/tmp/` 目录。
     *
     * @param kadb 已连接的 Kadb 会话。
     */
    fun pushServer(kadb: Kadb) {
        context.assets.open(ScrcpyConstants.ServerAssetPath).use { input ->
            kadb.push(
                input.source(),
                ScrcpyConstants.RemoteServerPath,
                420,
                System.currentTimeMillis(),
            )
        }
    }

    /**
     * 构造通过 `app_process` 启动远端 Scrcpy 服务端的 Shell 命令行。
     *
     * @param scid 会话唯一标识。
     * @param options 视频分辨率、帧率与码率参数。
     * @param audioEnabled 是否启用音频采集与传输。
     */
    fun buildStartCommand(
        scid: UInt,
        options: ScrcpyOptions,
        audioEnabled: Boolean,
    ): String {
        val socketId = ScrcpyConstants.formatScid(scid)
        return listOf(
            "CLASSPATH=${ScrcpyConstants.RemoteServerPath}",
            "app_process",
            "/",
            "com.genymobile.scrcpy.Server",
            ScrcpyConstants.ServerVersion,
            "scid=$socketId",
            "log_level=info",
            "video=true",
            "audio=${if (audioEnabled) "true" else "false"}",
            "audio_codec=aac",
            "control=true",
            "tunnel_forward=true",
            "max_size=${options.maxSize}",
            "max_fps=${options.maxFps}",
            "video_bit_rate=${options.videoBitRate}",
        ).joinToString(" ")
    }
}
