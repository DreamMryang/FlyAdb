package com.dreammryang.androidutils.flyadb.ui.download

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.adbTransferRunning
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLogger
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticModule
import com.dreammryang.androidutils.flyadb.core.download.DownloadResult
import com.dreammryang.androidutils.flyadb.core.download.DownloadState
import com.dreammryang.androidutils.flyadb.core.download.DownloadTask
import com.dreammryang.androidutils.flyadb.core.download.NetworkDownloadManager
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import com.dreammryang.androidutils.flyadb.core.validation.DevicePathValidator
import com.dreammryang.androidutils.flyadb.core.validation.DownloadInputValidator
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 在线下载任务后续操作模式（下载并安装 APK / 下载并推送至远端路径）。 */
enum class OnlineDownloadMode(@param:StringRes val labelRes: Int) {
    InstallApk(R.string.download_mode_install_apk),
    PushFile(R.string.download_mode_push_file),
}

/** 在线下载页面 UI 状态快照。 */
data class OnlineDownloadUiState(
    val mode: OnlineDownloadMode = OnlineDownloadMode.InstallApk,
    val url: String = "",
    val targetPath: String = "/sdcard/Download/",
    val urlError: String? = null,
    val targetPathError: String? = null,
    val actionEnabled: Boolean = false,
    val task: DownloadTask? = null,
    val operationStatus: OperationStatus = OperationStatus.Idle,
)

/**
 * 在线下载与推送/安装页面 ViewModel。
 */
class OnlineDownloadViewModel(
    private val downloadManager: NetworkDownloadManager = CoreServices.downloadManager,
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(OnlineDownloadUiState())
    val uiState: StateFlow<OnlineDownloadUiState> = state.asStateFlow()

    private var downloadJob: Job? = null
    @Volatile private var generation = 0L

    /** 切换下载完成后的处理模式（安装 APK 或推送到远端目录）。 */
    fun onModeChanged(mode: OnlineDownloadMode) {
        updateForm(mode = mode, url = state.value.url, targetPath = state.value.targetPath)
    }

    /** 更新下载链接输入框。 */
    fun onUrlChanged(value: String) {
        updateForm(mode = state.value.mode, url = value.trim(), targetPath = state.value.targetPath)
    }

    /** 更新推送模式下的远端目标路径。 */
    fun onTargetPathChanged(value: String) {
        updateForm(mode = state.value.mode, url = state.value.url, targetPath = value.trim())
    }

    /** 启动下载并根据所选模式自动安装或推送到远端设备。 */
    fun onStartClick() {
        if (downloadJob?.isActive == true) return
        val taskId = ++generation
        val current = state.value
        val validation = validate(current.mode, current.url, current.targetPath)
        if (!validation.valid) {
            state.value =
                current.copy(
                    urlError = validation.urlError,
                    targetPathError = validation.targetPathError,
                    actionEnabled = false,
                    operationStatus =
                        OperationStatus.Failed(
                            appString(R.string.download_cannot_start),
                            appString(R.string.download_check_url_path),
                        ),
                )
            return
        }

        downloadJob?.cancel()
        state.value =
            current.copy(
                actionEnabled = false,
                operationStatus = OperationStatus.Running(appString(R.string.download_preparing)),
                task =
                    DownloadTask(
                        fileName = appString(R.string.download_waiting_filename),
                        targetPath = current.targetPath,
                        progress = 0f,
                        state = DownloadState.Waiting,
                    ),
            )

        downloadJob = viewModelScope.launch {
            val result =
                downloadManager.download(current.url) { task ->
                    if (generation != taskId) return@download
                    state.update { snapshot ->
                        snapshot.copy(
                            task = task.copy(targetPath = current.targetPath),
                            operationStatus = OperationStatus.Running(task.message),
                        )
                    }
                }

            when (result) {
                is DownloadResult.Success -> handleDownloadedFile(current, result)
                is DownloadResult.Failure -> {
                    DiagnosticLogger.record(
                        module = DiagnosticModule.Download,
                        operation = appString(R.string.download_op_download),
                        target = current.url,
                        message = result.message,
                        suggestion = result.suggestion,
                        cause = result.cause,
                    )
                    state.update { snapshot ->
                        snapshot.copy(
                            actionEnabled = true,
                            operationStatus =
                                OperationStatus.Failed(result.message, result.suggestion),
                            task =
                                snapshot.task?.copy(
                                    state = DownloadState.Failed,
                                    message = result.message,
                                ),
                        )
                    }
                }
                DownloadResult.Canceled -> {
                    state.update { snapshot ->
                        snapshot.copy(
                            actionEnabled = true,
                            operationStatus =
                                OperationStatus.Failed(
                                    appString(R.string.download_canceled),
                                    appString(R.string.download_canceled_hint),
                                ),
                            task =
                                snapshot.task?.copy(
                                    state = DownloadState.Canceled,
                                    message = appString(R.string.download_canceled),
                                ),
                        )
                    }
                }
            }
        }
    }

    /** 取消当前正在进行的下载任务。 */
    fun onCancelClick() {
        if (downloadJob?.isActive != true) return
        generation++
        downloadManager.cancelCurrentDownload()
        downloadJob?.cancel()
        state.update { snapshot ->
            snapshot.copy(
                actionEnabled = true,
                operationStatus =
                    OperationStatus.Failed(
                        appString(R.string.download_canceled),
                        appString(R.string.download_canceled_hint),
                    ),
                task =
                    snapshot.task?.copy(
                        state = DownloadState.Canceled,
                        message = appString(R.string.download_canceled),
                    ),
            )
        }
    }

    private suspend fun handleDownloadedFile(
        form: OnlineDownloadUiState,
        result: DownloadResult.Success,
    ) {
        val file = File(result.localPath)
        try {
            when (form.mode) {
                OnlineDownloadMode.InstallApk -> {
                    state.update { snapshot ->
                        snapshot.copy(
                            task =
                                snapshot.task?.copy(
                                    fileName = result.fileName,
                                    state = DownloadState.Installing,
                                    progress = 1f,
                                    message = appString(R.string.download_complete_installing_apk),
                                ),
                            operationStatus =
                                OperationStatus.Running(
                                    appString(R.string.download_complete_installing_apk)
                                ),
                        )
                    }
                    when (
                        val installResult =
                            adbRepository.install(file) { transferred, total ->
                                val status =
                                    adbTransferRunning(
                                        transferringLabel =
                                            appString(R.string.common_transferring_arg, "APK"),
                                        finishingLabel =
                                            appString(R.string.common_installing_arg, "APK"),
                                        transferred = transferred,
                                        total = total,
                                    )
                                state.update { snapshot ->
                                    snapshot.copy(
                                        task =
                                            snapshot.task?.copy(
                                                state = DownloadState.Installing,
                                                progress = status.progress ?: 1f,
                                                message = status.text,
                                            ),
                                        operationStatus = status,
                                    )
                                }
                            }
                    ) {
                        is AdbOperationResult.Success -> {
                            state.update { snapshot ->
                                snapshot.copy(
                                    actionEnabled = true,
                                    task =
                                        snapshot.task?.copy(
                                            state = DownloadState.Success,
                                            message =
                                                appString(R.string.common_apk_install_success),
                                        ),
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
                                    actionEnabled = true,
                                    task =
                                        snapshot.task?.copy(
                                            state = DownloadState.Failed,
                                            message = installResult.message,
                                        ),
                                    operationStatus =
                                        OperationStatus.Failed(
                                            installResult.message,
                                            installResult.suggestion,
                                        ),
                                )
                            }
                        }
                    }
                }
                OnlineDownloadMode.PushFile -> {
                    val remotePath = form.targetPath.trimEnd('/') + "/" + result.fileName
                    state.update { snapshot ->
                        snapshot.copy(
                            task =
                                snapshot.task?.copy(
                                    fileName = result.fileName,
                                    targetPath = remotePath,
                                    state = DownloadState.Pushing,
                                    progress = 1f,
                                    message = appString(R.string.download_complete_pushing),
                                ),
                            operationStatus =
                                OperationStatus.Running(
                                    appString(R.string.download_complete_pushing)
                                ),
                        )
                    }
                    when (
                        val pushResult =
                            adbRepository.push(file, remotePath) { transferred, total ->
                                val status =
                                    adbTransferRunning(
                                        transferringLabel =
                                            appString(R.string.download_pushing_file),
                                        finishingLabel =
                                            appString(R.string.download_finishing_push),
                                        transferred = transferred,
                                        total = total,
                                    )
                                state.update { snapshot ->
                                    snapshot.copy(
                                        task =
                                            snapshot.task?.copy(
                                                state = DownloadState.Pushing,
                                                progress = status.progress ?: 1f,
                                                message = status.text,
                                            ),
                                        operationStatus = status,
                                    )
                                }
                            }
                    ) {
                        is AdbOperationResult.Success -> {
                            state.update { snapshot ->
                                snapshot.copy(
                                    actionEnabled = true,
                                    task =
                                        snapshot.task?.copy(
                                            state = DownloadState.Success,
                                            message = appString(R.string.download_push_complete),
                                        ),
                                    operationStatus =
                                        OperationStatus.Success(
                                            appString(R.string.download_pushed_to, remotePath)
                                        ),
                                )
                            }
                        }
                        is AdbOperationResult.Failure -> {
                            state.update { snapshot ->
                                snapshot.copy(
                                    actionEnabled = true,
                                    task =
                                        snapshot.task?.copy(
                                            state = DownloadState.Failed,
                                            message = pushResult.message,
                                        ),
                                    operationStatus =
                                        OperationStatus.Failed(
                                            pushResult.message,
                                            pushResult.suggestion,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            file.delete()
        }
    }

    private fun updateForm(mode: OnlineDownloadMode, url: String, targetPath: String) {
        if (downloadJob?.isActive == true) return
        val validation = validate(mode, url, targetPath)
        state.update { snapshot ->
            snapshot.copy(
                mode = mode,
                url = url,
                targetPath = targetPath,
                urlError = validation.urlError,
                targetPathError = validation.targetPathError,
                actionEnabled = validation.valid,
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    private fun validate(
        mode: OnlineDownloadMode,
        url: String,
        targetPath: String,
    ): DownloadValidation {
        val urlError =
            DownloadInputValidator.urlError(
                    value = url,
                    requireApk = mode == OnlineDownloadMode.InstallApk,
                )
                ?.let(::appString)

        val targetPathError =
            when {
                mode == OnlineDownloadMode.InstallApk -> null
                else ->
                    DevicePathValidator.pathError(
                            targetPath,
                            labelRes = R.string.download_target_path_label,
                        )
                        ?.resolve(CoreServices.context)
            }

        return DownloadValidation(
            urlError = urlError,
            targetPathError = targetPathError,
            valid =
                url.isNotBlank() &&
                    urlError == null &&
                    (mode == OnlineDownloadMode.InstallApk ||
                        (targetPath.isNotBlank() && targetPathError == null)),
        )
    }
}

private data class DownloadValidation(
    val urlError: String?,
    val targetPathError: String?,
    val valid: Boolean,
)
