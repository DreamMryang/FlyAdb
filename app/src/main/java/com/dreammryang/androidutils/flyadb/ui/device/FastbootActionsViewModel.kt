package com.dreammryang.androidutils.flyadb.ui.device

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fastboot 快捷操作面板类型（刷写分区 / 临时启动 / 固件包浏览 / 切换 A/B 槽位）。 */
internal enum class FastbootPanel { Flash, Boot, Archive, Slot }

/** 固件压缩包内的镜像条目摘要。 */
internal data class ArchiveEntry(val name: String, val size: Long)

/** Fastboot 操作弹窗 UI 状态快照。 */
internal data class FastbootActionsState(
    val panel: FastbootPanel? = null,
    val image: Uri? = null,
    val name: String = "",
    val size: Long = -1,
    val partition: String = "",
    val slot: String = "",
    val entries: List<ArchiveEntry> = emptyList(),
    val busy: Boolean = false,
    val progress: Float? = null,
    val bytesPerSecond: Long = 0,
    val status: String = "",
    val failed: Boolean = false,
    val completed: Boolean = false,
)

/**
 * Fastboot 刷写、临时启动、固件 ZIP 解压及 A/B 槽位切换 ViewModel。
 */
internal class FastbootActionsViewModel : ViewModel() {
    private val state = MutableStateFlow(FastbootActionsState())
    val uiState = state.asStateFlow()
    private var currentSession: String? = null
    private var job: Job? = null
    private var archive: File? = null
    private var extracted: File? = null
    private val results = mutableMapOf<Pair<FastbootPanel, String>, Pair<String, Boolean>>()

    fun open(panel: FastbootPanel) {
        if (state.value.busy) return
        clearFiles()
        val session = CoreServices.fastbootOtgManager.currentSessionId()
        currentSession = session
        val previous = session?.let { results[panel to it] }
        state.value = FastbootActionsState(panel = panel, status = previous?.first.orEmpty(), failed = previous?.second ?: false)
    }
    fun close() {
        if (state.value.busy) return
        clearFiles()
        currentSession = null
        state.value = FastbootActionsState()
    }
    fun partition(value: String) { state.update { it.copy(partition = value, status = "", failed = false, completed = false) } }
    fun slot(value: String) { state.update { it.copy(slot = value, status = "", failed = false, completed = false) } }
    fun cancel() { job?.cancel() }

    fun select(uri: Uri?) {
        if (uri == null || state.value.busy) return
        val panel = state.value.panel
        job = viewModelScope.launch {
            state.update { it.copy(busy = true, progress = null, status = "", failed = false, completed = false, image = null, name = "", entries = emptyList()) }
            var pendingArchive: File? = null
            try {
                val (name, size) = withContext(Dispatchers.IO) {
                    val name = runCatching { CoreServices.localFileManager.displayName(uri) }.getOrElse { uri.lastPathSegment.orEmpty() }
                    val size = runCatching {
                        CoreServices.context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
                        } ?: -1L
                    }.getOrDefault(-1L)
                    name to size
                }
                if (panel == FastbootPanel.Archive) {
                    val temp = withContext(Dispatchers.IO) {
                        File.createTempFile("fastboot-zip-", ".zip", CoreServices.context.cacheDir).also { pendingArchive = it }
                    }
                    archive?.delete(); archive = null
                    val entries = withContext(Dispatchers.IO) {
                        requireNotNull(CoreServices.context.contentResolver.openInputStream(uri)).use { input ->
                            temp.outputStream().use { output -> copyFirmwareData(input, output) }
                        }
                        ZipFile(temp).use { zip -> zip.entries().asSequence().filterNot { it.isDirectory }.map { ArchiveEntry(it.name, it.size) }.toList() }
                    }
                    archive = temp
                    pendingArchive = null
                    state.update { it.copy(name = name, size = size, entries = entries, busy = false) }
                } else {
                    extracted?.delete(); extracted = null
                    state.update { it.copy(image = uri, name = name, size = size, busy = false) }
                }
            } catch (e: CancellationException) { state.update { it.copy(busy = false, status = appString(R.string.fb_action_cancelled)) }; throw e }
            catch (e: Exception) { state.update { it.copy(busy = false, status = e.message.orEmpty(), failed = true) } }
            finally { pendingArchive?.delete() }
        }
    }

    fun selectEntry(entry: ArchiveEntry, panel: FastbootPanel) {
        val source = archive ?: return
        if (state.value.busy) return
        job = viewModelScope.launch {
            state.update { it.copy(busy = true, status = "", failed = false) }
            var temp: File? = null
            try {
                val image = withContext(Dispatchers.IO) {
                    File.createTempFile("fastboot-image-", ".img", CoreServices.context.cacheDir).also { temp = it }
                }
                withContext(Dispatchers.IO) {
                    ZipFile(source).use { zip ->
                        val item = requireNotNull(zip.getEntry(entry.name))
                        zip.getInputStream(item).use { input -> image.outputStream().use { output -> copyFirmwareData(input, output) } }
                    }
                }
                extracted?.delete(); extracted = image
                state.update { it.copy(panel = panel, image = Uri.fromFile(image), name = entry.name.substringAfterLast('/'), size = image.length(), busy = false, entries = emptyList()) }
                archive?.delete(); archive = null
            } catch (e: CancellationException) { temp?.delete(); state.update { it.copy(busy = false, status = appString(R.string.fb_action_cancelled)) }; throw e }
            catch (e: Exception) { temp?.delete(); state.update { it.copy(busy = false, status = e.message.orEmpty(), failed = true) } }
        }
    }

    fun exportEntry(entry: ArchiveEntry, destination: Uri?) {
        val source = archive ?: return
        if (destination == null || state.value.busy) return
        job = viewModelScope.launch {
            state.update { it.copy(busy = true, status = "", failed = false) }
            try {
                withContext(Dispatchers.IO) {
                    ZipFile(source).use { zip ->
                        val item = requireNotNull(zip.getEntry(entry.name))
                        zip.getInputStream(item).use { input ->
                            requireNotNull(CoreServices.context.contentResolver.openOutputStream(destination, "wt")).use { output -> copyFirmwareData(input, output) }
                        }
                    }
                }
                state.update { it.copy(busy = false, status = appString(R.string.fb_exported)) }
            } catch (e: CancellationException) { state.update { it.copy(busy = false, status = appString(R.string.fb_export_incomplete), failed = true) }; throw e }
            catch (e: Exception) { state.update { it.copy(busy = false, status = appString(R.string.fb_export_incomplete) + "\n" + e.message.orEmpty(), failed = true) } }
        }
    }

    fun start() {
        val snapshot = state.value
        val session = currentSession ?: run {
            state.update { it.copy(status = appString(R.string.fastboot_not_connected), failed = true) }
            return
        }
        if (snapshot.busy || snapshot.image == null) return
        val target = if (snapshot.panel == FastbootPanel.Flash) fastbootPartitionTarget(snapshot.partition, snapshot.slot) ?: return else ""
        job = viewModelScope.launch {
            state.update { it.copy(busy = true, progress = null, status = "", failed = false, completed = false) }
            try {
                var last = 0L
                val started = android.os.SystemClock.elapsedRealtime()
                val result = runFastbootImage(
                    action = if (snapshot.panel == FastbootPanel.Flash) "flash" else "boot",
                    partition = target,
                    uri = snapshot.image,
                    session = session,
                ) { current, total ->
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - last >= 200 || current == total) {
                        last = now
                        state.update { it.copy(progress = if (total > 0) current.toFloat() / total else null, bytesPerSecond = current * 1000 / (now - started).coerceAtLeast(1)) }
                    }
                }
                results[requireNotNull(snapshot.panel) to session] = result to false
                state.update { it.copy(busy = false, progress = null, status = result, completed = true) }
            } catch (e: CancellationException) {
                val message = appString(if (snapshot.panel == FastbootPanel.Flash) R.string.fb_cancelled_partial else R.string.fb_action_cancelled)
                results[requireNotNull(snapshot.panel) to session] = message to true
                state.update { it.copy(busy = false, progress = null, status = message, failed = true) }
                throw e
            }
            catch (e: Exception) {
                val message = e.message.orEmpty()
                results[requireNotNull(snapshot.panel) to session] = message to true
                state.update { it.copy(busy = false, progress = null, status = message, failed = true) }
            }
        }
    }

    fun switchSlot(slot: String) {
        val session = currentSession ?: run {
            state.update { it.copy(status = appString(R.string.fastboot_not_connected), failed = true) }
            return
        }
        if (state.value.busy) return
        job = viewModelScope.launch {
            state.update { it.copy(busy = true, status = "", failed = false) }
            try {
                when (val result = CoreServices.adbRepository.fastbootCommand("set_active:$slot", session)) {
                    is AdbOperationResult.Success -> { results[FastbootPanel.Slot to session] = result.data to false; state.update { it.copy(busy = false, status = result.data, completed = true) } }
                    is AdbOperationResult.Failure -> {
                        val message = result.output.orEmpty() + "\n" + result.suggestion
                        results[FastbootPanel.Slot to session] = message to true
                        state.update { it.copy(busy = false, status = message, failed = true) }
                    }
                }
            } catch (e: CancellationException) { state.update { it.copy(busy = false, status = appString(R.string.fb_action_cancelled)) }; throw e }
            catch (e: Exception) { state.update { it.copy(busy = false, status = e.message.orEmpty(), failed = true) } }
        }
    }
    private fun clearFiles() { archive?.delete(); archive = null; extracted?.delete(); extracted = null }
    override fun onCleared() { job?.cancel(); clearFiles() }
}

internal fun fastbootPartitionTarget(partition: String, slot: String): String? {
    if (!partition.matches(Regex("[A-Za-z0-9_.-]+")) || slot !in setOf("", "a", "b")) return null
    if (slot.isNotEmpty() && Regex("_[ab]$").containsMatchIn(partition)) return null
    return partition + if (slot.isEmpty()) "" else "_$slot"
}

private suspend fun runFastbootImage(
    action: String,
    partition: String,
    uri: Uri,
    session: String,
    onProgress: (Long, Long) -> Unit,
): String = withContext(Dispatchers.IO) {
    require(action in setOf("flash", "boot")) { "Use flash or boot" }
    require(action != "flash" || partition.matches(Regex("[A-Za-z0-9_.-]+"))) { "Invalid partition" }
    suspend fun run(stream: FileInputStream, size: Long): String {
        require(size > 0) { "Image is empty" }
        return when (val result = CoreServices.adbRepository.fastbootImage(action, partition, stream, size, null, session, onProgress)) {
            is AdbOperationResult.Success -> result.data
            is AdbOperationResult.Failure -> error(listOfNotNull(result.output?.takeLast(350), "${result.message}: ${result.suggestion}").joinToString("\n"))
        }
    }
    val descriptor = requireNotNull(CoreServices.context.contentResolver.openFileDescriptor(uri, "r")) { "Cannot open image" }
    ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
        val size = descriptor.statSize
        val seekable = runCatching { stream.channel.position(); true }.getOrDefault(false)
        if (size > 0 && seekable) {
            run(stream, size)
        } else {
            // Some document providers expose a pipe or omit the size; spool once for random access.
            val temp = File.createTempFile("fastboot-image-", ".tmp", CoreServices.context.cacheDir)
            try {
                temp.outputStream().use { output -> copyFirmwareData(stream, output) }
                FileInputStream(temp).use { run(it, temp.length()) }
            } finally {
                temp.delete()
            }
        }
    }
}

private suspend fun copyFirmwareData(input: InputStream, output: OutputStream) {
    val buffer = ByteArray(1024 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) return
        output.write(buffer, 0, count)
    }
}
