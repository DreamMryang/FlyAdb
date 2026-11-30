package com.dreammryang.androidutils.flyadb.ui.remote

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.AppText
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 遥控器页面 UI 状态快照。
 */
data class RemoteControlUiState(
    val status: OperationStatus = OperationStatus.Idle,
)

/**
 * 遥控器支持的远程按键及对应 Android `input keyevent` 键码枚举。
 */
enum class RemoteKey(@param:StringRes val labelRes: Int, val keyCode: String) {
    Power(R.string.remote_key_power, "KEYCODE_POWER"),
    Wakeup(R.string.remote_key_wakeup, "KEYCODE_WAKEUP"),
    Sleep(R.string.remote_key_sleep, "KEYCODE_SLEEP"),
    Home(R.string.remote_key_home, "KEYCODE_HOME"),
    Back(R.string.remote_key_back, "KEYCODE_BACK"),
    Menu(R.string.remote_key_menu, "KEYCODE_MENU"),
    Up(R.string.remote_key_up, "KEYCODE_DPAD_UP"),
    Down(R.string.remote_key_down, "KEYCODE_DPAD_DOWN"),
    Left(R.string.remote_key_left, "KEYCODE_DPAD_LEFT"),
    Right(R.string.remote_key_right, "KEYCODE_DPAD_RIGHT"),
    Center(R.string.remote_key_center, "KEYCODE_DPAD_CENTER"),
    VolumeUp(R.string.remote_key_volume_up, "KEYCODE_VOLUME_UP"),
    VolumeDown(R.string.remote_key_volume_down, "KEYCODE_VOLUME_DOWN"),
    Mute(R.string.remote_key_mute, "KEYCODE_VOLUME_MUTE"),
    PlayPause(R.string.remote_key_play_pause, "KEYCODE_MEDIA_PLAY_PAUSE"),
    Previous(R.string.remote_key_previous, "KEYCODE_MEDIA_PREVIOUS"),
    Next(R.string.remote_key_next, "KEYCODE_MEDIA_NEXT"),
}

/**
 * 遥控器页面 ViewModel，负责通过 ADB Shell 向远端设备注入按键事件。
 */
class RemoteControlViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(RemoteControlUiState())

    /** 遥控器页面 UI 状态流。 */
    val uiState: StateFlow<RemoteControlUiState> = state.asStateFlow()

    /**
     * 发送指定远程按键事件到远端设备。
     *
     * @param key 要注入的遥控按键枚举。
     */
    fun sendKey(key: RemoteKey) {
        val label = appString(key.labelRes)
        state.update { it.copy(status = OperationStatus.Running(appString(R.string.remote_sending, label))) }
        viewModelScope.launch {
            when (val result = adbRepository.runShell("input keyevent ${key.keyCode}")) {
                is AdbOperationResult.Success -> {
                    state.update { snapshot ->
                        if (result.data.exitCode == 0) {
                            snapshot.copy(status = OperationStatus.Success(appString(R.string.remote_sent, label)))
                        } else {
                            snapshot.copy(
                                status =
                                    OperationStatus.Failed(
                                        text = appString(R.string.remote_send_failed),
                                        suggestion =
                                            result.data.errorOutput
                                                .toRemoteInputSuggestion()
                                                .resolve(CoreServices.context),
                                    ),
                            )
                        }
                    }
                }
                is AdbOperationResult.Failure -> {
                    state.update { it.copy(status = OperationStatus.Failed(result.message, result.suggestion)) }
                }
            }
        }
    }
}

/**
 * 将按键注入命令的错误输出解析为更友好的排查建议（如识别 MIUI 等系统的安全权限限制）。
 */
internal fun String.toRemoteInputSuggestion(): AppText {
    return when {
        contains("INJECT_EVENTS", ignoreCase = true) ||
            contains("Injecting input events", ignoreCase = true) ->
            AppText.Res(R.string.remote_key_control_blocked)
        else -> {
            val firstLine = lineSequence().firstOrNull { it.isNotBlank() }
            if (firstLine != null) {
                AppText.Plain(firstLine)
            } else {
                AppText.Res(R.string.remote_confirm_connected)
            }
        }
    }
}
