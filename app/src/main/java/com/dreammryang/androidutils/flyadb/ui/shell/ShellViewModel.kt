package com.dreammryang.androidutils.flyadb.ui.shell

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.data.ShellBookmark
import com.dreammryang.androidutils.flyadb.core.data.ShellCommandStore
import com.dreammryang.androidutils.flyadb.core.data.reorderBookmarkList
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.AdbOperationResult
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.FastbootDeviceSummary
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.repository.AdbRepository
import com.dreammryang.androidutils.flyadb.core.validation.CommandInputParser
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 终端单条命令执行会话记录。
 */
data class ShellSessionEntry(
    val id: Long,
    val command: String,
    val output: String = "",
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val running: Boolean = false,
    val failed: Boolean = false,
)

/**
 * ADB Shell / Fastboot 交互终端 UI 状态快照。
 */
data class ShellUiState(
    val command: String = "",
    val output: String = "",
    val entries: List<ShellSessionEntry> = emptyList(),
    val history: List<String> = emptyList(),
    val bookmarks: List<ShellBookmark> = emptyList(),
    val operationStatus: OperationStatus = OperationStatus.Idle,
    val executeEnabled: Boolean = false,
    val fastboot: Boolean = false,
    val connected: Boolean = false,
    val summary: FastbootDeviceSummary? = null,
    val summaryLoading: Boolean = false,
    val summaryError: String? = null,
)

/**
 * 双模式交互终端 ViewModel（支持 ADB Shell 与 USB Fastboot 命令解析、历史记录、书签与会话输出管理）。
 */
class ShellViewModel(
    private val adbRepository: AdbRepository = CoreServices.adbRepository,
    private val commandStore: ShellCommandStore = CoreServices.shellCommandStore,
) : ViewModel() {
    private val entryIds = AtomicLong(1L)
    private var allBookmarks: List<ShellBookmark> = emptyList()
    private var adbHistoryCache: List<String> = emptyList()
    private var fastbootHistoryCache: List<String> = emptyList()

    private val state = MutableStateFlow(
        ShellUiState(
            fastboot = adbRepository.sessionKind() == AdbSessionKind.UsbFastboot,
            connected = adbRepository.sessionKind() != AdbSessionKind.None,
        ),
    )
    val uiState: StateFlow<ShellUiState> = state.asStateFlow()
    private var deviceId: String? = null

    init {
        viewModelScope.launch {
            combine(
                commandStore.bookmarks,
                commandStore.adbHistory,
                commandStore.fastbootHistory,
            ) { bookmarks, adbHist, fbHist ->
                Triple(bookmarks, adbHist, fbHist)
            }.collect { (bookmarks, adbHist, fbHist) ->
                allBookmarks = bookmarks
                adbHistoryCache = adbHist
                fastbootHistoryCache = fbHist
                syncModeCollections()
            }
        }

        viewModelScope.launch {
            var previousId: String? = null
            adbRepository.recentDevices.collect { devices ->
                val kind = adbRepository.sessionKind()
                val connectedId = devices.firstOrNull { it.connectionState == ConnectionState.Connected }?.id
                deviceId = connectedId
                state.update { snapshot ->
                    val nextFastboot = if (kind == AdbSessionKind.None) snapshot.fastboot else kind == AdbSessionKind.UsbFastboot
                    snapshot.copy(
                        fastboot = nextFastboot,
                        connected = kind != AdbSessionKind.None,
                        bookmarks = allBookmarks.filter { it.fastboot == nextFastboot },
                        history = if (nextFastboot) fastbootHistoryCache else adbHistoryCache,
                        executeEnabled = snapshot.command.isNotBlank() &&
                            kind != AdbSessionKind.None &&
                            snapshot.operationStatus !is OperationStatus.Running,
                        summary = if (connectedId != previousId) null else snapshot.summary,
                    )
                }
                if (kind == AdbSessionKind.UsbFastboot && connectedId != previousId) {
                    refreshSummary()
                }
                previousId = connectedId
            }
        }
    }

    private fun syncModeCollections() {
        state.update { snapshot ->
            snapshot.copy(
                bookmarks = allBookmarks.filter { it.fastboot == snapshot.fastboot },
                history = if (snapshot.fastboot) fastbootHistoryCache else adbHistoryCache,
            )
        }
    }

    /** 刷新 Fastboot 设备变量摘要（仅在 Fastboot 模式且空闲时生效）。 */
    fun refreshSummary() {
        if (!state.value.fastboot ||
            !state.value.connected ||
            state.value.summaryLoading ||
            state.value.operationStatus is OperationStatus.Running
        ) {
            return
        }
        state.update { it.copy(summaryLoading = true, summaryError = null) }
        val requestedId = deviceId
        viewModelScope.launch {
            try {
                val result = adbRepository.fastbootSummary()
                if (deviceId != requestedId) return@launch
                when (result) {
                    is AdbOperationResult.Success -> state.update { it.copy(summary = result.data) }
                    is AdbOperationResult.Failure -> state.update {
                        it.copy(summaryError = "${result.message}：${result.suggestion}")
                    }
                }
            } finally {
                state.update { it.copy(summaryLoading = false) }
                if (deviceId != requestedId && state.value.connected) refreshSummary()
            }
        }
    }

    /** 填充并立即执行一条快捷命令（若当前忙碌则仅回填）。 */
    fun onQuickCommand(command: String) {
        if (!state.value.connected ||
            state.value.summaryLoading ||
            state.value.operationStatus is OperationStatus.Running
        ) {
            onCommandChanged(command)
            return
        }
        onCommandChanged(command)
        onExecuteClick()
    }

    /** 更新当前命令行输入内容。 */
    fun onCommandChanged(value: String) {
        if (state.value.operationStatus is OperationStatus.Running) return
        state.update {
            it.copy(
                command = value,
                executeEnabled = value.isNotBlank() && it.connected,
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    /** 点击历史命令将其回填到输入框。 */
    fun onHistoryCommandClick(command: String) {
        onCommandChanged(command)
    }

    /** 删除单条历史命令。 */
    fun removeHistoryItem(command: String) {
        val fastboot = state.value.fastboot
        viewModelScope.launch {
            commandStore.removeHistory(command, fastboot)
        }
    }

    /** 清空当前模式的全部历史命令。 */
    fun clearHistory() {
        val fastboot = state.value.fastboot
        viewModelScope.launch {
            commandStore.clearHistory(fastboot)
        }
    }

    /** 新增或编辑当前模式下的命令书签。 */
    fun saveBookmark(existingId: String?, label: String, command: String) {
        val fastboot = state.value.fastboot
        viewModelScope.launch {
            commandStore.upsertBookmark(
                label = label,
                command = command,
                fastboot = fastboot,
                existingId = existingId,
            )
        }
    }

    /** 删除指定 ID 的命令书签。 */
    fun removeBookmark(id: String) {
        viewModelScope.launch {
            commandStore.removeBookmark(id)
        }
    }

    /** 按 [orderedIds] 自定义排序当前模式下的命令书签。 */
    fun reorderBookmarks(orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        val fastboot = state.value.fastboot
        val reordered = reorderBookmarkList(allBookmarks, orderedIds, fastboot)
        if (reordered == allBookmarks) return
        allBookmarks = reordered
        syncModeCollections()
        viewModelScope.launch {
            commandStore.reorderBookmarks(orderedIds, fastboot)
        }
    }

    /** 清空当前终端会话输出历史记录。 */
    fun clearSession() {
        if (state.value.operationStatus is OperationStatus.Running) return
        state.update {
            it.copy(
                entries = emptyList(),
                output = "",
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    /** 校验并执行当前输入的 ADB Shell 或 Fastboot 命令。 */
    fun onExecuteClick() {
        if (state.value.operationStatus is OperationStatus.Running || state.value.summaryLoading) return
        val fastboot = adbRepository.sessionKind() == AdbSessionKind.UsbFastboot
        val parsed = CommandInputParser.parse(state.value.command, fastboot)
        if (parsed is CommandInputParser.Result.Rejected) {
            state.update {
                it.copy(
                    fastboot = fastboot,
                    operationStatus = OperationStatus.Failed(
                        text = appString(R.string.shell_cannot_execute),
                        suggestion = appString(
                            when (parsed.error) {
                                CommandInputParser.Error.Empty -> R.string.shell_enter_command_hint
                                CommandInputParser.Error.WrongMode -> R.string.command_wrong_mode
                                CommandInputParser.Error.Devices -> R.string.command_devices_hint
                                CommandInputParser.Error.HostCommand -> R.string.command_host_only_hint
                                CommandInputParser.Error.ClientOptions -> R.string.command_client_options_hint
                                CommandInputParser.Error.FastbootSyntax -> R.string.command_fastboot_syntax_hint
                                CommandInputParser.Error.FileTransfer -> R.string.command_fastboot_file_hint
                            },
                        ),
                    ),
                )
            }
            return
        }

        val command = (parsed as CommandInputParser.Result.Ready).command
        val entryId = entryIds.getAndIncrement()
        val startedAt = SystemClock.elapsedRealtime()

        state.update { snapshot ->
            snapshot.copy(
                executeEnabled = false,
                fastboot = fastboot,
                command = "",
                entries = (snapshot.entries + ShellSessionEntry(id = entryId, command = command, running = true)).takeLast(60),
                operationStatus = OperationStatus.Running(appString(R.string.shell_executing, command)),
            )
        }

        viewModelScope.launch {
            commandStore.recordHistory(command, fastboot)

            if (fastboot) {
                val res = adbRepository.runFastbootCommand(command)
                val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
                when (res) {
                    is AdbOperationResult.Success -> applySuccess(entryId, res.data, exitCode = 0, durationMs = elapsed)
                    is AdbOperationResult.Failure -> applyFailure(entryId, res, elapsed)
                }
                return@launch
            }

            val res = adbRepository.runShell(command, timeoutMillis = null)
            val elapsed = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
            when (res) {
                is AdbOperationResult.Success -> {
                    val commandResult = res.data
                    val combinedOutput = buildString {
                        if (commandResult.output.isNotBlank()) append(commandResult.output.trim())
                        if (commandResult.errorOutput.isNotBlank()) {
                            if (isNotEmpty()) appendLine()
                            append(commandResult.errorOutput.trim())
                        }
                        if (isEmpty()) append(appString(R.string.shell_command_no_output))
                    }
                    applySuccess(entryId, combinedOutput, commandResult.exitCode, elapsed)
                }
                is AdbOperationResult.Failure -> applyFailure(entryId, res, elapsed)
            }
        }
    }

    private fun applySuccess(
        entryId: Long,
        output: String,
        exitCode: Int,
        durationMs: Long,
    ) {
        val connectedNow = adbRepository.sessionKind() != AdbSessionKind.None
        state.update { snapshot ->
            snapshot.copy(
                output = output,
                entries = snapshot.entries.map { item ->
                    if (item.id == entryId) {
                        item.copy(
                            output = output,
                            exitCode = exitCode,
                            durationMs = durationMs,
                            running = false,
                            failed = exitCode != 0,
                        )
                    } else {
                        item
                    }
                },
                connected = connectedNow,
                executeEnabled = snapshot.command.isNotBlank() && connectedNow,
                operationStatus = OperationStatus.Idle,
            )
        }
    }

    private fun applyFailure(
        entryId: Long,
        result: AdbOperationResult.Failure,
        durationMs: Long,
    ) {
        val connectedNow = adbRepository.sessionKind() != AdbSessionKind.None
        val rawOut = result.output
        val errorBody = buildString {
            if (!rawOut.isNullOrBlank()) {
                appendLine(rawOut.trim())
            }
            append(result.message)
            if (result.suggestion.isNotBlank()) {
                append(" — ")
                append(result.suggestion)
            }
        }
        state.update { snapshot ->
            snapshot.copy(
                connected = connectedNow,
                executeEnabled = snapshot.command.isNotBlank() && connectedNow,
                output = errorBody,
                entries = snapshot.entries.map { item ->
                    if (item.id == entryId) {
                        item.copy(
                            output = errorBody,
                            exitCode = null,
                            durationMs = durationMs,
                            running = false,
                            failed = true,
                        )
                    } else {
                        item
                    }
                },
                operationStatus = OperationStatus.Idle,
            )
        }
    }
}
