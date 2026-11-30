package com.dreammryang.androidutils.flyadb.core.model

data class AppInfo(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val enabled: Boolean = true,
)
