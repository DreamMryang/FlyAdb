package com.dreammryang.androidutils.flyadb.scrcpy

import android.content.Context
import android.view.KeyEvent
import android.view.Surface
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.KadbManager
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLogger
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticModule
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.MirrorQualityPreset
import com.dreammryang.androidutils.flyadb.core.model.operationCatching
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Scrcpy 投屏对外仓库门面。
 *
 * 通过互斥锁 [lifecycleMutex] 与单调递增的代数令牌 [generation] 管理投屏会话的启动、停止、
 * Surface 切换及控制指令转发，确保并发启停不会相互干扰，并统一记录诊断日志。
 *
 * @property context Android 应用上下文。
 * @property kadbManager ADB 连接管理器。
 */
class ScrcpyRepository(
    private val context: Context,
    private val kadbManager: KadbManager,
) {
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleMutex = Mutex()
    private val generation = AtomicLong()
    @Volatile private var session: ScrcpySession? = null

    /**
     * 异步请求停止当前正在运行的投屏会话。
     */
    fun requestStop() {
        val token = generation.incrementAndGet()
        cleanupScope.launch {
            lifecycleMutex.withLock {
                // 延迟执行的清理任务不能误杀后续新发起的投屏会话
                if (generation.get() == token) stopLocked()
            }
        }
    }

    /**
     * 启动一次新的投屏会话（若已有旧会话会先安全停止）。
     *
     * @param surface 视频渲染目标 Surface。
     * @param qualityPreset 画质预设。
     * @param onVideoSize 远端视频分辨率变更回调。
     * @param onStreamError 视频流致命错误回调。
     * @param onAudioError 音频流错误回调。
     * @return 启动结果，失败时包含本地化提示与诊断建议。
     */
    suspend fun start(
        surface: Surface,
        qualityPreset: MirrorQualityPreset = MirrorQualityPreset.Balanced,
        onVideoSize: (Int, Int) -> Unit,
        onStreamError: (Throwable) -> Unit = {},
        onAudioError: (Throwable) -> Unit = {},
    ): AdbOperationResult<Unit> =
        withContext(Dispatchers.IO) {
            val token = generation.incrementAndGet()
            lifecycleMutex.withLock {
                stopLocked()
                currentCoroutineContext().ensureActive()
                val options = qualityPreset.options
                val optionsText = options.diagnosticText()
                val audioEnabled = (kadbManager.currentDeviceSdkInt() ?: 0) >= MinAudioSdkInt
                val connections =
                    when (val acquired = kadbManager.mirrorClient()) {
                        is AdbOperationResult.Failure -> return@withContext acquired
                        is AdbOperationResult.Success -> acquired.data
                    }
                try {
                    operationCatching {
                        val created =
                            ScrcpySession.start(
                                context,
                                connections,
                                surface,
                                options,
                                audioEnabled,
                                onVideoSize,
                                onAudioError = { error ->
                                    DiagnosticLogger.record(
                                        module = DiagnosticModule.Mirror,
                                        operation = "音频流",
                                        target = kadbManager.currentEndpoint(),
                                        message = appString(R.string.scrcpy_audio_stream_error),
                                        suggestion = appString(R.string.scrcpy_start_failed_fallback_suggestion),
                                        cause = error,
                                    )
                                    onAudioError(error)
                                },
                                onError = { error, serverLog ->
                                    DiagnosticLogger.record(
                                        module = DiagnosticModule.Mirror,
                                        operation = "视频流",
                                        target = kadbManager.currentEndpoint(),
                                        message = appString(R.string.scrcpy_video_stream_error),
                                        suggestion =
                                            mirrorDiagnosticSuggestion(
                                                qualityPreset,
                                                optionsText,
                                                serverLog,
                                            ),
                                        cause = error,
                                    )
                                    requestStop()
                                    onStreamError(error)
                                },
                            )
                        session = created
                        currentCoroutineContext().ensureActive()
                        check(generation.get() == token) { "Mirror start cancelled" }
                        created.start()
                        AdbOperationResult.Success(Unit)
                    }
                        .getOrElse { error ->
                            stopLocked()
                            DiagnosticLogger.record(
                                module = DiagnosticModule.Mirror,
                                operation = "启动镜像",
                                target = kadbManager.currentEndpoint(),
                                message = appString(R.string.scrcpy_start_failed),
                                suggestion = mirrorDiagnosticSuggestion(qualityPreset, optionsText),
                                cause = error,
                            )
                            AdbOperationResult.Failure(
                                message = appString(R.string.scrcpy_start_failed),
                                suggestion =
                                    error.message
                                        ?: appString(
                                            R.string.scrcpy_start_failed_fallback_suggestion,
                                        ),
                                cause = error,
                            )
                        }
                } finally {
                    if (!currentCoroutineContext().isActive || generation.get() != token) {
                        withContext(NonCancellable) { stopLocked() }
                    }
                }
            }
        }

    /**
     * 转发触控事件快照到当前投屏会话。
     */
    fun sendTouch(event: MirrorTouchEvent) {
        runCatching {
            session?.controlClient?.sendTouch(event)
        }
            .onFailure { error ->
                recordControlFailure("发送触摸", appString(R.string.scrcpy_send_touch_failed), error)
            }
    }

    /**
     * 转发按键事件到当前投屏会话（返回键自动转换为唤醒或返回指令）。
     */
    fun sendKey(keyCode: Int) {
        runCatching {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                session?.controlClient?.sendBackOrScreenOn()
            } else {
                session?.controlClient?.sendKey(keyCode)
            }
        }
            .onFailure { error ->
                recordControlFailure("发送按键", appString(R.string.scrcpy_send_key_failed), error)
            }
    }

    /**
     * 通过剪贴板粘贴机制向远端设备发送文本。
     */
    fun sendText(text: String) {
        runCatching { session?.controlClient?.sendText(text) }
            .onFailure { error ->
                recordControlFailure("发送文本", appString(R.string.scrcpy_send_text_failed), error)
            }
    }

    /**
     * 更新当前会话的视频渲染 Surface。
     */
    fun setSurface(surface: Surface) {
        session?.setSurface(surface)
    }

    /**
     * 清除当前会话的视频渲染 Surface。
     */
    fun clearSurface() {
        session?.clearSurface()
    }

    /**
     * 判断当前是否存在活跃的投屏会话。
     */
    fun isRunning(): Boolean = session != null

    /**
     * 在已持有 [lifecycleMutex] 的前提下停止并清空当前会话。
     */
    private suspend fun stopLocked() {
        val current = session
        session = null
        current?.stop()
    }

    /**
     * 记录控制通道指令发送失败的诊断日志。
     */
    private fun recordControlFailure(operation: String, message: String, error: Throwable) {
        DiagnosticLogger.record(
            module = DiagnosticModule.Mirror,
            operation = operation,
            message = message,
            suggestion = appString(R.string.scrcpy_control_disconnected_suggestion),
            cause = error,
        )
    }

    /**
     * 构造包含画质预设、编码参数及服务端日志片段的诊断建议文本。
     */
    private fun mirrorDiagnosticSuggestion(
        qualityPreset: MirrorQualityPreset,
        optionsText: String,
        serverLog: String = "",
    ): String {
        val base =
            appString(
                R.string.scrcpy_mirror_diagnostic_template,
                appString(qualityPreset.labelRes),
                optionsText,
            )
        return if (serverLog.isBlank()) {
            base
        } else {
            appString(
                R.string.scrcpy_mirror_diagnostic_with_log,
                base,
                serverLog.take(ServerLogDiagnosticMaxChars),
            )
        }
    }

    private companion object {
        const val ServerLogDiagnosticMaxChars = 300
        const val MinAudioSdkInt = 30
    }
}
