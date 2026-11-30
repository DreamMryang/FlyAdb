package com.dreammryang.androidutils.flyadb.ui.apps

import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.apps.DeviceAppsProbe
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.files.LocalFileManager
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.AppInfo
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 远端应用管理页面 UI 状态快照。
 */
data class AppsUiState(
    val activeDevice: AdbDevice? = null,
    val sessionKind: AdbSessionKind = AdbSessionKind.None,
    val query: String = "",
    val filter: AppFilter = AppFilter.All,
    val apps: List<AppInfo> = emptyList(),
    val selectedPackages: Set<String> = emptySet(),
    val iconRevision: Long = 0,
    val pendingAction: AppPendingAction? = null,
    val pendingExportPackage: String? = null,
    val pendingBatchExport: Boolean = false,
    val operationStatus: OperationStatus = OperationStatus.Idle,
    val loading: Boolean = false,
    val batchRunning: Boolean = false,
) {
    /** 当前是否处于多选模式。 */
    val selectionMode: Boolean
        get() = selectedPackages.isNotEmpty()

    /** 根据分类标签与搜索关键词过滤后的应用列表。 */
    val filteredApps: List<AppInfo>
        get() {
            val typedApps =
                when (filter) {
                    AppFilter.All -> apps
                    AppFilter.User -> apps.filterNot { it.isSystem }
                    AppFilter.System -> apps.filter { it.isSystem }
                    AppFilter.Frozen -> apps.filterNot { it.enabled }
                }
            return if (query.isBlank()) {
                typedApps
            } else {
                typedApps.filter {
                    it.packageName.contains(query, ignoreCase = true) ||
                        it.label.contains(query, ignoreCase = true)
                }
            }
        }
}

/** 远端应用列表分类筛选枚举。 */
enum class AppFilter(@param:StringRes val labelRes: Int) {
    All(R.string.apps_filter_all),
    User(R.string.apps_filter_user),
    System(R.string.apps_filter_system),
    Frozen(R.string.apps_filter_frozen),
}

/** 需用户二次确认的危险/批量应用操作模型。 */
sealed interface AppPendingAction {
    data class Uninstall(val packageName: String) : AppPendingAction
    data class SetEnabled(val packageName: String, val enabled: Boolean, val isSystem: Boolean) : AppPendingAction
    data class BatchUninstall(val packages: List<String>) : AppPendingAction
    data class BatchSetEnabled(val packages: List<String>, val enabled: Boolean, val hasSystem: Boolean) : AppPendingAction
}

/**
 * 远端应用管理页面 ViewModel。
 *
 * 优先通过目标端轻量探针 [DeviceAppsProbe] 拉取应用名称与图标，探针不可用时自动降级到 `pm list packages`。
 */
class AppsViewModel(
    private val fileManager: LocalFileManager = CoreServices.localFileManager,
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(AppsUiState())

    /** 应用管理页面 UI 状态流。 */
    val uiState: StateFlow<AppsUiState> = state.asStateFlow()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loadJob: Job? = null
    private var lastLoadedDeviceId: String? = null
    @Volatile private var probe: DeviceAppsProbe? = null

    init {
        viewModelScope.launch {
            adbRepository.recentDevices.collect { devices ->
                val connected = devices.firstOrNull { it.connectionState == ConnectionState.Connected }
                val kind = adbRepository.sessionKind()
                val prevId = lastLoadedDeviceId
                state.update { snapshot ->
                    snapshot.copy(
                        activeDevice = connected,
                        sessionKind = kind,
                        apps = if (connected == null) emptyList() else snapshot.apps,
                        selectedPackages = if (connected?.id != prevId) emptySet() else snapshot.selectedPackages,
                        operationStatus = if (connected == null) OperationStatus.Idle else snapshot.operationStatus,
                    )
                }
                if (connected != null && kind != AdbSessionKind.UsbFastboot && connected.id != prevId) {
                    lastLoadedDeviceId = connected.id
                    loadApps(force = true)
                } else if (connected == null) {
                    lastLoadedDeviceId = null
                }
            }
        }
    }

    /** 更新搜索关键词。 */
    fun onQueryChanged(value: String) {
        state.update { snapshot -> snapshot.copy(query = value) }
    }

    /** 切换应用分类筛选标签。 */
    fun onFilterChanged(filter: AppFilter) {
        state.update { snapshot -> snapshot.copy(filter = filter) }
    }

    /** 切换指定包名的选中状态。 */
    fun toggleSelection(packageName: String) {
        state.update { snapshot ->
            val next =
                if (packageName in snapshot.selectedPackages) {
                    snapshot.selectedPackages - packageName
                } else {
                    snapshot.selectedPackages + packageName
                }
            snapshot.copy(selectedPackages = next)
        }
    }

    /** 全选当前筛选结果中的所有应用。 */
    fun selectAllFiltered() {
        state.update { snapshot ->
            snapshot.copy(selectedPackages = snapshot.filteredApps.map { it.packageName }.toSet())
        }
    }

    /** 清空多选状态。 */
    fun clearSelection() {
        state.update { snapshot -> snapshot.copy(selectedPackages = emptySet()) }
    }

    /**
     * 加载远端设备已安装应用列表；[force] 为 `true` 时强制重建探针并刷新。
     */
    fun loadApps(force: Boolean = false) {
        val kind = adbRepository.sessionKind()
        if (kind == AdbSessionKind.None || kind == AdbSessionKind.UsbFastboot) return
        if (!force && state.value.apps.isNotEmpty()) return
        val previous = loadJob
        previous?.cancel()
        loadJob =
            viewModelScope.launch {
                previous?.join()
                state.update { snapshot ->
                    snapshot.copy(
                        loading = true,
                        operationStatus = OperationStatus.Running(appString(R.string.apps_loading_list)),
                    )
                }
                try {
                    val apps =
                        withContext(Dispatchers.IO + NonCancellable) {
                            runCatching { probe?.close() }
                            probe = null
                            val opened = DeviceAppsProbe.open(CoreServices.context, CoreServices.kadbManager)
                            probe = opened
                            opened.list()
                        }
                    val validPackages = apps.map { it.packageName }.toSet()
                    state.update { snapshot ->
                        snapshot.copy(
                            apps = apps,
                            selectedPackages = snapshot.selectedPackages.intersect(validPackages),
                            iconRevision = snapshot.iconRevision + 1,
                            loading = false,
                            operationStatus = OperationStatus.Success(appString(R.string.apps_loaded_count, apps.size)),
                        )
                    }
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    withContext(Dispatchers.IO + NonCancellable) {
                        runCatching { probe?.close() }
                        probe = null
                    }
                    val fallback = adbRepository.listPackages()
                    val fallbackApps = (fallback as? AdbOperationResult.Success)?.data.orEmpty()
                    val validPackages = fallbackApps.map { it.packageName }.toSet()
                    state.update { snapshot ->
                        snapshot.copy(
                            apps = fallbackApps,
                            selectedPackages = snapshot.selectedPackages.intersect(validPackages),
                            iconRevision = snapshot.iconRevision + 1,
                            loading = false,
                            operationStatus =
                                when (fallback) {
                                    is AdbOperationResult.Success ->
                                        OperationStatus.Failed(
                                            appString(R.string.apps_probe_unavailable),
                                            appString(R.string.apps_probe_unavailable_hint),
                                        )
                                    is AdbOperationResult.Failure ->
                                        OperationStatus.Failed(fallback.message, fallback.suggestion)
                                },
                        )
                    }
                }
            }
    }

    /** 按需异步加载指定包名的应用图标，失败时静默返回 `null`。 */
    suspend fun loadIcon(packageName: String): Bitmap? =
        try {
            probe?.icon(packageName)
        } catch (_: IOException) {
            null
        } catch (_: IllegalStateException) {
            null
        }

    /** 页面销毁时等待加载任务结束并安全关闭远端探针进程。 */
    override fun onCleared() {
        val loading = loadJob
        cleanupScope.launch {
            loading?.join()
            runCatching { probe?.close() }
            probe = null
        }
        super.onCleared()
    }

    /** 启动指定应用。 */
    fun launchApp(packageName: String) {
        runAppAction(appString(R.string.apps_launching, packageName)) {
            adbRepository.launchApp(packageName)
        }
    }

    /** 强行停止指定应用。 */
    fun forceStopApp(packageName: String) {
        runAppAction(appString(R.string.apps_stopping, packageName)) {
            adbRepository.forceStopApp(packageName)
        }
    }

    /** 请求卸载指定应用（弹出二次确认弹窗）。 */
    fun uninstallApp(packageName: String) {
        state.update { snapshot ->
            snapshot.copy(pendingAction = AppPendingAction.Uninstall(packageName))
        }
    }

    /** 请求启用或冻结指定应用（弹出二次确认弹窗）。 */
    fun setAppEnabled(app: AppInfo, enabled: Boolean) {
        state.update { snapshot ->
            snapshot.copy(
                pendingAction =
                    AppPendingAction.SetEnabled(
                        packageName = app.packageName,
                        enabled = enabled,
                        isSystem = app.isSystem,
                    ),
            )
        }
    }

    /** 请求批量卸载当前选中的应用。 */
    fun requestBatchUninstall() {
        val packages = state.value.selectedPackages.toList()
        if (packages.isEmpty()) return
        state.update { it.copy(pendingAction = AppPendingAction.BatchUninstall(packages)) }
    }

    /** 请求批量启用或冻结当前选中的应用。 */
    fun requestBatchSetEnabled(enabled: Boolean) {
        val selected = state.value.selectedPackages
        if (selected.isEmpty()) return
        val matched = state.value.apps.filter { it.packageName in selected }
        state.update {
            it.copy(
                pendingAction =
                    AppPendingAction.BatchSetEnabled(
                        packages = matched.map { app -> app.packageName },
                        enabled = enabled,
                        hasSystem = matched.any { app -> app.isSystem },
                    ),
            )
        }
    }

    /** 触发批量导出 APK 的目录选择器。 */
    fun requestBatchExport() {
        if (state.value.selectedPackages.isEmpty()) return
        state.update { it.copy(pendingBatchExport = true) }
    }

    /** 将选中的应用 APK 批量导出到用户通过 SAF 选择的目录 [treeUri]。 */
    fun exportSelectedToTree(treeUri: Uri?) {
        val selected = state.value.selectedPackages.toList()
        state.update { it.copy(pendingBatchExport = false) }
        if (treeUri == null || selected.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            val resolver = CoreServices.context.contentResolver
            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val parentDocUri = treeDocId?.let { DocumentsContract.buildDocumentUriUsingTree(treeUri, it) }

            if (parentDocUri == null) {
                state.update {
                    it.copy(
                        operationStatus =
                            OperationStatus.Failed(
                                appString(R.string.apps_save_apk_failed),
                                appString(R.string.apps_save_apk_hint),
                            ),
                    )
                }
                return@launch
            }

            executeBatch(packages = selected, refreshAfter = false) { pkg ->
                val temp = fileManager.createExportApkFile(pkg)
                try {
                    when (val result = adbRepository.exportAppApk(pkg, temp)) {
                        is AdbOperationResult.Success -> {
                            val docUri =
                                runCatching {
                                    DocumentsContract.createDocument(
                                        resolver,
                                        parentDocUri,
                                        "application/vnd.android.package-archive",
                                        "$pkg.apk",
                                    )
                                }.getOrNull()
                            if (docUri != null && runCatching { fileManager.copyToUri(result.data, docUri) }.isSuccess) {
                                null
                            } else {
                                appString(R.string.apps_save_apk_failed) to appString(R.string.apps_save_apk_hint)
                            }
                        }
                        is AdbOperationResult.Failure -> result.message to result.suggestion
                    }
                } finally {
                    runCatching { temp.delete() }
                }
            }
        }
    }

    /** 请求导出单个应用的 APK（打开文件保存选择器）。 */
    fun requestExport(packageName: String) {
        state.update { snapshot -> snapshot.copy(pendingExportPackage = packageName) }
    }

    /** 将待导出的单个应用 APK 保存到用户选定的目标 [uri]。 */
    fun exportPendingApp(uri: Uri?) {
        val packageName = state.value.pendingExportPackage ?: return
        state.update { snapshot -> snapshot.copy(pendingExportPackage = null) }
        if (uri == null) return

        state.update { snapshot ->
            snapshot.copy(
                operationStatus = OperationStatus.Running(appString(R.string.common_exporting_arg, packageName)),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val target = fileManager.createExportApkFile(packageName)
            try {
                when (val result = adbRepository.exportAppApk(packageName, target)) {
                    is AdbOperationResult.Success -> saveExportedApk(result.data, uri)
                    is AdbOperationResult.Failure -> {
                        state.update { snapshot ->
                            snapshot.copy(
                                operationStatus = OperationStatus.Failed(result.message, result.suggestion),
                            )
                        }
                    }
                }
            } finally {
                runCatching { target.delete() }
            }
        }
    }

    /** 取消当前待确认的应用操作弹窗。 */
    fun cancelPendingAction() {
        state.update { snapshot -> snapshot.copy(pendingAction = null) }
    }

    /** 确认并执行当前待确认的应用操作。 */
    fun confirmPendingAction() {
        val action = state.value.pendingAction ?: return
        state.update { snapshot -> snapshot.copy(pendingAction = null) }
        when (action) {
            is AppPendingAction.Uninstall ->
                runAppAction(
                    runningText = appString(R.string.apps_uninstalling, action.packageName),
                    refreshAfterSuccess = true,
                ) {
                    adbRepository.uninstall(action.packageName)
                }
            is AppPendingAction.SetEnabled ->
                runAppAction(
                    runningText =
                        if (action.enabled) appString(R.string.apps_enabling, action.packageName)
                        else appString(R.string.apps_disabling, action.packageName),
                    refreshAfterSuccess = true,
                ) {
                    adbRepository.setAppEnabled(action.packageName, action.enabled)
                }
            is AppPendingAction.BatchUninstall ->
                viewModelScope.launch {
                    executeBatch(packages = action.packages, refreshAfter = true) { pkg ->
                        when (val res = adbRepository.uninstall(pkg)) {
                            is AdbOperationResult.Success -> null
                            is AdbOperationResult.Failure -> res.message to res.suggestion
                        }
                    }
                }
            is AppPendingAction.BatchSetEnabled ->
                viewModelScope.launch {
                    executeBatch(packages = action.packages, refreshAfter = true) { pkg ->
                        when (val res = adbRepository.setAppEnabled(pkg, action.enabled)) {
                            is AdbOperationResult.Success -> null
                            is AdbOperationResult.Failure -> res.message to res.suggestion
                        }
                    }
                }
        }
    }

    /**
     * 统一执行批量包名操作，并实时更新进度百分比与最终汇总状态。
     *
     * @param packages 待处理的包名列表。
     * @param refreshAfter 全部完成后是否强制刷新应用列表。
     * @param step 单个包名的执行闭包，成功返回 `null`，失败返回 `(message, suggestion)`。
     */
    private suspend fun executeBatch(
        packages: List<String>,
        refreshAfter: Boolean,
        step: suspend (String) -> Pair<String, String>?,
    ) {
        if (packages.isEmpty()) return
        state.update {
            it.copy(
                batchRunning = true,
                operationStatus =
                    OperationStatus.Running(
                        text = appString(R.string.apps_batch_progress, 1, packages.size, packages.first()),
                        progress = 0f,
                    ),
            )
        }
        var succeeded = 0
        var lastError: Pair<String, String>? = null
        packages.forEachIndexed { index, pkg ->
            state.update {
                it.copy(
                    operationStatus =
                        OperationStatus.Running(
                            text = appString(R.string.apps_batch_progress, index + 1, packages.size, pkg),
                            progress = index.toFloat() / packages.size,
                        ),
                )
            }
            val error = step(pkg)
            if (error == null) {
                succeeded++
            } else {
                lastError = error
            }
        }
        state.update {
            it.copy(
                batchRunning = false,
                selectedPackages = emptySet(),
                operationStatus =
                    if (succeeded == packages.size || lastError == null) {
                        OperationStatus.Success(appString(R.string.apps_batch_done, succeeded, packages.size))
                    } else {
                        OperationStatus.Failed(
                            text = appString(R.string.apps_batch_done, succeeded, packages.size) + " · " + lastError.first,
                            suggestion = lastError.second,
                        )
                    },
            )
        }
        if (refreshAfter) {
            loadApps(force = true)
        }
    }

    private fun runAppAction(
        runningText: String,
        refreshAfterSuccess: Boolean = false,
        action: suspend () -> AdbOperationResult<Unit>,
    ) {
        state.update { snapshot ->
            snapshot.copy(operationStatus = OperationStatus.Running(runningText))
        }
        viewModelScope.launch {
            when (val result = action()) {
                is AdbOperationResult.Success -> {
                    state.update { snapshot ->
                        snapshot.copy(
                            operationStatus = OperationStatus.Success(appString(R.string.apps_operation_complete)),
                        )
                    }
                    if (refreshAfterSuccess) {
                        loadApps(force = true)
                    }
                }
                is AdbOperationResult.Failure -> {
                    state.update { snapshot ->
                        snapshot.copy(
                            operationStatus = OperationStatus.Failed(result.message, result.suggestion),
                        )
                    }
                }
            }
        }
    }

    private fun saveExportedApk(file: File, uri: Uri) {
        runCatching {
            fileManager.copyToUri(file, uri)
        }.fold(
            onSuccess = {
                state.update { snapshot ->
                    snapshot.copy(
                        operationStatus = OperationStatus.Success(appString(R.string.apps_export_complete)),
                    )
                }
            },
            onFailure = { error ->
                state.update { snapshot ->
                    snapshot.copy(
                        operationStatus =
                            OperationStatus.Failed(
                                text = appString(R.string.apps_save_apk_failed),
                                suggestion = error.message ?: appString(R.string.apps_save_apk_hint),
                            ),
                    )
                }
            },
        )
    }
}
