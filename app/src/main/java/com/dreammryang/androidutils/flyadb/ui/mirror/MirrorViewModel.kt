package com.dreammryang.androidutils.flyadb.ui.mirror

import android.view.MotionEvent
import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.data.AppSettingsStore
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.scrcpy.MirrorTouchEvent
import com.dreammryang.androidutils.flyadb.scrcpy.ScrcpyRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 实时投屏页面 UI 状态快照。
 */
data class MirrorUiState(
    val status: OperationStatus = OperationStatus.Idle,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioError: String? = null,
)

/**
 * Scrcpy 实时投屏页面 ViewModel。
 *
 * 管理渲染 Surface 生命周期、投屏启动与停止，并通过独立串行队列合并高频 `ACTION_MOVE` 触控事件。
 */
class MirrorViewModel(
    private val repository: ScrcpyRepository = sharedRepository,
    private val settingsStore: AppSettingsStore = CoreServices.settingsStore,
) : ViewModel() {
    companion object {
        private val sharedRepository: ScrcpyRepository by lazy {
            ScrcpyRepository(CoreServices.context, CoreServices.kadbManager)
        }
    }

    private val state = MutableStateFlow(MirrorUiState())

    /** 投屏页面 UI 状态流。 */
    val uiState: StateFlow<MirrorUiState> = state.asStateFlow()

    /** 控制指令串行发送作用域；与会话停止解耦，避免 `onCleared` 取消正在释放的底层会话。 */
    private val controlScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val controlCommands = Channel<ControlCommand>(Channel.UNLIMITED)
    private val controlLock = Any()
    private var pendingMoves: ControlCommand.Moves? = null
    @Volatile private var started = false
    private var startJob: Job? = null
    private var latestSurface: Surface? = null

    init {
        controlScope.launch { processControlCommands() }
    }

    /**
     * 渲染视图创建或重建回调：若会话已在运行则热切换 Surface，否则启动新投屏会话。
     */
    fun onSurfaceCreated(surface: Surface) {
        latestSurface = surface
        if (repository.isRunning()) {
            repository.setSurface(surface)
            return
        }
        if (started) return
        start(surface)
    }

    /**
     * 渲染视图销毁回调：通知解码器暂停向旧 Surface 输出帧。
     */
    fun onSurfaceDestroyed() {
        latestSurface = null
        repository.clearSurface()
    }

    private fun start(surface: Surface) {
        if (started) return
        started = true
        state.update { snapshot ->
            snapshot.copy(status = OperationStatus.Running(appString(R.string.mirror_starting)))
        }
        startJob =
            viewModelScope.launch {
                val qualityPreset = settingsStore.settings.first().mirrorQualityPreset
                if (!started) return@launch
                val launchSurface = latestSurface?.takeIf { it.isValid } ?: surface
                if (!launchSurface.isValid) {
                    started = false
                    state.update { snapshot ->
                        snapshot.copy(
                            status =
                                OperationStatus.Failed(
                                    appString(R.string.scrcpy_start_failed),
                                    appString(R.string.mirror_invalid_surface),
                                ),
                        )
                    }
                    return@launch
                }
                when (
                    val result =
                        repository.start(
                            surface = launchSurface,
                            qualityPreset = qualityPreset,
                            onVideoSize = { width, height ->
                                state.update { snapshot ->
                                    snapshot.copy(videoWidth = width, videoHeight = height)
                                }
                            },
                            onStreamError = { error ->
                                started = false
                                state.update { snapshot ->
                                    snapshot.copy(
                                        status =
                                            OperationStatus.Failed(
                                                text = appString(R.string.mirror_disconnected),
                                                suggestion =
                                                    error.message
                                                        ?: appString(R.string.mirror_reenter_hint),
                                            ),
                                    )
                                }
                            },
                            onAudioError = {
                                state.update { it.copy(audioError = appString(R.string.scrcpy_audio_stream_error)) }
                            },
                        )
                ) {
                    is AdbOperationResult.Success -> {
                        latestSurface?.takeIf { it.isValid }?.let { repository.setSurface(it) }
                        state.update { snapshot ->
                            snapshot.copy(
                                status = OperationStatus.Success(appString(R.string.mirror_active)),
                            )
                        }
                    }
                    is AdbOperationResult.Failure -> {
                        started = false
                        state.update { snapshot ->
                            snapshot.copy(
                                status = OperationStatus.Failed(result.message, result.suggestion),
                            )
                        }
                    }
                }
            }
    }

    /**
     * 采集并入队多指触控事件快照。
     */
    fun sendTouch(event: MotionEvent, width: Int, height: Int) {
        if (
            event.actionMasked == MotionEvent.ACTION_MOVE ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            for (index in 0 until event.pointerCount) {
                MirrorTouchEvent.from(event, width, height, index)?.let { enqueueTouch(it) }
            }
        } else {
            val touch = MirrorTouchEvent.from(event, width, height) ?: return
            enqueueTouch(touch)
        }
    }

    /** 发送悬浮控制栏按键事件。 */
    fun sendKey(keyCode: Int) {
        enqueue(ControlCommand.Key(keyCode))
    }

    /** 向远端设备粘贴发送文本内容。 */
    fun sendText(text: String) {
        if (text.isEmpty()) return
        enqueue(ControlCommand.Text(text))
    }

    /** 主动停止投屏会话并重置界面状态。 */
    fun stop() {
        startJob?.cancel()
        started = false
        latestSurface = null
        state.value = MirrorUiState()
        repository.requestStop()
    }

    /** ViewModel 销毁时关闭控制队列并请求停止投屏会话。 */
    override fun onCleared() {
        startJob?.cancel()
        started = false
        latestSurface = null
        controlCommands.close()
        controlScope.cancel()
        repository.requestStop()
        super.onCleared()
    }

    private suspend fun processControlCommands() {
        for (command in controlCommands) {
            dispatchControl(command)
        }
    }

    private fun enqueueTouch(touch: MirrorTouchEvent) =
        synchronized(controlLock) {
            if (touch.isMove) {
                val batch =
                    pendingMoves
                        ?: ControlCommand.Moves(linkedMapOf()).also {
                            pendingMoves = it
                            controlCommands.trySend(it)
                        }
                batch.events[touch.pointerId] = touch
            } else {
                pendingMoves = null
                controlCommands.trySend(ControlCommand.Touch(touch))
            }
        }

    private fun enqueue(command: ControlCommand) =
        synchronized(controlLock) {
            pendingMoves = null
            controlCommands.trySend(command)
        }

    private fun dispatchControl(command: ControlCommand) {
        when (command) {
            is ControlCommand.Moves -> {
                val events =
                    synchronized(controlLock) {
                        if (pendingMoves === command) pendingMoves = null
                        command.events.values.toList()
                    }
                events.forEach(repository::sendTouch)
            }
            is ControlCommand.Touch -> repository.sendTouch(command.event)
            is ControlCommand.Key -> repository.sendKey(command.keyCode)
            is ControlCommand.Text -> repository.sendText(command.text)
        }
    }

    private sealed interface ControlCommand {
        data class Moves(val events: MutableMap<Int, MirrorTouchEvent>) : ControlCommand
        data class Touch(val event: MirrorTouchEvent) : ControlCommand
        data class Key(val keyCode: Int) : ControlCommand
        data class Text(val text: String) : ControlCommand
    }
}
