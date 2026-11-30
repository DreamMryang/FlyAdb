package com.dreammryang.androidutils.flyadb.ui.localapps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.adbTransferRunning
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLogger
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticModule
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.localapps.LocalAppExporter
import com.dreammryang.androidutils.flyadb.core.localapps.LocalInstalledApp
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 本机应用提取安装页面 UI 状态快照。 */
data class LocalAppsUiState(
    val query: String = "",
    val apps: List<LocalInstalledApp> = emptyList(),
    val loading: Boolean = false,
    val operationStatus: OperationStatus = OperationStatus.Idle,
) {
    /** 按关键词过滤后的本机应用列表。 */
    val filteredApps: List<LocalInstalledApp>
        get() {
            val keyword = query.trim()
            return if (keyword.isBlank()) {
                apps
            } else {
                apps.filter {
                    it.label.contains(keyword, ignoreCase = true) ||
                        it.packageName.contains(keyword, ignoreCase = true)
                }
            }
        }
}

/**
 * 本机已装用户应用浏览与一键提取推送安装 ViewModel。
 */
class LocalAppsViewModel(
    private val exporter: LocalAppExporter = CoreServices.localAppExporter,
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(LocalAppsUiState())
    val uiState: StateFlow<LocalAppsUiState> = state.asStateFlow()

    /** 加载本机已安装的用户应用列表；[force] 为 `true` 时忽略缓存重新扫描。 */
    fun loadApps(force: Boolean = false) {
        if (!force && state.value.apps.isNotEmpty()) return
        state.update { snapshot ->
            snapshot.copy(
                loading = true,
                operationStatus = OperationStatus.Running(appString(R.string.localapps_loading)),
            )
        }
        viewModelScope.launch {
            try {
                val apps = exporter.listUserApps()
                state.update { snapshot ->
                    snapshot.copy(
                        apps = apps,
                        loading = false,
                        operationStatus =
                            OperationStatus.Success(
                                appString(R.string.localapps_loaded_count, apps.size)
                            ),
                    )
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                DiagnosticLogger.record(
                    module = DiagnosticModule.Apps,
                    operation = appString(R.string.localapps_op_read),
                    message = appString(R.string.localapps_read_failed),
                    suggestion =
                        error.message ?: appString(R.string.localapps_confirm_read_permission),
                    cause = error,
                )
                state.update { snapshot ->
                    snapshot.copy(
                        loading = false,
                        operationStatus =
                            OperationStatus.Failed(
                                text = appString(R.string.localapps_read_failed),
                                suggestion =
                                    error.message
                                        ?: appString(R.string.localapps_confirm_read_permission),
                            ),
                    )
                }
            }
        }
    }

    /** 更新搜索关键词。 */
    fun onQueryChanged(value: String) {
        state.update { snapshot -> snapshot.copy(query = value) }
    }

    /** 将选中的本机应用导出并推送安装到当前已连接的远端设备。 */
    fun installToDevice(app: LocalInstalledApp) {
        if (state.value.operationStatus is OperationStatus.Running) return
        if (!app.installable) {
            state.update { snapshot ->
                snapshot.copy(
                    operationStatus =
                        OperationStatus.Failed(
                            text = appString(R.string.localapps_unsupported_app),
                            suggestion = appString(R.string.localapps_split_apk_hint),
                        )
                )
            }
            return
        }

        state.update { snapshot ->
            snapshot.copy(
                operationStatus =
                    OperationStatus.Running(appString(R.string.common_exporting_arg, app.label))
            )
        }
        viewModelScope.launch {
            val apkFile =
                try {
                    exporter.exportSingleApk(app)
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    DiagnosticLogger.record(
                        module = DiagnosticModule.Apps,
                        operation = appString(R.string.localapps_op_export),
                        target = app.packageName,
                        message = appString(R.string.localapps_export_failed),
                        suggestion =
                            error.message ?: appString(R.string.localapps_export_failed_hint),
                        cause = error,
                    )
                    state.update { snapshot ->
                        snapshot.copy(
                            operationStatus =
                                OperationStatus.Failed(
                                    text = appString(R.string.localapps_export_failed),
                                    suggestion =
                                        error.message
                                            ?: appString(R.string.localapps_export_failed_hint),
                                )
                        )
                    }
                    return@launch
                }

            state.update { snapshot ->
                snapshot.copy(
                    operationStatus =
                        OperationStatus.Running(
                            appString(R.string.common_installing_arg, app.label)
                        )
                )
            }
            try {
                when (
                    val result =
                        adbRepository.install(apkFile) { transferred, total ->
                            state.update { snapshot ->
                                snapshot.copy(
                                    operationStatus =
                                        adbTransferRunning(
                                            transferringLabel =
                                                appString(
                                                    R.string.common_transferring_arg,
                                                    app.label,
                                                ),
                                            finishingLabel =
                                                appString(
                                                    R.string.common_installing_arg,
                                                    app.label,
                                                ),
                                            transferred = transferred,
                                            total = total,
                                        )
                                )
                            }
                        }
                ) {
                    is AdbOperationResult.Success -> {
                        state.update { snapshot ->
                            snapshot.copy(
                                operationStatus =
                                    OperationStatus.Success(
                                        appString(R.string.localapps_install_success, app.label)
                                    )
                            )
                        }
                    }
                    is AdbOperationResult.Failure -> {
                        state.update { snapshot ->
                            snapshot.copy(
                                operationStatus =
                                    OperationStatus.Failed(result.message, result.suggestion)
                            )
                        }
                    }
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                DiagnosticLogger.record(
                    module = DiagnosticModule.Install,
                    operation = appString(R.string.localapps_op_install),
                    target = app.packageName,
                    message = appString(R.string.localapps_install_failed),
                    suggestion = error.message ?: appString(R.string.localapps_install_failed_hint),
                    cause = error,
                )
                state.update { snapshot ->
                    snapshot.copy(
                        operationStatus =
                            OperationStatus.Failed(
                                text = appString(R.string.localapps_install_failed),
                                suggestion =
                                    error.message
                                        ?: appString(R.string.localapps_install_failed_hint),
                            )
                    )
                }
            } finally {
                apkFile.delete()
            }
        }
    }
}
