package com.dreammryang.androidutils.flyadb.ui.install

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.adbTransferRunning
import com.dreammryang.androidutils.flyadb.core.files.LocalFileManager
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.ApkInstallOptions
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.model.operationCatching
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.source

/**
 * 本地 APK 安装页面 UI 状态快照。
 */
data class InstallApkUiState(
    val selectedName: String? = null,
    val selectedUriText: String? = null,
    val selectedSizeBytes: Long? = null,
    val isBundle: Boolean = false,
    val installEnabled: Boolean = false,
    val options: ApkInstallOptions = ApkInstallOptions(),
    val operationStatus: OperationStatus = OperationStatus.Idle,
)

/**
 * 本地 APK 安装页面 ViewModel，负责 SAF 文件选择校验、流式直传安装、Split 归档解包及取消控制。
 */
class InstallApkViewModel(
    private val fileManager: LocalFileManager = CoreServices.localFileManager,
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(InstallApkUiState())
    val uiState: StateFlow<InstallApkUiState> = state.asStateFlow()

    private var selectedUri: Uri? = null
    private var installJob: Job? = null
    private var generation = 0L

    /** 处理用户通过 SAF 选中的 APK / APKS / XAPK 文件 URI，校验格式与魔数并更新界面状态。 */
    fun onApkSelected(uri: Uri?) {
        if (uri == null) return
        if (state.value.operationStatus is OperationStatus.Running) return
        selectedUri = uri
        state.update { snapshot ->
            snapshot.copy(
                selectedName = null,
                selectedUriText = uri.toString(),
                selectedSizeBytes = null,
                isBundle = false,
                installEnabled = false,
                operationStatus = OperationStatus.Idle,
            )
        }
        viewModelScope.launch {
            val inspected = operationCatching {
                withContext(Dispatchers.IO) {
                    Triple(
                        fileManager.displayName(uri),
                        fileManager.querySize(uri),
                        fileManager.hasZipHeader(uri),
                    )
                }
            }
                .getOrElse { error ->
                    if (selectedUri == uri) {
                        state.update { snapshot ->
                            snapshot.copy(
                                operationStatus =
                                    OperationStatus.Failed(
                                        appString(R.string.install_read_failed),
                                        error.message
                                            ?: appString(R.string.install_confirm_file_exists),
                                    )
                            )
                        }
                    }
                    return@launch
                }
            if (selectedUri != uri) return@launch
            val (name, sizeBytes, hasZipHeader) = inspected
            val isBundle = isBundleFileName(name)
            val isApk = isApkFileName(name)
            val looksLikeApkWithoutExt = !name.contains('.') && hasZipHeader
            val valid = ((isApk || isBundle) && hasZipHeader) || looksLikeApkWithoutExt
            state.update { snapshot ->
                snapshot.copy(
                    selectedName = name,
                    selectedUriText = uri.toString(),
                    selectedSizeBytes = sizeBytes,
                    isBundle = isBundle,
                    installEnabled = valid,
                    operationStatus =
                        if (valid) {
                            OperationStatus.Idle
                        } else {
                            OperationStatus.Failed(
                                appString(R.string.install_wrong_file_type),
                                appString(R.string.install_select_apk_hint),
                            )
                        },
                )
            }
        }
    }

    /** 更新安装参数选项。 */
    fun onOptionsChanged(options: ApkInstallOptions) {
        if (state.value.operationStatus is OperationStatus.Running) return
        state.update { snapshot -> snapshot.copy(options = options) }
    }

    /** 取消正在进行的 APK 传输或安装任务。 */
    fun onCancelClick() {
        val activeJob = installJob ?: return
        if (!activeJob.isActive) return
        generation++
        activeJob.cancel()
        state.update { snapshot ->
            snapshot.copy(
                installEnabled = selectedUri != null,
                operationStatus =
                    OperationStatus.Failed(
                        text = appString(R.string.install_cancelled),
                        suggestion = appString(R.string.install_select_local_apk_hint),
                    ),
            )
        }
    }

    /** 将已选 APK（流式直传或归档解包）安装到当前已连接设备。 */
    fun onInstallClick() {
        if (state.value.operationStatus is OperationStatus.Running) return
        if (!state.value.installEnabled) return
        val uri = selectedUri
        if (uri == null) {
            state.update { snapshot ->
                snapshot.copy(
                    installEnabled = false,
                    operationStatus =
                        OperationStatus.Failed(
                            appString(R.string.install_no_apk_selected),
                            appString(R.string.install_select_local_apk_hint),
                        ),
                )
            }
            return
        }

        val currentGeneration = ++generation
        val snapshotState = state.value
        val displayName = snapshotState.selectedName ?: "package.apk"
        val options = snapshotState.options

        state.update { snapshot ->
            snapshot.copy(
                installEnabled = false,
                operationStatus =
                    OperationStatus.Running(
                        if (snapshotState.isBundle) {
                            appString(R.string.install_extracting_bundle)
                        } else {
                            appString(R.string.install_preparing)
                        }
                    ),
            )
        }

        installJob =
            viewModelScope.launch {
                try {
                    val result =
                        if (snapshotState.isBundle) {
                            installBundle(uri, displayName, options, currentGeneration)
                        } else {
                            installSingleApk(
                                uri = uri,
                                displayName = displayName,
                                knownSizeBytes = snapshotState.selectedSizeBytes,
                                options = options,
                                currentGeneration = currentGeneration,
                            )
                        }
                    if (currentGeneration != generation) return@launch
                    when (result) {
                        is AdbOperationResult.Success -> {
                            state.update { snapshot ->
                                snapshot.copy(
                                    installEnabled = true,
                                    operationStatus =
                                        OperationStatus.Success(
                                            appString(R.string.common_apk_install_success)
                                        ),
                                )
                            }
                        }
                        is AdbOperationResult.Failure -> {
                            state.update { snapshot ->
                                snapshot.copy(
                                    installEnabled = true,
                                    operationStatus =
                                        OperationStatus.Failed(
                                            result.message,
                                            result.suggestion,
                                        ),
                                )
                            }
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    if (currentGeneration != generation) return@launch
                    state.update { snapshot ->
                        snapshot.copy(
                            installEnabled = true,
                            operationStatus =
                                OperationStatus.Failed(
                                    text = appString(R.string.install_read_failed),
                                    suggestion =
                                        error.message
                                            ?: appString(R.string.install_confirm_file_exists),
                                ),
                        )
                    }
                }
            }
    }

    private suspend fun installSingleApk(
        uri: Uri,
        displayName: String,
        knownSizeBytes: Long?,
        options: ApkInstallOptions,
        currentGeneration: Long,
    ): AdbOperationResult<Unit> {
        val totalBytes =
            knownSizeBytes?.takeIf { it > 0L }
                ?: withContext(Dispatchers.IO) { fileManager.querySize(uri) }

        val directStream =
            if (totalBytes != null && totalBytes > 0L) {
                withContext(Dispatchers.IO) { fileManager.openInputStream(uri) }
            } else {
                null
            }

        if (directStream != null && totalBytes != null) {
            if (currentGeneration == generation) {
                state.update { snapshot ->
                    snapshot.copy(
                        operationStatus =
                            OperationStatus.Running(
                                appString(R.string.common_transferring_arg, displayName)
                            )
                    )
                }
            }
            return directStream.source().use { source ->
                adbRepository.install(source, totalBytes, displayName, options) { transferred, total ->
                    if (currentGeneration == generation) {
                        updateTransferProgress(displayName, transferred, total)
                    }
                }
            }
        }

        // 若 ContentProvider 未提供精确长度，回退至临时缓存文件后再安装并在结束后清理
        val cachedFile = withContext(Dispatchers.IO) { fileManager.copyToCache(uri) }
        return try {
            if (currentGeneration == generation) {
                state.update { snapshot ->
                    snapshot.copy(
                        operationStatus =
                            OperationStatus.Running(
                                appString(R.string.common_transferring_arg, cachedFile.name)
                            )
                    )
                }
            }
            adbRepository.install(cachedFile, options) { transferred, total ->
                if (currentGeneration == generation) {
                    updateTransferProgress(cachedFile.name, transferred, total)
                }
            }
        } finally {
            operationCatching { cachedFile.parentFile?.deleteRecursively() }
        }
    }

    private suspend fun installBundle(
        uri: Uri,
        displayName: String,
        options: ApkInstallOptions,
        currentGeneration: Long,
    ): AdbOperationResult<Unit> {
        val apks = withContext(Dispatchers.IO) { fileManager.extractApksFromBundle(uri) }
        return try {
            if (currentGeneration == generation) {
                state.update { snapshot ->
                    snapshot.copy(
                        operationStatus =
                            OperationStatus.Running(
                                appString(R.string.install_installing_split_arg, displayName, apks.size)
                            )
                    )
                }
            }
            adbRepository.installMultiple(apks, displayName, options)
        } finally {
            operationCatching { apks.firstOrNull()?.parentFile?.deleteRecursively() }
        }
    }

    private fun updateTransferProgress(name: String, transferred: Long, total: Long) {
        state.update { snapshot ->
            snapshot.copy(
                operationStatus =
                    adbTransferRunning(
                        transferringLabel = appString(R.string.common_transferring_arg, name),
                        finishingLabel = appString(R.string.common_installing_arg, name),
                        transferred = transferred,
                        total = total,
                    )
            )
        }
    }
}

internal fun isApkFileName(name: String): Boolean =
    name.matches(Regex("(?i).*\\.apk(?:\\.[0-9]+)?"))

internal fun isBundleFileName(name: String): Boolean =
    name.matches(Regex("(?i).*\\.(?:apks|xapk)(?:\\.[0-9]+)?"))
