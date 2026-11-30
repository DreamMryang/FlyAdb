package com.dreammryang.androidutils.flyadb.ui.shell

import android.content.ClipData
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.data.ShellBookmark
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class BookmarkDraft(
    val existingId: String? = null,
    val label: String = "",
    val command: String = "",
)

@Composable
fun ShellScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: ShellViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipLabel = stringResource(R.string.shell_output_title)
    val copied = stringResource(R.string.command_result_copied)
    val keyboard = LocalSoftwareKeyboardController.current

    ShellContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onCommandChanged = viewModel::onCommandChanged,
        onExecuteClick = {
            keyboard?.hide()
            viewModel.onExecuteClick()
        },
        onQuickRun = { cmd ->
            keyboard?.hide()
            viewModel.onQuickCommand(cmd)
        },
        onHistoryCommandClick = viewModel::onHistoryCommandClick,
        onRemoveHistoryItem = viewModel::removeHistoryItem,
        onClearHistory = viewModel::clearHistory,
        onSaveBookmark = viewModel::saveBookmark,
        onRemoveBookmark = viewModel::removeBookmark,
        onReorderBookmarks = viewModel::reorderBookmarks,
        onClearSession = viewModel::clearSession,
        onRefreshSummary = viewModel::refreshSummary,
        onCopy = { text ->
            scope.launch {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(clipLabel, text)))
                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShellContent(
    bottomPadding: Dp = 0.dp,
    uiState: ShellUiState,
    onBackClick: () -> Unit,
    onCommandChanged: (String) -> Unit,
    onExecuteClick: () -> Unit,
    onQuickRun: (String) -> Unit = {},
    onHistoryCommandClick: (String) -> Unit,
    onRemoveHistoryItem: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onSaveBookmark: (String?, String, String) -> Unit = { _, _, _ -> },
    onRemoveBookmark: (String) -> Unit = {},
    onReorderBookmarks: (List<String>) -> Unit = {},
    onClearSession: () -> Unit = {},
    onRefreshSummary: () -> Unit = {},
    onCopy: (String) -> Unit = {},
) {
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val bookmarkSavedText = stringResource(R.string.shell_bookmark_saved)
    val running = uiState.operationStatus is OperationStatus.Running || uiState.summaryLoading

    var showHistorySheet by rememberSaveable { mutableStateOf(false) }
    var showBookmarksSheet by rememberSaveable { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<BookmarkDraft?>(null) }

    fun openSaveBookmarkFor(command: String) {
        val trimmed = command.trim()
        val matched = uiState.bookmarks.firstOrNull { it.command == trimmed }
        editingBookmark = if (matched != null) {
            BookmarkDraft(existingId = matched.id, label = matched.label, command = matched.command)
        } else {
            BookmarkDraft(command = trimmed)
        }
    }

    LaunchedEffect(uiState.entries.size, uiState.entries.lastOrNull()?.running) {
        if (uiState.entries.isNotEmpty()) {
            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = bottomPadding),
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(
                                if (uiState.fastboot) R.string.fastboot_console_title else R.string.shell_title,
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TagPill(text = if (uiState.fastboot) "Fastboot" else "ADB")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showBookmarksSheet = true }) {
                        Icon(
                            imageVector = AppIcons.Bookmark,
                            contentDescription = stringResource(R.string.shell_bookmarks_title),
                        )
                    }
                    IconButton(onClick = { showHistorySheet = true }) {
                        Icon(
                            imageVector = AppIcons.History,
                            contentDescription = stringResource(R.string.shell_history_title),
                        )
                    }
                    if (uiState.entries.isNotEmpty()) {
                        Box {
                            IconButton(onClick = { moreMenuExpanded = true }) {
                                Icon(
                                    imageVector = AppIcons.More,
                                    contentDescription = null,
                                )
                            }
                            DropdownMenu(
                                expanded = moreMenuExpanded,
                                onDismissRequest = { moreMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.command_copy_result)) },
                                    leadingIcon = { Icon(AppIcons.Copy, contentDescription = null) },
                                    onClick = {
                                        moreMenuExpanded = false
                                        val transcript = uiState.entries.joinToString("\n\n") { entry ->
                                            "$ ${entry.command}\n${entry.output}"
                                        }
                                        onCopy(transcript)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.shell_clear_session)) },
                                    leadingIcon = { Icon(AppIcons.Delete, contentDescription = null) },
                                    enabled = !running,
                                    onClick = {
                                        moreMenuExpanded = false
                                        onClearSession()
                                    },
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(bottom = bottomPadding)
                .imePadding(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = AppDimens.ScreenPadding,
                    top = 8.dp,
                    end = AppDimens.ScreenPadding,
                    bottom = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (uiState.fastboot) {
                    item(key = "fastboot-summary") {
                        FastbootControls(
                            state = uiState,
                            onRefresh = onRefreshSummary,
                            onReboot = onQuickRun,
                            onCopy = onCopy,
                        )
                    }
                }

                if (uiState.entries.isEmpty()) {
                    item(key = "empty-session") {
                        EmptyState(
                            title = stringResource(R.string.shell_empty_session_title),
                            message = stringResource(
                                if (uiState.fastboot) R.string.fastboot_command_input_hint
                                else R.string.adb_command_input_hint,
                            ),
                            icon = AppIcons.Terminal,
                        )
                    }
                } else {
                    items(uiState.entries, key = { it.id }) { entry ->
                        val isBookmarked = uiState.bookmarks.any { it.command == entry.command }
                        SessionEntryCard(
                            entry = entry,
                            bookmarked = isBookmarked,
                            enabled = !running && uiState.connected,
                            onBookmark = { openSaveBookmarkFor(entry.command) },
                            onRerun = { onQuickRun(entry.command) },
                            onCopy = { onCopy(entry.output.ifBlank { entry.command }) },
                        )
                    }
                }
            }

            if (uiState.operationStatus is OperationStatus.Failed) {
                Box(modifier = Modifier.padding(horizontal = AppDimens.ScreenPadding, vertical = 4.dp)) {
                    OperationStatusMessage(status = uiState.operationStatus, showProgress = false)
                }
            }

            CommandInputDock(
                uiState = uiState,
                running = running,
                onCommandChanged = onCommandChanged,
                onExecuteClick = onExecuteClick,
                onSaveInputBookmark = { openSaveBookmarkFor(uiState.command) },
            )
        }
    }

    ShellHistorySheet(
        visible = showHistorySheet,
        history = uiState.history,
        bookmarks = uiState.bookmarks,
        canRun = !running && uiState.connected,
        onDismiss = { showHistorySheet = false },
        onSelectCommand = { cmd ->
            showHistorySheet = false
            onHistoryCommandClick(cmd)
        },
        onRunCommand = { cmd ->
            showHistorySheet = false
            onQuickRun(cmd)
        },
        onBookmarkCommand = { cmd -> openSaveBookmarkFor(cmd) },
        onDeleteCommand = onRemoveHistoryItem,
        onClearAll = onClearHistory,
    )

    ShellBookmarksSheet(
        visible = showBookmarksSheet,
        bookmarks = uiState.bookmarks,
        canRun = !running && uiState.connected,
        onDismiss = { showBookmarksSheet = false },
        onNewBookmark = {
            editingBookmark = BookmarkDraft(command = uiState.command.trim())
        },
        onSelectBookmark = { bm ->
            showBookmarksSheet = false
            onCommandChanged(bm.command)
        },
        onRunBookmark = { bm ->
            showBookmarksSheet = false
            onQuickRun(bm.command)
        },
        onEditBookmark = { bm ->
            editingBookmark = BookmarkDraft(
                existingId = bm.id,
                label = bm.label,
                command = bm.command,
            )
        },
        onDeleteBookmark = { bm -> onRemoveBookmark(bm.id) },
        onReorderBookmarks = onReorderBookmarks,
    )

    editingBookmark?.let { draft ->
        BookmarkEditorDialog(
            draft = draft,
            fastboot = uiState.fastboot,
            onDismiss = { editingBookmark = null },
            onSave = { label, cmd ->
                onSaveBookmark(draft.existingId, label, cmd)
                editingBookmark = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = bookmarkSavedText,
                        duration = SnackbarDuration.Short,
                    )
                }
            },
        )
    }
}

@Composable
private fun SessionEntryCard(
    entry: ShellSessionEntry,
    bookmarked: Boolean,
    enabled: Boolean,
    onBookmark: () -> Unit,
    onRerun: () -> Unit,
    onCopy: () -> Unit,
) {
    val semantic = AppTheme.semanticColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.CardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            if (entry.failed) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$ ${entry.command}",
                    modifier = Modifier.weight(1f),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (entry.running) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    val code = entry.exitCode
                    if (code != null) {
                        val (bg, fg) = if (code == 0) {
                            semantic.successContainer to semantic.onSuccessContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                        }
                        TagPill(
                            text = stringResource(R.string.shell_exit_code_badge, code),
                            containerColor = bg,
                            contentColor = fg,
                        )
                    }
                    Text(
                        text = "${entry.durationMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(
                        onClick = onBookmark,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            imageVector = if (bookmarked) AppIcons.Bookmark else AppIcons.BookmarkAdd,
                            contentDescription = stringResource(R.string.shell_save_bookmark),
                            modifier = Modifier.size(15.dp),
                            tint = if (bookmarked) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = onRerun,
                        enabled = enabled,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            AppIcons.Refresh,
                            contentDescription = stringResource(R.string.shell_rerun),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(28.dp),
                    ) {
                        Icon(
                            AppIcons.Copy,
                            contentDescription = stringResource(R.string.command_copy_result),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }

            if (entry.output.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Text(
                            text = entry.output,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (entry.failed) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommandInputDock(
    uiState: ShellUiState,
    running: Boolean,
    onCommandChanged: (String) -> Unit,
    onExecuteClick: () -> Unit,
    onSaveInputBookmark: () -> Unit,
) {
    val inputTrimmed = uiState.command.trim()
    val inputBookmarked = inputTrimmed.isNotEmpty() && uiState.bookmarks.any { it.command == inputTrimmed }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppDimens.ScreenPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = uiState.command,
                    onValueChange = onCommandChanged,
                    enabled = !running,
                    modifier = Modifier.weight(1f),
                    prefix = {
                        Text(
                            text = if (uiState.fastboot) "fb> " else "$ ",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailingIcon = if (uiState.command.isNotBlank()) {
                        {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = onSaveInputBookmark,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (inputBookmarked) AppIcons.Bookmark else AppIcons.BookmarkAdd,
                                        contentDescription = stringResource(R.string.shell_save_bookmark),
                                        modifier = Modifier.size(18.dp),
                                        tint = if (inputBookmarked) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { onCommandChanged("") },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        null
                    },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (uiState.executeEnabled && !running) onExecuteClick()
                        },
                    ),
                    shape = RoundedCornerShape(AppDimens.ControlRadius),
                )

                FilledIconButton(
                    onClick = onExecuteClick,
                    enabled = uiState.executeEnabled && !running,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(AppIcons.Send, contentDescription = stringResource(R.string.action_execute))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShellHistorySheet(
    visible: Boolean,
    history: List<String>,
    bookmarks: List<ShellBookmark>,
    canRun: Boolean,
    onDismiss: () -> Unit,
    onSelectCommand: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onBookmarkCommand: (String) -> Unit,
    onDeleteCommand: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    if (!visible) return
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shell_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearAll) {
                        Icon(
                            imageVector = AppIcons.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.shell_clear_history))
                    }
                }
            }

            if (history.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.shell_no_history),
                    icon = AppIcons.History,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(history, key = { it }) { cmd ->
                        val isSaved = bookmarks.any { it.command == cmd }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AppDimens.ControlRadius))
                                .clickable { onSelectCommand(cmd) },
                            shape = RoundedCornerShape(AppDimens.ControlRadius),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = cmd,
                                    modifier = Modifier.weight(1f),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                IconButton(
                                    onClick = { onBookmarkCommand(cmd) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkAdd,
                                        contentDescription = stringResource(R.string.shell_save_bookmark),
                                        modifier = Modifier.size(18.dp),
                                        tint = if (isSaved) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { onRunCommand(cmd) },
                                    enabled = canRun,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Play,
                                        contentDescription = stringResource(R.string.action_execute),
                                        modifier = Modifier.size(18.dp),
                                        tint = if (canRun) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteCommand(cmd) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShellBookmarksSheet(
    visible: Boolean,
    bookmarks: List<ShellBookmark>,
    canRun: Boolean,
    onDismiss: () -> Unit,
    onNewBookmark: () -> Unit,
    onSelectBookmark: (ShellBookmark) -> Unit,
    onRunBookmark: (ShellBookmark) -> Unit,
    onEditBookmark: (ShellBookmark) -> Unit,
    onDeleteBookmark: (ShellBookmark) -> Unit,
    onReorderBookmarks: (List<String>) -> Unit,
) {
    if (!visible) return
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var localBookmarks by remember { mutableStateOf(bookmarks) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var draggingOffsetY by remember { mutableFloatStateOf(0f) }

    val latestBookmarks by rememberUpdatedState(bookmarks)
    val latestOnReorder by rememberUpdatedState(onReorderBookmarks)

    LaunchedEffect(bookmarks, draggingId) {
        if (draggingId == null) {
            localBookmarks = bookmarks
        }
    }

    LaunchedEffect(draggingId) {
        val activeId = draggingId ?: return@LaunchedEffect
        while (draggingId == activeId) {
            val layoutInfo = listState.layoutInfo
            val currentInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeId }
            if (currentInfo != null) {
                val itemTop = currentInfo.offset + draggingOffsetY
                val itemBottom = itemTop + currentInfo.size
                val viewportTop = layoutInfo.viewportStartOffset.toFloat()
                val viewportBottom = layoutInfo.viewportEndOffset.toFloat()
                val edgeThreshold = 72f
                val overscroll = when {
                    itemTop < viewportTop + edgeThreshold ->
                        ((itemTop - (viewportTop + edgeThreshold)) * 0.25f).coerceAtLeast(-18f)
                    itemBottom > viewportBottom - edgeThreshold ->
                        ((itemBottom - (viewportBottom - edgeThreshold)) * 0.25f).coerceAtMost(18f)
                    else -> 0f
                }
                if (overscroll != 0f) {
                    val scrolled = listState.scrollBy(overscroll)
                    if (scrolled != 0f) {
                        draggingOffsetY += scrolled
                    }
                }
            }
            delay(16L)
        }
    }

    fun finishDrag() {
        val activeId = draggingId ?: return
        val finalOrder = localBookmarks.map { it.id }
        draggingId = null
        draggingOffsetY = 0f
        if (activeId.isNotEmpty() && finalOrder != latestBookmarks.map { it.id }) {
            latestOnReorder(finalOrder)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shell_bookmarks_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                FilledTonalButton(onClick = onNewBookmark) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.shell_new_bookmark))
                }
            }

            if (localBookmarks.isEmpty()) {
                EmptyState(
                    title = stringResource(R.string.shell_bookmarks_title),
                    message = stringResource(R.string.shell_bookmarks_empty),
                    icon = AppIcons.Bookmark,
                )
            } else {
                val canReorder = localBookmarks.size > 1
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(localBookmarks, key = { it.id }) { bm ->
                        val isDragging = draggingId == bm.id
                        val itemModifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .then(if (!isDragging) Modifier.animateItem() else Modifier)
                            .graphicsLayer {
                                if (isDragging) {
                                    translationY = draggingOffsetY
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                            }
                            .clip(RoundedCornerShape(AppDimens.ControlRadius))
                            .clickable(enabled = draggingId == null) { onSelectBookmark(bm) }

                        Surface(
                            modifier = itemModifier,
                            shape = RoundedCornerShape(AppDimens.ControlRadius),
                            color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh
                            else MaterialTheme.colorScheme.surfaceContainer,
                            shadowElevation = if (isDragging) 6.dp else 0.dp,
                            border = if (isDragging) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                            } else {
                                null
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = if (canReorder) 6.dp else 14.dp,
                                        top = 10.dp,
                                        bottom = 10.dp,
                                        end = 6.dp,
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (canReorder) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .pointerInput(bm.id) {
                                                detectDragGestures(
                                                    onDragStart = {
                                                        draggingId = bm.id
                                                        draggingOffsetY = 0f
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    },
                                                    onDragEnd = { finishDrag() },
                                                    onDragCancel = { finishDrag() },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        draggingOffsetY += dragAmount.y
                                                        val currentIndex = localBookmarks.indexOfFirst { it.id == bm.id }
                                                        val currentInfo = listState.layoutInfo.visibleItemsInfo
                                                            .firstOrNull { it.key == bm.id }
                                                        if (currentIndex != -1 && currentInfo != null) {
                                                            val currentMiddle =
                                                                currentInfo.offset + draggingOffsetY + currentInfo.size / 2f
                                                            val targetIndex = when {
                                                                draggingOffsetY > 0f && currentIndex < localBookmarks.lastIndex -> {
                                                                    val nextIndex = currentIndex + 1
                                                                    val nextInfo = listState.layoutInfo.visibleItemsInfo
                                                                        .firstOrNull { it.key == localBookmarks[nextIndex].id }
                                                                    if (nextInfo != null && currentMiddle > nextInfo.offset + nextInfo.size / 2f) {
                                                                        nextIndex
                                                                    } else {
                                                                        -1
                                                                    }
                                                                }
                                                                draggingOffsetY < 0f && currentIndex > 0 -> {
                                                                    val prevIndex = currentIndex - 1
                                                                    val prevInfo = listState.layoutInfo.visibleItemsInfo
                                                                        .firstOrNull { it.key == localBookmarks[prevIndex].id }
                                                                    if (prevInfo != null && currentMiddle < prevInfo.offset + prevInfo.size / 2f) {
                                                                        prevIndex
                                                                    } else {
                                                                        -1
                                                                    }
                                                                }
                                                                else -> -1
                                                            }
                                                            if (targetIndex != -1) {
                                                                val targetInfo = listState.layoutInfo.visibleItemsInfo
                                                                    .firstOrNull { it.key == localBookmarks[targetIndex].id }
                                                                if (targetInfo != null) {
                                                                    val mutable = localBookmarks.toMutableList()
                                                                    val moved = mutable.removeAt(currentIndex)
                                                                    mutable.add(targetIndex, moved)
                                                                    localBookmarks = mutable
                                                                    draggingOffsetY -= (targetInfo.offset - currentInfo.offset)
                                                                }
                                                            }
                                                        }
                                                    },
                                                )
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.DragHandle,
                                            contentDescription = stringResource(R.string.shell_reorder_bookmark),
                                            modifier = Modifier.size(18.dp),
                                            tint = if (isDragging) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = AppIcons.Bookmark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = bm.displayLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (bm.label.isNotBlank() && bm.label.trim() != bm.command) {
                                        Text(
                                            text = bm.command,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onRunBookmark(bm) },
                                    enabled = canRun,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Play,
                                        contentDescription = stringResource(R.string.action_execute),
                                        modifier = Modifier.size(18.dp),
                                        tint = if (canRun) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outline,
                                    )
                                }
                                IconButton(
                                    onClick = { onEditBookmark(bm) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Edit,
                                        contentDescription = stringResource(R.string.shell_edit_bookmark),
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteBookmark(bm) },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        modifier = Modifier.size(17.dp),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarkEditorDialog(
    draft: BookmarkDraft,
    fastboot: Boolean,
    onDismiss: () -> Unit,
    onSave: (label: String, command: String) -> Unit,
) {
    var label by rememberSaveable(draft.existingId, draft.label) { mutableStateOf(draft.label) }
    var command by rememberSaveable(draft.existingId, draft.command) { mutableStateOf(draft.command) }
    val valid = command.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (draft.existingId != null) R.string.shell_edit_bookmark
                    else R.string.shell_save_bookmark,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(36) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.shell_bookmark_label_hint)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            stringResource(
                                if (fastboot) R.string.fastboot_console_title else R.string.shell_command_label,
                            ),
                        )
                    },
                    minLines = 1,
                    maxLines = 4,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(label, command) },
                enabled = valid,
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
    )
}

@Preview(name = "Shell 终端 - 书签标签与历史弹窗入口", showBackground = true, widthDp = 390)
@Composable
private fun ShellContentPreview() {
    AdbManagerTheme {
        ShellContent(
            uiState = ShellUiState(
                connected = true,
                bookmarks = listOf(
                    ShellBookmark("1", "关闭过渡动画", "settings put global window_animation_scale 0", false),
                    ShellBookmark("2", "查看帧率", "dumpsys SurfaceFlinger --latency", false),
                ),
                entries = listOf(
                    ShellSessionEntry(
                        id = 1,
                        command = "settings put global window_animation_scale 0",
                        output = "命令执行完成，无输出。",
                        exitCode = 0,
                        durationMs = 38,
                    ),
                ),
                history = listOf("settings put global window_animation_scale 0"),
            ),
            onBackClick = {},
            onCommandChanged = {},
            onExecuteClick = {},
            onHistoryCommandClick = {},
        )
    }
}
