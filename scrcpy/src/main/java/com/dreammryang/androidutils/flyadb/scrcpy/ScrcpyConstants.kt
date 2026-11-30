package com.dreammryang.androidutils.flyadb.scrcpy

/**
 * Scrcpy 投屏模块常量与通用工具。
 */
object ScrcpyConstants {
    /** 内置 Scrcpy 服务端版本号。 */
    const val ServerVersion = "5.0.1"

    /** Assets 中预置的服务端 JAR 资源路径。 */
    const val ServerAssetPath = "scrcpy/scrcpy-server-v5.0.1"

    /** 推送到目标设备上的服务端 JAR 临时路径。 */
    const val RemoteServerPath = "/data/local/tmp/flyadb-scrcpy-server-v5.0.1.jar"

    /** 默认视频长边最大像素尺寸。 */
    const val DefaultMaxSize = 1280

    /** 默认最大帧率（FPS）。 */
    const val DefaultMaxFps = 30

    /** 默认视频编码码率（bps）。 */
    const val DefaultVideoBitRate = 4_000_000

    /** 连接服务端抽象套接字时的最大重试次数。 */
    const val ConnectRetryCount = 80

    /** 每次连接重试之间的等待间隔（毫秒）。 */
    const val ConnectRetryDelayMillis = 100L

    /**
     * 将无符号整型会话标识（SCID）格式化为 8 位小写十六进制字符串。
     *
     * @param scid 31 位随机正整数会话标识。
     */
    fun formatScid(scid: UInt): String = scid.toString(16).padStart(8, '0')
}

/**
 * Scrcpy 投屏编码会话参数配置。
 *
 * @property maxSize 视频长边最大像素尺寸。
 * @property maxFps 最大目标帧率。
 * @property videoBitRate 视频编码码率（bps）。
 */
data class ScrcpyOptions(
    val maxSize: Int = ScrcpyConstants.DefaultMaxSize,
    val maxFps: Int = ScrcpyConstants.DefaultMaxFps,
    val videoBitRate: Int = ScrcpyConstants.DefaultVideoBitRate,
) {
    /**
     * 生成用于诊断日志的格式化参数摘要文本。
     */
    fun diagnosticText(): String = "max_size=$maxSize, max_fps=$maxFps, video_bit_rate=$videoBitRate"
}
