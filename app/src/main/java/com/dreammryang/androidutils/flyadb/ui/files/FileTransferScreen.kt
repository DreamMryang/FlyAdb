package com.dreammryang.androidutils.flyadb.ui.files

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.model.RemoteFileEntry
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import java.util.Locale

@Composable
fun FileTransferScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: FileTransferViewModel = viewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.onStoragePermissionResult()
    }
    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onStoragePermissionResult()
    }

    BackHandler(enabled = uiState.selectedPaths.isNotEmpty()) {
        viewModel.clearSelection()
    }

    LaunchedEffect(Unit) {
        viewModel.onStoragePermissionResult()
        viewModel.refreshAll()
    }

    FileManagerContent(
        uiState = uiState,
        bottomPadding = bottomPadding,
        onBackClick = onBackClick,
        onRefreshClick = viewModel::refreshAll,
        onGoUpPane = viewModel::goUp,
        onNavigateToPath = viewModel::navigateToPath,
        onSyncClick = viewModel::syncPathFromOther,
        onTransferClick = viewModel::transferSelected,
        onCancelTransfer = viewModel::cancelTransfer,
        onNewFolderClick = viewModel::showNewFolderDialog,
        onRenameEntry = viewModel::renameEntry,
        onTransferEntry = viewModel::transferEntry,
        onDeleteSelected = viewModel::requestDeleteSelected,
        onClearSelection = viewModel::clearSelection,
        onPathClick = viewModel::showJumpDialog,
        onActivatePane = viewModel::setActivePane,
        onOpenEntry = viewModel::openEntry,
        onSelectEntry = viewModel::selectEntry,
        onDeleteEntry = viewModel::requestDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onDismissNewFolder = viewModel::dismissNewFolderDialog,
        onCreateFolder = viewModel::createFolder,
        onDismissRename = viewModel::dismissRenameDialog,
        onRenameInputChanged = viewModel::onRenameInputChanged,
        onConfirmRename = viewModel::confirmRename,
        onDismissJump = viewModel::dismissJumpDialog,
        onJumpInputChanged = viewModel::onJumpInputChanged,
        onConfirmJump = viewModel::confirmJump,
        onRequestStoragePermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                permissionLauncher.launch(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            } else {
                legacyPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileManagerContent(
    uiState: FileTransferUiState,
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onGoUpPane: (FilePaneId) -> Unit,
    onNavigateToPath: (FilePaneId, String) -> Unit = { _, _ -> },
    onSyncClick: () -> Unit,
    onTransferClick: () -> Unit,
    onCancelTransfer: () -> Unit,
    onNewFolderClick: () -> Unit,
    onRenameEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onTransferEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onDeleteSelected: () -> Unit,
    onClearSelection: () -> Unit = {},
    onPathClick: () -> Unit,
    onActivatePane: (FilePaneId) -> Unit,
    onOpenEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onSelectEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onDeleteEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissNewFolder: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onDismissRename: () -> Unit,
    onRenameInputChanged: (String) -> Unit,
    onConfirmRename: () -> Unit,
    onDismissJump: () -> Unit,
    onJumpInputChanged: (String) -> Unit,
    onConfirmJump: () -> Unit,
    onRequestStoragePermission: () -> Unit,
) {
    val context = LocalContext.current
    var menuEntry by remember { mutableStateOf<Pair<FilePaneId, RemoteFileEntry>?>(null) }
    var detailsEntry by remember { mutableStateOf<RemoteFileEntry?>(null) }
    var forceSplitView by rememberSaveable { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val transferring = uiState.operationStatus is OperationStatus.Running
    val selectedCount = uiState.selectedPaths.size

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.action_file_manage),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val sideLabel = stringResource(
                            if (uiState.activePane == FilePaneId.Local) R.string.files_side_local
                            else R.string.files_side_remote,
                        )
                        Text(
                            text = if (selectedCount > 0) {
                                stringResource(R.string.files_title_selected_format, sideLabel, selectedCount)
                            } else {
                                stringResource(R.string.files_title_count_format, sideLabel, uiState.active.entries.size)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (transferring) {
                        IconButton(onClick = onCancelTransfer) {
                            Icon(AppIcons.Close, contentDescription = stringResource(R.string.files_cancel_transfer_desc))
                        }
                    } else {
                        IconButton(onClick = { forceSplitView = !forceSplitView }) {
                            Icon(
                                imageVector = AppIcons.SplitPane,
                                contentDescription = stringResource(R.string.files_toggle_split_view),
                                tint = if (forceSplitView) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = onNewFolderClick) {
                            Icon(AppIcons.FolderPlus, contentDescription = stringResource(R.string.files_new_folder_desc))
                        }
                        IconButton(onClick = onRefreshClick) {
                            Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.action_refresh))
                        }
                        Box {
                            IconButton(onClick = { moreMenuExpanded = true }) {
                                Icon(AppIcons.More, contentDescription = stringResource(R.string.files_more_actions))
                            }
                            DropdownMenu(
                                expanded = moreMenuExpanded,
                                onDismissRequest = { moreMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.files_sync_path_desc)) },
                                    leadingIcon = { Icon(AppIcons.Sync, null, Modifier.size(18.dp)) },
                                    onClick = {
                                        moreMenuExpanded = false
                                        onSyncClick()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (uiState.activePane == FilePaneId.Remote) R.string.files_jump_remote_title else R.string.files_jump_local_title)) },
                                    leadingIcon = { Icon(AppIcons.Edit, null, Modifier.size(18.dp)) },
                                    onClick = {
                                        moreMenuExpanded = false
                                        onPathClick()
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
        bottomBar = {
            AnimatedVisibility(visible = selectedCount > 0 && !transferring) {
                SelectionTransferBar(
                    activePane = uiState.activePane,
                    canTransferFiles = uiState.selectedFiles.isNotEmpty(),
                    onTransfer = onTransferClick,
                    onDelete = onDeleteSelected,
                    onClear = onClearSelection,
                    bottomPadding = bottomPadding,
                )
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val containerWidth = maxWidth
            val useDualPane = containerWidth >= 600.dp || forceSplitView

            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = uiState.needsStoragePermission) {
                    PermissionBanner(onRequestStoragePermission = onRequestStoragePermission)
                }

                if (uiState.operationStatus != OperationStatus.Idle) {
                    Box(modifier = Modifier.padding(horizontal = AppDimens.ScreenPadding, vertical = 4.dp)) {
                        OperationStatusMessage(status = uiState.operationStatus)
                    }
                }

                if (useDualPane) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        PaneContainer(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            paneId = FilePaneId.Local,
                            pane = uiState.local,
                            isActive = uiState.activePane == FilePaneId.Local,
                            compactSplit = containerWidth < 600.dp,
                            selectedPaths = uiState.selectedPaths.takeIf { uiState.activePane == FilePaneId.Local }.orEmpty(),
                            enabled = !transferring,
                            onActivate = onActivatePane,
                            onNavigateToPath = onNavigateToPath,
                            onEditPath = {
                                onActivatePane(FilePaneId.Local)
                                onPathClick()
                            },
                            onNavigateUp = { onGoUpPane(FilePaneId.Local) },
                            onOpenEntry = onOpenEntry,
                            onSelectEntry = onSelectEntry,
                            onLongPressEntry = { p, e ->
                                onActivatePane(p)
                                menuEntry = p to e
                            },
                        )
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        PaneContainer(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            paneId = FilePaneId.Remote,
                            pane = uiState.remote,
                            isActive = uiState.activePane == FilePaneId.Remote,
                            compactSplit = containerWidth < 600.dp,
                            selectedPaths = uiState.selectedPaths.takeIf { uiState.activePane == FilePaneId.Remote }.orEmpty(),
                            enabled = !transferring,
                            onActivate = onActivatePane,
                            onNavigateToPath = onNavigateToPath,
                            onEditPath = {
                                onActivatePane(FilePaneId.Remote)
                                onPathClick()
                            },
                            onNavigateUp = { onGoUpPane(FilePaneId.Remote) },
                            onOpenEntry = onOpenEntry,
                            onSelectEntry = onSelectEntry,
                            onLongPressEntry = { p, e ->
                                onActivatePane(p)
                                menuEntry = p to e
                            },
                        )
                    }
                } else {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppDimens.ScreenPadding, vertical = 6.dp),
                    ) {
                        FilePaneId.entries.forEachIndexed { index, paneId ->
                            val label = stringResource(
                                if (paneId == FilePaneId.Local) R.string.files_side_local
                                else R.string.files_side_remote,
                            )
                            SegmentedButton(
                                selected = uiState.activePane == paneId,
                                onClick = { onActivatePane(paneId) },
                                shape = SegmentedButtonDefaults.itemShape(index, FilePaneId.entries.size),
                                icon = {
                                    Icon(
                                        imageVector = if (paneId == FilePaneId.Local) AppIcons.Folder else AppIcons.Device,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                            ) {
                                Text(label)
                            }
                        }
                    }

                    val currentPaneId = uiState.activePane
                    PaneContainer(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        paneId = currentPaneId,
                        pane = uiState.pane(currentPaneId),
                        isActive = true,
                        compactSplit = false,
                        selectedPaths = uiState.selectedPaths,
                        enabled = !transferring,
                        onActivate = onActivatePane,
                        onNavigateToPath = onNavigateToPath,
                        onEditPath = onPathClick,
                        onNavigateUp = { onGoUpPane(currentPaneId) },
                        onOpenEntry = onOpenEntry,
                        onSelectEntry = onSelectEntry,
                        onLongPressEntry = { p, e ->
                            onActivatePane(p)
                            menuEntry = p to e
                        },
                    )
                }
            }
        }
    }

    menuEntry?.let { (pane, entry) ->
        FileActionSheet(
            entry = entry,
            pane = pane,
            onDismiss = { menuEntry = null },
            onTransfer = {
                menuEntry = null
                onTransferEntry(pane, entry)
            },
            onRename = {
                menuEntry = null
                onRenameEntry(pane, entry)
            },
            onDelete = {
                menuEntry = null
                onDeleteEntry(pane, entry)
            },
            onCopyPath = {
                copyFileText(context, entry.name, entry.path)
                menuEntry = null
            },
            onCopyName = {
                copyFileText(context, entry.name, entry.name)
                menuEntry = null
            },
            onDetails = {
                menuEntry = null
                detailsEntry = entry
            },
        )
    }

    detailsEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { detailsEntry = null },
            title = { Text(entry.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.files_path_label) + ": " + entry.path,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = if (entry.isDirectory) stringResource(R.string.files_dir_meta) else formatBytes(entry.sizeBytes),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                Button(onClick = { detailsEntry = null }) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
        )
    }

    DeleteConfirmDialog(
        label = uiState.pendingDeleteLabel,
        onDismiss = onCancelDelete,
        onConfirm = onConfirmDelete,
    )
    NewFolderDialog(
        visible = uiState.newFolderDialogVisible,
        onDismiss = onDismissNewFolder,
        onCreate = onCreateFolder,
    )
    RenameDialog(
        visible = uiState.renameDialogVisible,
        value = uiState.renameInput,
        error = uiState.renameError,
        onDismiss = onDismissRename,
        onValueChange = onRenameInputChanged,
        onConfirm = onConfirmRename,
    )
    JumpPathDialog(
        visible = uiState.jumpDialogVisible,
        value = uiState.jumpInput,
        error = uiState.jumpError,
        isRemote = uiState.activePane == FilePaneId.Remote,
        onDismiss = onDismissJump,
        onValueChange = onJumpInputChanged,
        onConfirm = onConfirmJump,
    )
}

@Composable
private fun PaneContainer(
    modifier: Modifier,
    paneId: FilePaneId,
    pane: FilePaneState,
    isActive: Boolean,
    compactSplit: Boolean,
    selectedPaths: Set<String>,
    enabled: Boolean,
    onActivate: (FilePaneId) -> Unit,
    onNavigateToPath: (FilePaneId, String) -> Unit,
    onEditPath: () -> Unit,
    onNavigateUp: () -> Unit,
    onOpenEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onSelectEntry: (FilePaneId, RemoteFileEntry) -> Unit,
    onLongPressEntry: (FilePaneId, RemoteFileEntry) -> Unit,
) {
    Column(
        modifier = modifier.background(
            if (isActive) MaterialTheme.colorScheme.background
            else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f),
        ),
    ) {
        BreadcrumbBar(
            paneId = paneId,
            path = pane.path,
            isActive = isActive,
            compact = compactSplit,
            onCrumbClick = { target -> onNavigateToPath(paneId, target) },
            onEditPath = onEditPath,
        )

        if (!compactSplit) {
            QuickBookmarksRow(
                paneId = paneId,
                onBookmarkClick = { target -> onNavigateToPath(paneId, target) },
            )
        }

        HorizontalDivider(
            color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant,
            thickness = if (isActive) 2.dp else 1.dp,
        )

        Box(modifier = Modifier.weight(1f)) {
            if (pane.loading && pane.entries.isEmpty()) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(28.dp)
                        .align(Alignment.Center),
                    strokeWidth = 2.5.dp,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = if (compactSplit) 6.dp else 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (pane.canGoUp) {
                        item(key = "$paneId-up") {
                            NavigateUpRow(enabled = enabled, onClick = onNavigateUp)
                        }
                    }
                    if (pane.entries.isEmpty()) {
                        item(key = "$paneId-empty") {
                            EmptyState(
                                title = pane.error ?: stringResource(R.string.files_empty_dir),
                                icon = AppIcons.Folder,
                                modifier = Modifier.clickable(enabled = enabled) { onActivate(paneId) },
                            )
                        }
                    } else {
                        items(
                            items = pane.entries,
                            key = { it.path },
                            contentType = { if (it.isDirectory) "dir" else "file" },
                        ) { entry ->
                            FileRow(
                                entry = entry,
                                selected = entry.path in selectedPaths,
                                showCheckbox = selectedPaths.isNotEmpty() && !entry.isDirectory,
                                compact = compactSplit,
                                enabled = enabled,
                                onClick = {
                                    onActivate(paneId)
                                    if (entry.isDirectory) onOpenEntry(paneId, entry)
                                    else onSelectEntry(paneId, entry)
                                },
                                onLongClick = { onLongPressEntry(paneId, entry) },
                            )
                        }
                    }
                }
            }

            if (pane.loading && pane.entries.isNotEmpty()) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    paneId: FilePaneId,
    path: String,
    isActive: Boolean,
    compact: Boolean,
    onCrumbClick: (String) -> Unit,
    onEditPath: () -> Unit,
) {
    val segments = remember(path) { buildBreadcrumbs(path) }
    val scrollState = rememberScrollState()
    LaunchedEffect(path) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(if (paneId == FilePaneId.Local) R.string.files_side_local else R.string.files_side_remote) + ":",
                style = MaterialTheme.typography.labelMedium,
                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(end = 6.dp),
            )
            segments.forEachIndexed { idx, (label, fullPath) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (idx == segments.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (idx == segments.lastIndex) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onCrumbClick(fullPath) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                )
                if (idx < segments.lastIndex) {
                    Text(
                        text = "/",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
        IconButton(onClick = onEditPath, modifier = Modifier.size(30.dp)) {
            Icon(
                imageVector = AppIcons.Edit,
                contentDescription = stringResource(R.string.files_path_label),
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun buildBreadcrumbs(path: String): List<Pair<String, String>> {
    val normalized = path.replace('\\', '/').trimEnd('/')
    if (normalized.isBlank() || normalized == "/") return listOf("/" to "/")
    val parts = normalized.split('/').filter { it.isNotEmpty() }
    val result = mutableListOf("/" to "/")
    var running = ""
    for (part in parts) {
        running = "$running/$part"
        result += part to running
    }
    return result
}

@Composable
private fun QuickBookmarksRow(
    paneId: FilePaneId,
    onBookmarkClick: (String) -> Unit,
) {
    val bookmarks = remember(paneId) {
        if (paneId == FilePaneId.Remote) {
            listOf(
                "sdcard" to "/sdcard",
                "Download" to "/sdcard/Download",
                "DCIM" to "/sdcard/DCIM",
                "tmp" to "/data/local/tmp",
            )
        } else {
            val root = runCatching { Environment.getExternalStorageDirectory().absolutePath.trimEnd('/') }
                .getOrDefault("/sdcard")
            listOf(
                "Storage" to root,
                "Download" to "$root/Download",
                "DCIM" to "$root/DCIM",
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        bookmarks.forEach { (label, target) ->
            AssistChip(
                onClick = { onBookmarkClick(target) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Icon(AppIcons.Folder, null, Modifier.size(14.dp))
                },
            )
        }
    }
}

@Composable
private fun SelectionTransferBar(
    activePane: FilePaneId,
    canTransferFiles: Boolean,
    onTransfer: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    bottomPadding: Dp,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomPadding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onTransfer,
                enabled = canTransferFiles,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = if (activePane == FilePaneId.Local) AppIcons.Upload else AppIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(
                        if (activePane == FilePaneId.Local) R.string.files_push_to_remote
                        else R.string.files_pull_to_local,
                    ),
                )
            }
            FilledTonalButton(
                onClick = onDelete,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Icon(AppIcons.Delete, null, Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.action_delete))
            }
            IconButton(onClick = onClear) {
                Icon(AppIcons.Close, contentDescription = stringResource(R.string.action_clear_selection))
            }
        }
    }
}

@Composable
private fun PermissionBanner(onRequestStoragePermission: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppDimens.ScreenPadding, vertical = 4.dp),
        shape = RoundedCornerShape(AppDimens.ControlRadius),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = AppIcons.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.files_permission_required),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            FilledTonalButton(onClick = onRequestStoragePermission) {
                Text(stringResource(R.string.action_authorize))
            }
        }
    }
}

@Composable
private fun NavigateUpRow(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(AppDimens.ControlRadius))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = AppIcons.Folder,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "..",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    entry: RemoteFileEntry,
    selected: Boolean,
    showCheckbox: Boolean,
    compact: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val folderLabel = stringResource(R.string.files_dir_meta)
    val meta = remember(entry.isDirectory, entry.sizeBytes, folderLabel) {
        if (entry.isDirectory) folderLabel else formatBytes(entry.sizeBytes)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.ControlRadius))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                else Color.Transparent,
            )
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
    ) {
        if (showCheckbox) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onClick() },
                modifier = Modifier.size(20.dp),
            )
        }
        Icon(
            imageVector = if (entry.isDirectory) AppIcons.Folder else AppIcons.File,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = if (entry.isDirectory) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (entry.isDirectory) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (entry.isDirectory && !compact) {
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileActionSheet(
    entry: RemoteFileEntry,
    pane: FilePaneId,
    onDismiss: () -> Unit,
    onTransfer: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onCopyPath: () -> Unit,
    onCopyName: () -> Unit,
    onDetails: () -> Unit,
) {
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
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            if (!entry.isDirectory) {
                SheetActionItem(
                    icon = if (pane == FilePaneId.Local) AppIcons.Upload else AppIcons.Download,
                    label = stringResource(
                        if (pane == FilePaneId.Local) R.string.files_push_to_remote
                        else R.string.files_pull_to_local,
                    ),
                    onClick = onTransfer,
                )
            }
            SheetActionItem(AppIcons.Edit, stringResource(R.string.action_rename), onRename)
            SheetActionItem(AppIcons.Copy, stringResource(R.string.files_copy_name), onCopyName)
            SheetActionItem(AppIcons.Copy, stringResource(R.string.files_copy_path), onCopyPath)
            SheetActionItem(AppIcons.Info, stringResource(R.string.files_details), onDetails)
            SheetActionItem(AppIcons.Delete, stringResource(R.string.action_delete), onDelete, destructive = true)
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.ControlRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = color)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

private fun copyFileText(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, R.string.files_copied, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun DeleteConfirmDialog(label: String?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    if (label == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_delete_title_format, label)) },
        text = { Text(stringResource(R.string.files_delete_confirm_message)) },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(stringResource(R.string.action_delete))
            }
        },
    )
}

@Composable
private fun RenameDialog(
    visible: Boolean,
    value: String,
    error: String?,
    onDismiss: () -> Unit,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.action_rename)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(stringResource(R.string.files_new_name_label)) },
                isError = error != null,
                supportingText = error?.let { err -> { Text(err) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.action_confirm)) }
        },
    )
}

@Composable
private fun NewFolderDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    if (!visible) return
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.files_new_folder_desc)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.files_folder_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            Button(onClick = { onCreate(name) }) { Text(stringResource(R.string.action_create)) }
        },
    )
}

@Composable
private fun JumpPathDialog(
    visible: Boolean,
    value: String,
    error: String?,
    isRemote: Boolean,
    onDismiss: () -> Unit,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (isRemote) R.string.files_jump_remote_title else R.string.files_jump_local_title))
        },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(stringResource(R.string.files_path_label)) },
                isError = error != null,
                supportingText = error?.let { err -> { Text(err) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.action_confirm)) }
        },
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

@Preview(name = "文件管理 - 手机竖屏单栏", showBackground = true, widthDp = 390, heightDp = 780)
@Preview(name = "文件管理 - 平板横屏双栏", showBackground = true, widthDp = 720, heightDp = 480)
@Composable
private fun FileManagerContentPreview() {
    AdbManagerTheme {
        FileManagerContent(
            uiState = FileTransferUiState(
                local = FilePaneState(
                    path = "/sdcard/Download",
                    entries = listOf(
                        RemoteFileEntry("DCIM", "/sdcard/Download/DCIM", true, 0L),
                        RemoteFileEntry("release-signed-v1.0.apk", "/sdcard/Download/release-signed-v1.0.apk", false, 18_420_000L),
                    ),
                ),
                remote = FilePaneState(
                    path = "/sdcard/Download",
                    entries = listOf(
                        RemoteFileEntry("Movies", "/sdcard/Download/Movies", true, 0L),
                        RemoteFileEntry("logcat.txt", "/sdcard/Download/logcat.txt", false, 20480L),
                    ),
                ),
            ),
            onBackClick = {},
            onRefreshClick = {},
            onGoUpPane = {},
            onSyncClick = {},
            onTransferClick = {},
            onCancelTransfer = {},
            onNewFolderClick = {},
            onRenameEntry = { _, _ -> },
            onTransferEntry = { _, _ -> },
            onDeleteSelected = {},
            onPathClick = {},
            onActivatePane = {},
            onOpenEntry = { _, _ -> },
            onSelectEntry = { _, _ -> },
            onDeleteEntry = { _, _ -> },
            onCancelDelete = {},
            onConfirmDelete = {},
            onDismissNewFolder = {},
            onCreateFolder = {},
            onDismissRename = {},
            onRenameInputChanged = {},
            onConfirmRename = {},
            onDismissJump = {},
            onJumpInputChanged = {},
            onConfirmJump = {},
            onRequestStoragePermission = {},
        )
    }
}
