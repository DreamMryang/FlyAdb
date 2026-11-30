package com.dreammryang.androidutils.flyadb.core.model

/**
 * APK 安装时的 ADB `pm install` 可选参数配置。
 *
 * @property allowDowngrade 允许降级安装（`-d`）。
 * @property allowTestPackages 允许安装测试包（`-t`）。
 * @property grantRuntimePermissions 安装后自动授予全部运行时权限（`-g`）。
 */
data class ApkInstallOptions(
    val allowDowngrade: Boolean = false,
    val allowTestPackages: Boolean = false,
    val grantRuntimePermissions: Boolean = false,
) {
    /** 转换为传递给 `Kadb.install` / `Kadb.installMultiple` 的参数数组。 */
    fun toAdbFlags(): Array<String> =
        buildList {
            if (allowDowngrade) add("-d")
            if (allowTestPackages) add("-t")
            if (grantRuntimePermissions) add("-g")
        }.toTypedArray()
}
