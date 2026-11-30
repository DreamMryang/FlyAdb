package com.dreammryang.androidutils.flyadb.ui.device

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.DeviceInfo
import com.dreammryang.androidutils.flyadb.core.model.FastbootDeviceSummary
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.model.RebootMode
import com.dreammryang.androidutils.flyadb.ui.components.ActiveDeviceBanner
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.install.InstallApkSheet
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import kotlinx.coroutines.launch

@Composable
fun DeviceScreen(
    bottomPadding: Dp = 0.dp,
    onGoConnectClick: () -> Unit = {},
    onAppsClick: () -> Unit = {},
    onLocalAppsClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onFilesClick: () -> Unit = {},
    onScreenshotClick: () -> Unit = {},
    onShellClick: () -> Unit = {},
    onRemoteClick: () -> Unit = {},
    onMirrorClick: () -> Unit = {},
    onLogsClick: () -> Unit = {},
    viewModel: DeviceViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var fastbootPanel by rememberSaveable { mutableStateOf<FastbootPanel?>(null) }
    var showInstallSheet by rememberSaveable { mutableStateOf(false) }

    DeviceContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onGoConnectClick = onGoConnectClick,
        onAppsClick = onAppsClick,
        onInstallClick = { showInstallSheet = true },
        onLocalAppsClick = onLocalAppsClick,
        onDownloadClick = onDownloadClick,
        onFilesClick = onFilesClick,
        onScreenshotClick = onScreenshotClick,
        onShellClick = onShellClick,
        onRemoteClick = onRemoteClick,
        onMirrorClick = onMirrorClick,
        onLogsClick = onLogsClick,
        onRefreshClick = viewModel::refreshDeviceInfo,
        onReboot = viewModel::reboot,
        onFastbootAction = { fastbootPanel = it },
    )

    FastbootActions(
        panel = fastbootPanel,
        currentSlot = uiState.fastbootSummary?.values?.get("current-slot"),
        onClosed = { fastbootPanel = null },
        onRefresh = viewModel::refreshDeviceInfo,
    )

    InstallApkSheet(
        visible = showInstallSheet,
        onDismiss = { showInstallSheet = false },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviceContent(
    bottomPadding: Dp = 0.dp,
    uiState: DeviceUiState,
    onGoConnectClick: () -> Unit = {},
    onAppsClick: () -> Unit = {},
    onInstallClick: () -> Unit = {},
    onLocalAppsClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onFilesClick: () -> Unit = {},
    onScreenshotClick: () -> Unit = {},
    onShellClick: () -> Unit = {},
    onRemoteClick: () -> Unit = {},
    onMirrorClick: () -> Unit = {},
    onLogsClick: () -> Unit = {},
    onRefreshClick: () -> Unit = {},
    onReboot: (RebootMode) -> Unit = {},
    onFastbootAction: (FastbootPanel) -> Unit = {},
) {
    var showAllSpecs by rememberSaveable { mutableStateOf(false) }
    var rebootMenuExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val copiedTemplate = stringResource(R.string.workbench_copied_value)

    LaunchedEffect(uiState.connectionState) {
        if (uiState.connectionState != ConnectionState.Connected) {
            showAllSpecs = false
        }
    }

    fun copySpec(label: String, value: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        scope.launch {
            snackbarHostState.showSnackbar(
                message = String.format(copiedTemplate, label),
                duration = SnackbarDuration.Short,
            )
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
                    Text(
                        text = stringResource(R.string.nav_workbench),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    if (uiState.connectionState == ConnectionState.Connected) {
                        IconButton(
                            onClick = onRefreshClick,
                            enabled = !uiState.refreshing,
                        ) {
                            if (uiState.refreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = AppIcons.Refresh,
                                    contentDescription = stringResource(R.string.device_refresh_info_desc),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = AppDimens.ScreenPadding,
                top = 8.dp,
                end = AppDimens.ScreenPadding,
                bottom = AppDimens.ScreenPadding + bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(AppDimens.SectionGap),
        ) {
            item(key = "active-banner") {
                ActiveDeviceBanner(
                    activeDevice = uiState.activeDevice,
                    sessionKind = uiState.sessionKind,
                    onConnectClick = onGoConnectClick,
                )
            }

            if (uiState.rebootStatus != OperationStatus.Idle) {
                item(key = "reboot-status") {
                    OperationStatusMessage(status = uiState.rebootStatus, showProgress = false)
                }
            }

            if (uiState.connectionState == ConnectionState.Connected) {
                item(key = "specs-grid") {
                    HardwareSpecSummaryCard(
                        uiState = uiState,
                        onCopy = ::copySpec,
                        onViewAllClick = { showAllSpecs = true },
                    )
                }
            }

            if (uiState.sessionKind == AdbSessionKind.UsbFastboot) {
                item(key = "fb-images") {
                    SectionCard {
                        SectionHeader(title = stringResource(R.string.fb_images))
                        ActionGrid(
                            actions = listOf(
                                QuickActionSpec(stringResource(R.string.fb_flash), AppIcons.Flash) {
                                    onFastbootAction(FastbootPanel.Flash)
                                },
                                QuickActionSpec(stringResource(R.string.fb_boot), AppIcons.Power) {
                                    onFastbootAction(FastbootPanel.Boot)
                                },
                                QuickActionSpec(stringResource(R.string.fb_archive), AppIcons.Folder) {
                                    onFastbootAction(FastbootPanel.Archive)
                                },
                            ),
                            columns = 3,
                        )
                    }
                }
                item(key = "fb-device") {
                    SectionCard {
                        SectionHeader(title = stringResource(R.string.fb_device))
                        ActionGrid(
                            actions = listOf(
                                QuickActionSpec(stringResource(R.string.fb_slot), AppIcons.Workbench) {
                                    onFastbootAction(FastbootPanel.Slot)
                                    onRefreshClick()
                                },
                                QuickActionSpec(stringResource(R.string.fastboot_console_title), AppIcons.Terminal, onShellClick),
                            ),
                            columns = 2,
                        )
                    }
                }
            } else {
                item(key = "group-control") {
                    SectionCard {
                        SectionHeader(title = stringResource(R.string.workbench_group_control))
                        ActionGrid(
                            actions = listOf(
                                QuickActionSpec(stringResource(R.string.action_mirror), AppIcons.Mirror, onMirrorClick),
                                QuickActionSpec(stringResource(R.string.action_remote), AppIcons.Remote, onRemoteClick),
                                QuickActionSpec(stringResource(R.string.nav_screenshot), AppIcons.Screenshot, onScreenshotClick),
                            ),
                            columns = 3,
                        )
                    }
                }

                item(key = "group-system") {
                    SectionCard {
                        SectionHeader(title = stringResource(R.string.workbench_group_system))
                        ActionGrid(
                            actions = listOf(
                                QuickActionSpec(stringResource(R.string.action_file_manage), AppIcons.Folder, onFilesClick),
                                QuickActionSpec(stringResource(R.string.nav_shell), AppIcons.Terminal, onShellClick),
                                QuickActionSpec(stringResource(R.string.action_system_log), AppIcons.Logs, onLogsClick),
                            ),
                            columns = 3,
                        )
                    }
                }

                item(key = "group-apps") {
                    SectionCard {
                        SectionHeader(title = stringResource(R.string.action_apps))
                        ActionGrid(
                            actions = listOf(
                                QuickActionSpec(stringResource(R.string.action_apps), AppIcons.Apps, onAppsClick),
                                QuickActionSpec(stringResource(R.string.action_install_apk), AppIcons.Install, onInstallClick),
                                QuickActionSpec(stringResource(R.string.nav_local_apps), AppIcons.DeviceApps, onLocalAppsClick),
                                QuickActionSpec(stringResource(R.string.action_download_online), AppIcons.Download, onDownloadClick),
                            ),
                            columns = 2,
                        )
                    }
                }
            }

            if (!showAllSpecs && uiState.refreshStatus is OperationStatus.Failed) {
                item(key = "refresh-err") {
                    OperationStatusMessage(status = uiState.refreshStatus, showProgress = false)
                }
            }
        }
    }

    DeviceInfoSheet(
        visible = showAllSpecs && uiState.connectionState == ConnectionState.Connected,
        uiState = uiState,
        onCopy = ::copySpec,
        onDismiss = { showAllSpecs = false },
    )
}

@Composable
private fun HardwareSpecSummaryCard(
    uiState: DeviceUiState,
    onCopy: (String, String) -> Unit,
    onViewAllClick: () -> Unit,
) {
    val unavailable = stringResource(R.string.fastboot_not_provided)
    val pairs: List<Pair<String, String>> = if (uiState.sessionKind == AdbSessionKind.UsbFastboot) {
        val labels = listOf(
            R.string.fastboot_product,
            R.string.fastboot_serial,
            R.string.fastboot_slot,
            R.string.fastboot_mode,
        )
        val keys = listOf("product", "serialno", "current-slot", "is-userspace")
        keys.zip(labels).map { (key, labelRes) ->
            val raw = uiState.fastbootSummary?.values?.get(key)
            val display = if (key == "is-userspace") {
                when (raw) {
                    "yes" -> "fastbootd"
                    "no" -> "Bootloader"
                    else -> unavailable
                }
            } else {
                raw ?: unavailable
            }
            stringResource(labelRes) to display
        }
    } else {
        listOf(
            stringResource(R.string.device_info_model) to "${uiState.info.brand} ${uiState.info.model}".trim(),
            stringResource(R.string.device_info_android_version) to "Android ${uiState.info.androidVersion} (API ${uiState.info.sdk})",
            stringResource(R.string.device_info_resolution) to uiState.info.resolution,
            stringResource(R.string.device_info_battery) to uiState.info.battery,
        )
    }

    SectionCard(verticalSpacing = 10.dp) {
        SectionHeader(
            title = stringResource(R.string.section_system_info),
            trailing = {
                TextButton(onClick = onViewAllClick) {
                    Text(stringResource(R.string.workbench_view_all_specs))
                }
            },
        )
        pairs.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { (label, value) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(AppDimens.ControlRadius))
                            .clickable { onCopy(label, value) },
                        shape = RoundedCornerShape(AppDimens.ControlRadius),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (row.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceInfoSheet(
    visible: Boolean,
    uiState: DeviceUiState,
    onCopy: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val unavailable = stringResource(R.string.fastboot_not_provided)

    val rows: List<Pair<String, String>> = if (uiState.sessionKind == AdbSessionKind.UsbFastboot) {
        val labels = listOf(
            R.string.fastboot_product,
            R.string.fastboot_serial,
            R.string.fastboot_bootloader_version,
            R.string.fastboot_slot,
            R.string.fastboot_mode,
        )
        FastbootDeviceSummary.Variables.zip(labels).map { (key, labelRes) ->
            val raw = uiState.fastbootSummary?.values?.get(key)
            val value = if (key == "is-userspace") {
                when (raw) {
                    "yes" -> "fastbootd"
                    "no" -> "Bootloader"
                    else -> unavailable
                }
            } else {
                raw ?: unavailable
            }
            stringResource(labelRes) to value
        }
    } else {
        listOf(
            stringResource(R.string.device_info_brand) to uiState.info.brand,
            stringResource(R.string.device_info_manufacturer) to uiState.info.manufacturer,
            stringResource(R.string.device_info_model) to uiState.info.model,
            stringResource(R.string.device_info_device) to uiState.info.device,
            stringResource(R.string.device_info_android_version) to uiState.info.androidVersion,
            "SDK" to uiState.info.sdk,
            "ABI" to uiState.info.abi,
            stringResource(R.string.device_info_build) to uiState.info.buildId,
            stringResource(R.string.device_info_security_patch) to uiState.info.securityPatch,
            stringResource(R.string.device_info_resolution) to uiState.info.resolution,
            stringResource(R.string.device_info_battery) to uiState.info.battery,
        )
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
            Text(
                text = stringResource(R.string.section_system_info),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            OperationStatusMessage(uiState.refreshStatus, showProgress = false)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                rows.forEachIndexed { index, (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onCopy(label, value) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(0.42f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = value,
                            modifier = Modifier.weight(0.58f),
                            textAlign = TextAlign.End,
                            fontWeight = FontWeight.Medium,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (index < rows.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }

            FilledTonalButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        }
    }
}

@Composable
private fun ActionGrid(actions: List<QuickActionSpec>, columns: Int = 2) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        actions.chunked(columns).forEach { rowActions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowActions.forEach { action ->
                    ToolActionCard(
                        title = action.label,
                        icon = action.icon,
                        onClick = action.onClick,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - rowActions.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ToolActionCard(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 84.dp),
        shape = RoundedCornerShape(AppDimens.ControlRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(11.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class QuickActionSpec(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Preview(name = "工作台 - 已连接", showBackground = true, widthDp = 390)
@Composable
private fun DeviceContentConnectedPreview() {
    AdbManagerTheme {
        DeviceContent(
            uiState = DeviceUiState(
                activeDevice = AdbDevice(
                    id = "192.168.1.86:5555",
                    name = "Android TV",
                    alias = "客厅电视",
                    host = "192.168.1.86",
                    port = 5555,
                    connectionState = ConnectionState.Connected,
                ),
                deviceName = "客厅电视",
                connectionState = ConnectionState.Connected,
                sessionKind = AdbSessionKind.Wifi,
                info = DeviceInfo(
                    brand = "Google",
                    model = "Android TV",
                    androidVersion = "14",
                    sdk = "34",
                    abi = "arm64-v8a",
                    resolution = "3840 x 2160",
                    battery = "100%",
                ),
            ),
        )
    }
}
