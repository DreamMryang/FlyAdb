package com.dreammryang.androidutils.flyadb.core.localapps

data class LocalInstalledApp(
    val packageName: String,
    val label: String,
    val sourcePath: String,
    val versionName: String,
    val isSingleApk: Boolean,
    val apkSizeBytes: Long,
    val splitPaths: List<String> = emptyList(),
) {
    val totalApkCount: Int = if (isSingleApk) 1 else 1 + splitPaths.size
    val installable: Boolean = apkSizeBytes > 0L && (isSingleApk || splitPaths.isNotEmpty())
}
