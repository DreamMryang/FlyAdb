package com.dreammryang.androidutils.flyadb.ui.screenshot

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 远程截图页面 UI 状态快照。
 */
data class ScreenshotUiState(
    val latestFileName: String? = null,
    val latestLocalPath: String? = null,
    val saveEnabled: Boolean = false,
    val operationStatus: OperationStatus = OperationStatus.Idle,
)

/**
 * 远程截图页面 ViewModel，管理远端设备截图捕获、临时缓存清理及 SAF 另存为导出。
 */
class ScreenshotViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(ScreenshotUiState())

    /** 截图页面 UI 状态流。 */
    val uiState: StateFlow<ScreenshotUiState> = state.asStateFlow()

    private var latestFile: File? = null

    /**
     * 触发远端设备截图并拉取到本地应用缓存目录进行预览。
     */
    fun capture(context: Context) {
        val fileName = "screenshot-${System.currentTimeMillis()}.png"
        val localFile = File(context.cacheDir, "screenshots/$fileName")
        state.update {
            it.copy(
                saveEnabled = false,
                operationStatus = OperationStatus.Running(appString(R.string.screenshot_capturing)),
            )
        }

        viewModelScope.launch {
            when (val result = adbRepository.captureScreenshot(localFile)) {
                is AdbOperationResult.Success -> {
                    latestFile?.takeIf { it.absolutePath != result.data.absolutePath }?.delete()
                    latestFile = result.data
                    state.update {
                        it.copy(
                            latestFileName = result.data.name,
                            latestLocalPath = result.data.absolutePath,
                            saveEnabled = true,
                            operationStatus = OperationStatus.Success(appString(R.string.screenshot_captured_choose_location)),
                        )
                    }
                }
                is AdbOperationResult.Failure -> {
                    state.update {
                        it.copy(
                            saveEnabled = false,
                            operationStatus = OperationStatus.Failed(result.message, result.suggestion),
                        )
                    }
                }
            }
        }
    }

    /**
     * 将当前预览的截图文件另存为到用户通过 SAF 选择的 [uri]。
     */
    fun saveToUri(context: Context, uri: Uri?) {
        val file = latestFile
        if (file == null || uri == null) {
            state.update {
                it.copy(
                    operationStatus =
                        OperationStatus.Failed(
                            appString(R.string.screenshot_cannot_save),
                            appString(R.string.screenshot_finish_capture_hint),
                        ),
                )
            }
            return
        }

        state.update { it.copy(operationStatus = OperationStatus.Running(appString(R.string.screenshot_saving))) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    CoreServices.localFileManager.copyToUri(file, uri)
                }
            }.fold(
                onSuccess = {
                    state.update { it.copy(operationStatus = OperationStatus.Success(appString(R.string.screenshot_saved))) }
                },
                onFailure = { error ->
                    state.update {
                        it.copy(
                            operationStatus =
                                OperationStatus.Failed(
                                    text = appString(R.string.screenshot_save_failed),
                                    suggestion = error.message ?: appString(R.string.screenshot_confirm_writable),
                                ),
                        )
                    }
                },
            )
        }
    }

    /** 清除当前截图预览并删除临时缓存文件。 */
    fun clearPreview() {
        latestFile?.delete()
        latestFile = null
        state.value = ScreenshotUiState()
    }

    /** 页面销毁时清理临时截图缓存文件。 */
    override fun onCleared() {
        latestFile?.delete()
        latestFile = null
        super.onCleared()
    }
}
