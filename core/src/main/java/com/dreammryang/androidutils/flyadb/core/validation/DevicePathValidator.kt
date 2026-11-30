package com.dreammryang.androidutils.flyadb.core.validation

import androidx.annotation.StringRes
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.AppText

object DevicePathValidator {
    fun pathError(value: String, @StringRes labelRes: Int = R.string.unit_device_path): AppText.Res? {
        return when {
            value.isBlank() -> null
            !value.startsWith("/") -> AppText.Res(R.string.error_device_path_prefix, AppText.Res(labelRes))
            else -> null
        }
    }
}
