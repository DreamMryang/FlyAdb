package com.dreammryang.androidutils.flyadb.scrcpy

import com.dreammryang.androidutils.flyadb.core.model.MirrorQualityPreset

/**
 * 将投屏画质预设（流畅 / 均衡 / 高清）映射为对应的 [ScrcpyOptions] 编码参数。
 */
internal val MirrorQualityPreset.options: ScrcpyOptions
    get() =
        when (this) {
            MirrorQualityPreset.Smooth -> ScrcpyOptions(maxSize = 1024, maxFps = 30, videoBitRate = 2_000_000)
            MirrorQualityPreset.Balanced -> ScrcpyOptions()
            MirrorQualityPreset.High -> ScrcpyOptions(maxSize = 1920, maxFps = 60, videoBitRate = 8_000_000)
        }
