package com.dreammryang.androidutils.flyadb.core.model

import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.R

enum class MirrorQualityPreset(
    @param:StringRes val labelRes: Int,
) {
    Smooth(labelRes = R.string.mirror_quality_smooth),
    Balanced(labelRes = R.string.mirror_quality_balanced),
    High(labelRes = R.string.mirror_quality_high),
    ;

    companion object {
        fun fromName(name: String?): MirrorQualityPreset {
            return entries.firstOrNull { it.name == name } ?: Balanced
        }
    }
}
