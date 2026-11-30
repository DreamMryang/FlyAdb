package com.dreammryang.androidutils.flyadb.scrcpy

import kotlin.math.roundToInt

/**
 * 映射后的远端设备屏幕坐标与目标分辨率。
 *
 * @property x 远端设备屏幕 X 坐标。
 * @property y 远端设备屏幕 Y 坐标。
 * @property screenWidth 远端设备屏幕宽度。
 * @property screenHeight 远端设备屏幕高度。
 */
data class RemotePoint(
    val x: Int,
    val y: Int,
    val screenWidth: Int,
    val screenHeight: Int,
)

/**
 * 投屏画面触控坐标映射器。
 *
 * 将本地渲染视图（Surface）上的触控坐标，按等比缩放居中的黑边区域（Letterbox）换算为远端设备真实分辨率坐标。
 */
object MirrorCoordinateMapper {
    /**
     * 将本地视图坐标 ([x], [y]) 映射为远端设备屏幕坐标。
     *
     * @param x 本地视图 X 坐标。
     * @param y 本地视图 Y 坐标。
     * @param surfaceWidth 本地渲染视图宽度。
     * @param surfaceHeight 本地渲染视图高度。
     * @param videoWidth 远端视频流宽度。
     * @param videoHeight 远端视频流高度。
     * @return 落在有效画面区域内的远端坐标；若尺寸无效或触控点位于黑边区域则返回 `null`。
     */
    fun map(
        x: Float,
        y: Float,
        surfaceWidth: Int,
        surfaceHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
    ): RemotePoint? {
        val viewport = viewport(surfaceWidth, surfaceHeight, videoWidth, videoHeight) ?: return null
        if (x < viewport.left || y < viewport.top) return null
        if (x > viewport.left + viewport.width || y > viewport.top + viewport.height) return null

        val remoteX =
            ((x - viewport.left) / viewport.width * videoWidth)
                .roundToInt()
                .coerceIn(0, videoWidth - 1)
        val remoteY =
            ((y - viewport.top) / viewport.height * videoHeight)
                .roundToInt()
                .coerceIn(0, videoHeight - 1)

        return RemotePoint(
            x = remoteX,
            y = remoteY,
            screenWidth = videoWidth,
            screenHeight = videoHeight,
        )
    }

    /**
     * 计算视频画面在当前 Surface 中等比居中显示的有效矩形区域。
     */
    private fun viewport(
        surfaceWidth: Int,
        surfaceHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
    ): Viewport? {
        if (surfaceWidth <= 0 || surfaceHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return null
        }
        val scale =
            minOf(
                surfaceWidth.toFloat() / videoWidth.toFloat(),
                surfaceHeight.toFloat() / videoHeight.toFloat(),
            )
        val width = videoWidth * scale
        val height = videoHeight * scale
        return Viewport(
            left = (surfaceWidth - width) / 2f,
            top = (surfaceHeight - height) / 2f,
            width = width,
            height = height,
        )
    }

    private data class Viewport(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    )
}
