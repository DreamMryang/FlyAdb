package com.dreammryang.androidutils.flyadb.core.localapps

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.files.LocalFileManager
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本机已安装用户应用扫描与单 APK 导出器。
 *
 * @property context Android 应用上下文。
 */
class LocalAppExporter(
    private val context: Context,
) {
    private val packageManager: PackageManager = context.packageManager

    /**
     * 扫描本机带有桌面启动入口的非系统应用（排除自身），按可导出状态与名称排序返回。
     */
    suspend fun listUserApps(): List<LocalInstalledApp> =
        withContext(Dispatchers.IO) {
            launchableApplications()
                .asSequence()
                .filter { it.isUserApp() }
                .map { appInfo ->
                    val source = appInfo.sourceDir.orEmpty()
                    val sourceFile = File(source)
                    val splitFiles =
                        appInfo.splitSourceDirs
                            ?.map(::File)
                            .orEmpty()
                    val baseReadable = sourceFile.isFile && sourceFile.canRead()
                    val allSplitsReadable = splitFiles.all { it.isFile && it.canRead() }
                    val isSingle = splitFiles.isEmpty() && sourceFile.extension.equals("apk", ignoreCase = true)
                    val totalSize =
                        if (baseReadable && allSplitsReadable) {
                            sourceFile.length() + splitFiles.sumOf { it.length() }
                        } else {
                            0L
                        }
                    LocalInstalledApp(
                        packageName = appInfo.packageName,
                        label = appInfo.loadLabel(packageManager).toString().ifBlank { appInfo.packageName },
                        sourcePath = source,
                        versionName = versionName(appInfo.packageName),
                        isSingleApk = isSingle,
                        apkSizeBytes = totalSize,
                        splitPaths = if (allSplitsReadable) splitFiles.map { it.absolutePath } else emptyList(),
                    )
                }
                .sortedWith(
                    compareBy<LocalInstalledApp> { !it.installable }
                        .thenBy { it.label.lowercase(Locale.ROOT) },
                )
                .toList()
        }

    /**
     * 将本机指定应用的单一 APK 安装包复制到应用缓存目录，供后续推送安装至目标设备。
     *
     * @param app 待导出的本机应用信息（必须为可导出的单 APK 应用）。
     * @return 导出后的临时 APK 文件。
     */
    suspend fun exportSingleApk(app: LocalInstalledApp): File =
        withContext(Dispatchers.IO) {
            require(app.installable) { appString(R.string.localapps_not_exportable) }
            val source = File(app.sourcePath)
            require(source.isFile && source.canRead()) { appString(R.string.localapps_cannot_read_apk) }

            val targetDir = LocalFileManager.prepareExportApkDir(context)
            val target = File(targetDir, "${app.packageName}-${System.currentTimeMillis()}.apk")
            FileInputStream(source).use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            target
        }

    /**
     * 查询所有具备桌面 Launcher 入口的应用信息（去重）。
     */
    private fun launchableApplications(): List<ApplicationInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, 0)
            }
        return resolveInfos
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .mapNotNull { packageName -> applicationInfo(packageName) }
    }

    private fun applicationInfo(packageName: String): ApplicationInfo? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()

    private fun versionName(packageName: String): String =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L)).versionName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0).versionName
            }
        }.getOrNull().orEmpty()

    private fun ApplicationInfo.isUserApp(): Boolean {
        val systemFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
        return flags and systemFlags == 0 && packageName != context.packageName
    }
}
