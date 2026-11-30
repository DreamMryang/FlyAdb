package com.dreammryang.androidutils.flyadb.core.files

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.RemoteFileEntry
import com.dreammryang.androidutils.flyadb.core.validation.FileNamePolicy
import java.io.File
import java.util.UUID

/**
 * 本机文件系统管理与 SAF URI 读写辅助类。
 *
 * 提供本地存储目录浏览、创建目录、删除、重命名、SAF 选中文件缓存拷贝以及导出目录清理能力。
 *
 * @property context Android 应用上下文。
 */
class LocalFileManager(
    private val context: Context,
) {
    /**
     * 获取默认浏览的本机公共下载目录路径。
     */
    fun defaultBrowsePath(): String =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath

    /**
     * 列出本机指定目录下的文件与子目录（目录优先，按名称不区分大小写排序）。
     *
     * @param path 目标本地目录路径。
     */
    fun listDirectory(path: String): Result<List<RemoteFileEntry>> = runCatching {
        val dir = File(path)
        require(dir.exists()) { appString(R.string.files_dir_not_exist) }
        require(dir.isDirectory) { appString(R.string.files_not_a_directory) }
        val children = dir.listFiles()
            ?: error(appString(R.string.files_list_dir_permission))
        children
            .asSequence()
            .filter { it.name != "." && it.name != ".." }
            .map { file ->
                RemoteFileEntry(
                    name = file.name,
                    path = file.absolutePath,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                )
            }
            .sortedWith(compareBy<RemoteFileEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })
            .toList()
    }

    /**
     * 在 [parentPath] 下创建名为 [name] 的子目录。
     */
    fun createDirectory(parentPath: String, name: String): Result<Unit> = runCatching {
        require(FileNamePolicy.isValid(name)) { appString(R.string.files_name_no_separator) }
        val target = File(parentPath, name)
        require(!target.exists()) { appString(R.string.files_name_exists) }
        require(target.mkdir()) { appString(R.string.files_mkdir_failed) }
    }

    /**
     * 删除本机指定路径的文件或目录（目录支持递归删除）。
     */
    fun delete(path: String, isDirectory: Boolean): Result<Unit> = runCatching {
        val target = File(path)
        require(target.exists()) { appString(R.string.files_target_not_exist) }
        val ok = if (isDirectory) target.deleteRecursively() else target.delete()
        require(ok) { appString(R.string.error_delete_failed) }
    }

    /**
     * 重命名本机文件或目录。
     */
    fun rename(path: String, newName: String): Result<Unit> = runCatching {
        val safeName = newName.trim()
        require(safeName.isNotEmpty()) { appString(R.string.files_rename_name_empty) }
        require(FileNamePolicy.isValid(safeName)) { appString(R.string.files_name_no_separator) }
        val source = File(path)
        require(source.exists()) { appString(R.string.files_target_not_exist) }
        val target = File(source.parentFile, safeName)
        require(!target.exists()) { appString(R.string.files_name_exists) }
        require(source.renameTo(target)) { appString(R.string.error_rename_failed) }
    }

    /**
     * 从 SAF [Uri] 解析可读的文件显示名称。
     */
    fun displayName(uri: Uri): String {
        val fromCursor =
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) {
                    cursor.getString(nameIndex)
                } else {
                    null
                }
            }

        return fromCursor
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "selected-${System.currentTimeMillis()}"
    }

    /**
     * 将 SAF [Uri] 指向的内容复制到应用私有缓存目录并返回临时 [File]。
     * 若复制失败会自动清理临时任务目录。
     */
    fun copyToCache(uri: Uri, preferredName: String = displayName(uri)): File {
        val taskDir = File(context.cacheDir, "picked/${UUID.randomUUID()}").apply { mkdirs() }
        val target = File(taskDir, FileNamePolicy.sanitize(preferredName))
        try {
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { appString(R.string.files_cannot_read_picked) }
                target.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (error: Throwable) {
            taskDir.deleteRecursively()
            throw error
        }
        return target
    }

    /**
     * 在导出缓存目录下生成指定包名对应的 APK 目标文件（调用前自动清理旧导出缓存）。
     */
    fun createExportApkFile(packageName: String): File {
        val safeName = FileNamePolicy.sanitize(packageName).ifBlank { "app" }
        return File(prepareExportApkDir(context), "$safeName.apk")
    }

    /**
     * 将本地 [file] 内容写入用户通过 SAF 选择的输出 [uri]。
     */
    fun copyToUri(file: File, uri: Uri) {
        context.contentResolver.openOutputStream(uri).use { output ->
            requireNotNull(output) { appString(R.string.files_cannot_write_save_location) }
            file.inputStream().use { input ->
                input.copyTo(output)
            }
        }
    }

    internal companion object {
        /**
         * 准备 APK 导出缓存目录并清理其中残留的历史 `.apk` 临时文件。
         */
        fun prepareExportApkDir(context: Context): File {
            val targetDir = File(context.cacheDir, "exported-apps").apply { mkdirs() }
            targetDir.listFiles()
                ?.filter { it.isFile && it.extension.equals("apk", ignoreCase = true) }
                ?.forEach { file -> runCatching { file.delete() } }
            return targetDir
        }
    }
}
