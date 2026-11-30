package com.dreammryang.androidutils.flyadb.ui.apps

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.AppInfo
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.ActiveDeviceBanner
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.install.InstallApkSheet
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.AppTheme
import kotlinx.coroutines.launch

@Composable
fun AppsScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: (() -> Unit)? = null,
    onGoConnectClick: () -> Unit = {},
    onLocalAppsClick: () -> Unit = {},
    onOnlineDownloadClick: () -> Unit = {},
    viewModel: AppsViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.android.package-archive"),
        onResult = viewModel::exportPendingApp,
    )
    val batchExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = viewModel::exportSelectedToTree,
    )

    var showInstallHubSheet by rememberSaveable { mutableStateOf(false) }
    var showApkPickerSheet by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = uiState.selectionMode) {
        viewModel.clearSelection()
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        viewModel.loadApps()
    }

    LaunchedEffect(uiState.pendingExportPackage) {
        uiState.pendingExportPackage?.let { packageName ->
            exportLauncher.launch("$packageName.apk")
        }
    }

    LaunchedEffect(uiState.pendingBatchExport) {
        if (uiState.pendingBatchExport) {
            batchExportLauncher.launch(null)
        }
    }

    AppsContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onGoConnectClick = onGoConnectClick,
        onOpenInstallHub = { showInstallHubSheet = true },
        onQueryChanged = viewModel::onQueryChanged,
        onFilterChanged = viewModel::onFilterChanged,
        onRefreshClick = { viewModel.loadApps(force = true) },
        loadIcon = viewModel::loadIcon,
        onToggleSelection = viewModel::toggleSelection,
        onSelectAll = viewModel::selectAllFiltered,
        onClearSelection = viewModel::clearSelection,
        onLaunchClick = viewModel::launchApp,
        onStopClick = viewModel::forceStopApp,
        onSetEnabledClick = viewModel::setAppEnabled,
        onExportClick = viewModel::requestExport,
        onUninstallClick = viewModel::uninstallApp,
        onBatchUninstallClick = viewModel::requestBatchUninstall,
        onBatchFreezeClick = { viewModel.requestBatchSetEnabled(false) },
        onBatchEnableClick = { viewModel.requestBatchSetEnabled(true) },
        onBatchExportClick = viewModel::requestBatchExport,
        onCancelPendingAction = viewModel::cancelPendingAction,
        onConfirmPendingAction = viewModel::confirmPendingAction,
    )

    InstallHubSheet(
        visible = showInstallHubSheet,
        onDismiss = { showInstallHubSheet = false },
        onPickLocalApk = {
            showInstallHubSheet = false
            showApkPickerSheet = true
        },
        onLocalAppsClick = {
            showInstallHubSheet = false
            onLocalAppsClick()
        },
        onOnlineDownloadClick = {
            showInstallHubSheet = false
            onOnlineDownloadClick()
        },
    )

    InstallApkSheet(
        visible = showApkPickerSheet,
        onDismiss = { showApkPickerSheet = false },
        onInstallSuccess = { viewModel.loadApps(force = true) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppsContent(
    bottomPadding: Dp = 0.dp,
    uiState: AppsUiState,
    onBackClick: (() -> Unit)? = null,
    onGoConnectClick: () -> Unit = {},
    onOpenInstallHub: () -> Unit = {},
    onQueryChanged: (String) -> Unit,
    onFilterChanged: (AppFilter) -> Unit,
    onRefreshClick: () -> Unit,
    loadIcon: suspend (String) -> Bitmap?,
    onToggleSelection: (String) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onLaunchClick: (String) -> Unit,
    onStopClick: (String) -> Unit,
    onSetEnabledClick: (AppInfo, Boolean) -> Unit,
    onExportClick: (String) -> Unit,
    onUninstallClick: (String) -> Unit,
    onBatchUninstallClick: () -> Unit = {},
    onBatchFreezeClick: () -> Unit = {},
    onBatchEnableClick: () -> Unit = {},
    onBatchExportClick: () -> Unit = {},
    onCancelPendingAction: () -> Unit,
    onConfirmPendingAction: () -> Unit,
) {
    val filteredApps = remember(uiState.apps, uiState.filter, uiState.query) { uiState.filteredApps }
    var detailApp by remember { mutableStateOf<AppInfo?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val copiedTemplate = stringResource(R.string.workbench_copied_value)
    val connected = uiState.activeDevice != null && uiState.sessionKind != AdbSessionKind.None && uiState.sessionKind != AdbSessionKind.UsbFastboot

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = bottomPadding),
            )
        },
        topBar = {
            if (uiState.selectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.apps_selected_count, uiState.selectedPackages.size),
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(AppIcons.Close, contentDescription = stringResource(R.string.action_clear_selection))
                        }
                    },
                    actions = {
                        IconButton(onClick = onSelectAll) {
                            Icon(AppIcons.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.apps_title),
                            fontWeight = FontWeight.SemiBold,
                        )
                    },
                    navigationIcon = {
                        if (onBackClick != null) {
                            IconButton(onClick = onBackClick) {
                                Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenInstallHub) {
                            Icon(AppIcons.Add, contentDescription = stringResource(R.string.apps_install_menu_title))
                        }
                        IconButton(onClick = onRefreshClick, enabled = connected && !uiState.loading) {
                            Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.apps_refresh_list_desc))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        },
        floatingActionButton = {
            if (!uiState.selectionMode && connected) {
                FloatingActionButton(
                    onClick = onOpenInstallHub,
                    modifier = Modifier.padding(bottom = bottomPadding),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(AppIcons.Install, contentDescription = stringResource(R.string.apps_install_menu_title))
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(visible = uiState.selectionMode) {
                BatchActionBar(
                    enabled = !uiState.batchRunning,
                    onFreeze = onBatchFreezeClick,
                    onEnable = onBatchEnableClick,
                    onExport = onBatchExportClick,
                    onUninstall = onBatchUninstallClick,
                    bottomPadding = bottomPadding,
                )
            }
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.loading,
            onRefresh = onRefreshClick,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = AppDimens.ScreenPadding,
                    top = 8.dp,
                    end = AppDimens.ScreenPadding,
                    bottom = AppDimens.ScreenPadding + bottomPadding + 76.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!connected) {
                    item(key = "active-banner") {
                        ActiveDeviceBanner(
                            activeDevice = uiState.activeDevice,
                            sessionKind = uiState.sessionKind,
                            onConnectClick = onGoConnectClick,
                        )
                    }
                }

                item(key = "search-and-filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = uiState.query,
                            onValueChange = onQueryChanged,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.apps_search_label)) },
                            leadingIcon = {
                                Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                            },
                            trailingIcon = if (uiState.query.isNotEmpty()) {
                                {
                                    IconButton(onClick = { onQueryChanged("") }) {
                                        Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(AppDimens.PillRadius),
                        )

                        AppFilterRow(
                            selected = uiState.filter,
                            apps = uiState.apps,
                            onFilterChanged = onFilterChanged,
                        )

                        if (uiState.operationStatus !is OperationStatus.Idle) {
                            OperationStatusMessage(
                                status = uiState.operationStatus,
                                showProgress = uiState.batchRunning,
                            )
                        }
                    }
                }

                if (!uiState.loading && filteredApps.isEmpty()) {
                    item(key = "empty") {
                        SectionCard {
                            EmptyState(
                                title = stringResource(R.string.apps_empty_title),
                                message = stringResource(R.string.apps_empty_message),
                                icon = AppIcons.Apps,
                            )
                        }
                    }
                } else {
                    items(
                        items = filteredApps,
                        key = { it.packageName },
                    ) { app ->
                        val isSelected = app.packageName in uiState.selectedPackages
                        AppItemCard(
                            app = app,
                            selected = isSelected,
                            selectionMode = uiState.selectionMode,
                            iconRevision = uiState.iconRevision,
                            loadIcon = loadIcon,
                            onClick = {
                                if (uiState.selectionMode) {
                                    onToggleSelection(app.packageName)
                                } else {
                                    detailApp = app
                                }
                            },
                            onLongClick = { onToggleSelection(app.packageName) },
                            onQuickLaunch = { onLaunchClick(app.packageName) },
                        )
                    }
                }
            }
        }
    }

    detailApp?.let { selected ->
        AppDetailSheet(
            app = selected,
            iconRevision = uiState.iconRevision,
            loadIcon = loadIcon,
            onDismiss = { detailApp = null },
            onCopyPackage = {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("package", selected.packageName))
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = String.format(copiedTemplate, selected.packageName),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onLaunch = {
                detailApp = null
                onLaunchClick(selected.packageName)
            },
            onStop = {
                detailApp = null
                onStopClick(selected.packageName)
            },
            onToggleEnabled = {
                detailApp = null
                onSetEnabledClick(selected, !selected.enabled)
            },
            onExport = {
                detailApp = null
                onExportClick(selected.packageName)
            },
            onUninstall = {
                detailApp = null
                onUninstallClick(selected.packageName)
            },
        )
    }

    PendingActionDialog(
        pendingAction = uiState.pendingAction,
        onDismiss = onCancelPendingAction,
        onConfirm = onConfirmPendingAction,
    )
}

@Composable
internal fun AppFilterRow(
    selected: AppFilter,
    apps: List<AppInfo>,
    onFilterChanged: (AppFilter) -> Unit,
) {
    val userCount = apps.count { !it.isSystem }
    val systemCount = apps.count { it.isSystem }
    val frozenCount = apps.count { !it.enabled }
    val counts = mapOf(
        AppFilter.All to apps.size,
        AppFilter.User to userCount,
        AppFilter.System to systemCount,
        AppFilter.Frozen to frozenCount,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppFilter.entries.forEach { filter ->
            FilterChip(
                selected = selected == filter,
                onClick = { onFilterChanged(filter) },
                label = {
                    Text("${stringResource(filter.labelRes)} (${counts[filter] ?: 0})")
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppItemCard(
    app: AppInfo,
    selected: Boolean,
    selectionMode: Boolean,
    iconRevision: Long,
    loadIcon: suspend (String) -> Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onQuickLaunch: () -> Unit,
) {
    val semantic = AppTheme.semanticColors
    val icon by produceState<Bitmap?>(null, app.packageName, loadIcon, iconRevision) {
        value = loadIcon(app.packageName)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.CardRadius))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(AppDimens.CardRadius),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() },
                )
            }

            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainer,
                        RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = icon
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                } else {
                    Icon(
                        imageVector = AppIcons.Apps,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    val (badgeBg, badgeFg) = when {
                        !app.enabled -> semantic.warningContainer to semantic.onWarningContainer
                        app.isSystem -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    TagPill(
                        text = stringResource(app.statusLabelRes),
                        containerColor = badgeBg,
                        contentColor = badgeFg,
                    )
                }
                Text(
                    text = app.packageName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!selectionMode && app.enabled) {
                IconButton(
                    onClick = onQuickLaunch,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Play,
                        contentDescription = stringResource(R.string.action_launch),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchActionBar(
    enabled: Boolean,
    onFreeze: () -> Unit,
    onEnable: () -> Unit,
    onExport: () -> Unit,
    onUninstall: () -> Unit,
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = onFreeze,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.action_freeze), maxLines = 1)
            }
            FilledTonalButton(
                onClick = onEnable,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.action_enable), maxLines = 1)
            }
            FilledTonalButton(
                onClick = onExport,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.action_export), maxLines = 1)
            }
            Button(
                onClick = onUninstall,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.action_uninstall), maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppDetailSheet(
    app: AppInfo,
    iconRevision: Long,
    loadIcon: suspend (String) -> Bitmap?,
    onDismiss: () -> Unit,
    onCopyPackage: () -> Unit,
    onLaunch: () -> Unit,
    onStop: () -> Unit,
    onToggleEnabled: () -> Unit,
    onExport: () -> Unit,
    onUninstall: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val icon by produceState<Bitmap?>(null, app.packageName, loadIcon, iconRevision) {
        value = loadIcon(app.packageName)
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = icon
                    if (bmp != null) {
                        Image(bmp.asImageBitmap(), null, Modifier.size(44.dp))
                    } else {
                        Icon(AppIcons.Apps, null, Modifier.size(26.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        IconButton(onClick = onCopyPackage, modifier = Modifier.size(28.dp)) {
                            Icon(
                                AppIcons.Copy,
                                contentDescription = stringResource(R.string.apps_copy_package),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onLaunch,
                    enabled = app.enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(AppIcons.Play, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_launch))
                }
                FilledTonalButton(
                    onClick = onStop,
                    enabled = app.enabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(AppIcons.Stop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_stop))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onToggleEnabled,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(AppIcons.Freeze, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(if (app.enabled) R.string.action_freeze else R.string.action_enable))
                }
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(AppIcons.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_export))
                }
            }

            OutlinedButton(
                onClick = onUninstall,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            ) {
                Icon(AppIcons.Delete, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_uninstall))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstallHubSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onPickLocalApk: () -> Unit,
    onLocalAppsClick: () -> Unit,
    onOnlineDownloadClick: () -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.apps_install_menu_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            InstallEntryTile(
                icon = AppIcons.Install,
                title = stringResource(R.string.action_install_apk),
                description = stringResource(R.string.apps_install_from_apk_desc),
                onClick = onPickLocalApk,
            )
            InstallEntryTile(
                icon = AppIcons.DeviceApps,
                title = stringResource(R.string.nav_local_apps),
                description = stringResource(R.string.apps_install_from_local_desc),
                onClick = onLocalAppsClick,
            )
            InstallEntryTile(
                icon = AppIcons.Download,
                title = stringResource(R.string.action_download_online),
                description = stringResource(R.string.apps_install_from_url_desc),
                onClick = onOnlineDownloadClick,
            )
        }
    }
}

@Composable
private fun InstallEntryTile(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(AppDimens.ControlRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(AppIcons.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PendingActionDialog(
    pendingAction: AppPendingAction?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (pendingAction == null) return

    val (title, message, confirmLabel, destructive) = when (pendingAction) {
        is AppPendingAction.Uninstall -> Quad(
            stringResource(R.string.apps_confirm_uninstall_title),
            stringResource(R.string.apps_uninstall_message_format, pendingAction.packageName),
            stringResource(R.string.action_uninstall),
            true,
        )
        is AppPendingAction.SetEnabled -> Quad(
            stringResource(
                if (pendingAction.enabled) R.string.apps_confirm_enable_title else R.string.apps_confirm_freeze_title,
            ),
            when {
                pendingAction.enabled -> stringResource(R.string.apps_enable_message_format, pendingAction.packageName)
                pendingAction.isSystem -> stringResource(R.string.apps_freeze_system_warning)
                else -> stringResource(R.string.apps_freeze_message_format, pendingAction.packageName)
            },
            stringResource(if (pendingAction.enabled) R.string.action_enable else R.string.action_freeze),
            !pendingAction.enabled,
        )
        is AppPendingAction.BatchUninstall -> Quad(
            stringResource(R.string.apps_batch_uninstall_confirm_title, pendingAction.packages.size),
            stringResource(R.string.apps_batch_uninstall_confirm_msg),
            stringResource(R.string.action_uninstall),
            true,
        )
        is AppPendingAction.BatchSetEnabled -> Quad(
            stringResource(
                if (pendingAction.enabled) R.string.apps_batch_enable_confirm_title
                else R.string.apps_batch_freeze_confirm_title,
                pendingAction.packages.size,
            ),
            if (!pendingAction.enabled && pendingAction.hasSystem) {
                stringResource(R.string.apps_freeze_system_warning)
            } else {
                pendingAction.packages.take(5).joinToString("\n") +
                    if (pendingAction.packages.size > 5) "\n…" else ""
            },
            stringResource(if (pendingAction.enabled) R.string.action_enable else R.string.action_freeze),
            !pendingAction.enabled,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
            ) {
                Text(confirmLabel)
            }
        },
    )
}

private data class Quad(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val destructive: Boolean,
)

private val AppInfo.statusLabelRes: Int
    get() = when {
        !enabled && isSystem -> R.string.app_status_system_frozen
        !enabled -> R.string.app_status_frozen
        isSystem -> R.string.app_status_system
        else -> R.string.app_status_user
    }

@Preview(name = "应用中心", showBackground = true, widthDp = 390)
@Composable
private fun AppsContentPreview() {
    AdbManagerTheme {
        AppsContent(
            uiState = AppsUiState(
                activeDevice = AdbDevice(
                    id = "192.168.1.86:5555",
                    name = "Android TV",
                    host = "192.168.1.86",
                    port = 5555,
                    connectionState = ConnectionState.Connected,
                ),
                sessionKind = AdbSessionKind.Wifi,
                apps = listOf(
                    AppInfo("com.android.tv.settings", "系统设置", isSystem = true, enabled = true),
                    AppInfo("com.example.player", "极速播放器", isSystem = false, enabled = true),
                    AppInfo("com.bloat.adservice", "推广服务", isSystem = true, enabled = false),
                ),
                operationStatus = OperationStatus.Success("已读取 3 个应用"),
            ),
            onQueryChanged = {},
            onFilterChanged = {},
            onRefreshClick = {},
            loadIcon = { null },
            onLaunchClick = {},
            onStopClick = {},
            onSetEnabledClick = { _, _ -> },
            onExportClick = {},
            onUninstallClick = {},
            onCancelPendingAction = {},
            onConfirmPendingAction = {},
        )
    }
}
