package com.dreammryang.androidutils.flyadb.ui.logs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLogger
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticModule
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
 * 远端系统日志（logcat）查看器 UI 状态快照。
 */
data class SystemLogUiState(
    val lineLimit: Int = 300,
    val query: String = "",
    val level: String = LogLevelAll,
    val logs: List<String> = emptyList(),
    val loading: Boolean = false,
    val status: OperationStatus = OperationStatus.Idle,
) {
    /** 按日志级别与关键词过滤后的日志行列表。 */
    val filteredLogs: List<String>
        get() {
            val keyword = query.trim()
            return logs.filter { line ->
                val levelMatched =
                    level == LogLevelAll ||
                        line.contains(" $level ") ||
                        line.contains("/$level")
                val queryMatched = keyword.isBlank() || line.contains(keyword, ignoreCase = true)
                levelMatched && queryMatched
            }
        }
}

/** 日志全部级别筛选标识（界面层通过 [R.string.logs_level_all] 本地化）。 */
const val LogLevelAll = "ALL"

/** 支持的拉取日志行数选项。 */
val LogLineLimits = listOf(100, 300, 1000)

/** 支持的日志级别过滤选项。 */
val LogLevels = listOf(LogLevelAll, "E", "W", "I")

/**
 * 远端系统日志查看器 ViewModel，负责拉取 `logcat` 日志、级别与关键字过滤。
 */
class SystemLogViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
) : ViewModel() {
    private val state = MutableStateFlow(SystemLogUiState())

    /** 系统日志页面 UI 状态流。 */
    val uiState: StateFlow<SystemLogUiState> = state.asStateFlow()

    /** 更新搜索关键词。 */
    fun onQueryChanged(value: String) {
        state.update { it.copy(query = value) }
    }

    /** 切换日志级别筛选。 */
    fun onLevelSelected(level: String) {
        state.update { it.copy(level = level) }
    }

    /** 切换拉取的最大日志行数上限。 */
    fun onLineLimitSelected(limit: Int) {
        state.update { it.copy(lineLimit = limit.coerceIn(MinLines, MaxLines)) }
    }

    /** 清空当前已加载的日志显示。 */
    fun clearLogs() {
        state.update {
            it.copy(
                logs = emptyList(),
                loading = false,
                status = OperationStatus.Idle,
            )
        }
    }

    /**
     * 通过 `logcat -d -t` 从远端设备拉取最近指定行数的系统日志。
     */
    fun loadLogs() {
        if (state.value.loading) return

        val limit = state.value.lineLimit.coerceIn(MinLines, MaxLines)

        state.update {
            it.copy(
                loading = true,
                status = OperationStatus.Running(appString(R.string.logs_reading_recent, limit)),
            )
        }

        viewModelScope.launch {
            val result = adbRepository.runShell("logcat -d -t $limit")
            state.update { snapshot ->
                when (result) {
                    is AdbOperationResult.Success -> {
                        if (result.data.exitCode == 0) {
                            val lines =
                                result.data.output
                                    .lineSequence()
                                    .map { it.trimEnd() }
                                    .filter { it.isNotBlank() }
                                    .toList()
                                    .takeLast(MaxLines)

                            snapshot.copy(
                                logs = lines,
                                loading = false,
                                status = OperationStatus.Success(appString(R.string.logs_read_success, lines.size)),
                            )
                        } else {
                            DiagnosticLogger.record(
                                module = DiagnosticModule.Logs,
                                operation = "读取系统日志",
                                message = "读取系统日志失败",
                                suggestion =
                                    result.data.errorOutput.ifBlank {
                                        appString(R.string.logs_confirm_logcat_allowed)
                                    },
                            )
                            snapshot.copy(
                                loading = false,
                                status =
                                    OperationStatus.Failed(
                                        text = appString(R.string.logs_read_failed),
                                        suggestion =
                                            result.data.errorOutput.ifBlank {
                                                appString(R.string.logs_confirm_logcat_allowed)
                                            },
                                    ),
                            )
                        }
                    }
                    is AdbOperationResult.Failure -> {
                        snapshot.copy(
                            loading = false,
                            status =
                                OperationStatus.Failed(
                                    text = result.message,
                                    suggestion = result.suggestion,
                                ),
                        )
                    }
                }
            }
        }
    }

    private companion object {
        const val MinLines = 100
        const val MaxLines = 1000
    }
}
