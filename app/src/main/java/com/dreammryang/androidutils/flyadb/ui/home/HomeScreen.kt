package com.dreammryang.androidutils.flyadb.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.adb.AdbSessionKind
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.AdbLinkKind
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import com.dreammryang.androidutils.flyadb.core.model.DeviceInfo
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.model.RebootMode
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgAttachment
import com.dreammryang.androidutils.flyadb.core.usb.UsbOtgMode
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.AppStatusBadge
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.Success
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    bottomPadding: Dp = 0.dp,
    onPairingClick: () -> Unit = {},
    onDiscoveryClick: () -> Unit = {},
    onOpenWorkbenchClick: () -> Unit = {},
    onShellClick: () -> Unit = {},
    discoveredHost: String = "",
    discoveredPort: String = "",
    onDiscoveredEndpointConsumed: () -> Unit = {},
    viewModel: HomeViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deletedFormat = stringResource(R.string.device_deleted_snackbar)
    val undoLabel = stringResource(R.string.action_undo)

    LaunchedEffect(discoveredHost, discoveredPort) {
        if (discoveredHost.isBlank()) return@LaunchedEffect
        val port = discoveredPort.toIntOrNull()
        if (port != null) {
            viewModel.onDiscoveredEndpointSelected(discoveredHost, port)
        } else {
            viewModel.onPairedHostPrepared(discoveredHost)
        }
        onDiscoveredEndpointConsumed()
    }

    HomeContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onPairingClick = onPairingClick,
        onDiscoveryClick = onDiscoveryClick,
        onOpenWorkbenchClick = onOpenWorkbenchClick,
        onShellClick = onShellClick,
        onEndpointChanged = viewModel::onEndpointChanged,
        onConnectClick = viewModel::onConnectClicked,
        onDisconnectClick = viewModel::onDisconnectClicked,
        onRebootActiveDevice = viewModel::onRebootActiveDevice,
        onRefreshUsbClick = viewModel::refreshUsbDevices,
        onUsbConnectClick = viewModel::onUsbConnectClicked,
        onRecentDeviceClick = viewModel::onRecentDeviceSelected,
        onRecentDeviceFill = viewModel::onRecentDeviceFillInput,
        onTogglePin = viewModel::onToggleDevicePin,
        onUpdateAlias = viewModel::onUpdateDeviceAlias,
        onRemoveDevice = { device ->
            viewModel.onRemoveRecentDevice(device)
            scope.launch {
                val res = snackbarHostState.showSnackbar(
                    message = String.format(deletedFormat, device.displayName),
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    viewModel.onRestoreRecentDevice(device)
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeContent(
    bottomPadding: Dp = 0.dp,
    uiState: HomeUiState,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onPairingClick: () -> Unit = {},
    onDiscoveryClick: () -> Unit = {},
    onOpenWorkbenchClick: () -> Unit = {},
    onShellClick: () -> Unit = {},
    onEndpointChanged: (String) -> Unit = {},
    onConnectClick: () -> Unit = {},
    onDisconnectClick: () -> Unit = {},
    onRebootActiveDevice: (RebootMode) -> Unit = {},
    onRefreshUsbClick: () -> Unit = {},
    onUsbConnectClick: (String) -> Unit = {},
    onRecentDeviceClick: (AdbDevice) -> Unit = {},
    onRecentDeviceFill: (AdbDevice) -> Unit = {},
    onTogglePin: (AdbDevice) -> Unit = {},
    onUpdateAlias: (String, String) -> Unit = { _, _ -> },
    onRemoveDevice: (AdbDevice) -> Unit = {},
) {
    var editingAliasDevice by remember { mutableStateOf<AdbDevice?>(null) }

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
                        text = stringResource(R.string.home_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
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
            val activeDevice = uiState.activeDevice
            val isConnected = activeDevice != null && uiState.sessionKind != AdbSessionKind.None
            if (isConnected) {
                item(key = "active-hero") {
                    ConnectedHeroCard(
                        device = activeDevice,
                        info = uiState.activeDeviceInfo,
                        sessionKind = uiState.sessionKind,
                        onOpenWorkbenchClick = onOpenWorkbenchClick,
                        onShellClick = onShellClick,
                        onReboot = onRebootActiveDevice,
                        onDisconnectClick = onDisconnectClick,
                    )
                }
            } else {
                item(key = "manual-connect") {
                    ManualConnectCard(
                        endpoint = uiState.endpoint,
                        defaultPort = uiState.defaultPort,
                        endpointError = uiState.endpointError,
                        connectEnabled = uiState.connectEnabled,
                        operationStatus = uiState.operationStatus,
                        onEndpointChanged = onEndpointChanged,
                        onConnectClick = onConnectClick,
                        onPairingClick = onPairingClick,
                        onDiscoveryClick = onDiscoveryClick,
                    )
                }

                item(key = "usb-otg") {
                    UsbOtgConnectCard(
                        attachments = uiState.usbAttachments,
                        connectingDeviceName = uiState.connectingUsbDeviceName,
                        onRefreshClick = onRefreshUsbClick,
                        onConnectClick = onUsbConnectClick,
                    )
                }
            }

            item(key = "recent-header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.home_recent_devices_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (uiState.recentDevices.isNotEmpty()) {
                        TagPill(text = uiState.recentDevices.size.toString())
                    }
                }
            }

            if (uiState.recentDevices.isEmpty()) {
                item(key = "recent-empty") {
                    SectionCard {
                        EmptyState(
                            title = stringResource(R.string.home_no_recent_devices),
                            icon = AppIcons.Device,
                        )
                    }
                }
            } else {
                items(
                    items = uiState.recentDevices,
                    key = { it.id },
                ) { device ->
                    RecentDeviceItem(
                        device = device,
                        showFillInput = !isConnected,
                        onClick = { onRecentDeviceClick(device) },
                        onFillClick = { onRecentDeviceFill(device) },
                        onTogglePin = { onTogglePin(device) },
                        onEditAlias = { editingAliasDevice = device },
                        onRemove = { onRemoveDevice(device) },
                    )
                }
            }
        }
    }

    editingAliasDevice?.let { target ->
        AliasEditorDialog(
            device = target,
            onDismiss = { editingAliasDevice = null },
            onConfirm = { alias ->
                onUpdateAlias(target.id, alias)
                editingAliasDevice = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectedHeroCard(
    device: AdbDevice,
    info: DeviceInfo,
    sessionKind: AdbSessionKind,
    onOpenWorkbenchClick: () -> Unit,
    onShellClick: () -> Unit,
    onReboot: (RebootMode) -> Unit,
    onDisconnectClick: () -> Unit,
) {
    var rebootMenuExpanded by remember { mutableStateOf(false) }
    val unknown = stringResource(R.string.unknown)
    val linkBadge = when {
        sessionKind == AdbSessionKind.UsbFastboot -> "USB Fastboot"
        device.linkKind == AdbLinkKind.UsbOtg -> "USB ADB"
        else -> "${device.host}:${device.port}"
    }

    SectionCard(
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
        verticalSpacing = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppStatusBadge(state = ConnectionState.Connected)
                    TagPill(
                        text = linkBadge,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (device.alias.isNotBlank() && device.name.isNotBlank()) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box {
                IconButton(onClick = { rebootMenuExpanded = true }) {
                    Icon(
                        imageVector = AppIcons.Power,
                        contentDescription = stringResource(R.string.action_power_menu),
                    )
                }
                DropdownMenu(
                    expanded = rebootMenuExpanded,
                    onDismissRequest = { rebootMenuExpanded = false },
                ) {
                    RebootMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(stringResource(mode.label)) },
                            onClick = {
                                rebootMenuExpanded = false
                                onReboot(mode)
                            },
                        )
                    }
                }
            }
        }

        if (sessionKind != AdbSessionKind.UsbFastboot) {
            val specs = buildList {
                if (info.androidVersion != unknown) add("Android ${info.androidVersion}")
                if (info.battery != unknown) add(info.battery)
                if (info.resolution != unknown) add(info.resolution)
                if (info.abi != unknown) add(info.abi)
            }
            if (specs.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    specs.forEach { spec ->
                        TagPill(
                            text = spec,
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (sessionKind == AdbSessionKind.UsbFastboot) {
                FilledTonalButton(
                    onClick = onOpenWorkbenchClick,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Icon(AppIcons.Flash, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.nav_workbench), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = onShellClick,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Icon(AppIcons.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Fastboot", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onDisconnectClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(stringResource(R.string.action_disconnect), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Button(
                    onClick = onShellClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Success,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(stringResource(R.string.nav_shell), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onDisconnectClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                ) {
                    Text(stringResource(R.string.action_disconnect), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ManualConnectCard(
    endpoint: String,
    defaultPort: Int,
    endpointError: String?,
    connectEnabled: Boolean,
    operationStatus: OperationStatus,
    onEndpointChanged: (String) -> Unit,
    onConnectClick: () -> Unit,
    onPairingClick: () -> Unit,
    onDiscoveryClick: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onPairingClick,
                modifier = Modifier.weight(1f),
            ) {
                Icon(AppIcons.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_wireless_pairing), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onDiscoveryClick,
                modifier = Modifier.weight(1f),
            ) {
                Icon(AppIcons.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_discover_devices), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        OutlinedTextField(
            value = endpoint,
            onValueChange = onEndpointChanged,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.home_endpoint_label)) },
            placeholder = { Text("192.168.1.88:$defaultPort") },
            singleLine = true,
            isError = endpointError != null,
            leadingIcon = {
                Icon(AppIcons.Connect, contentDescription = null, modifier = Modifier.size(20.dp))
            },
            trailingIcon = if (endpoint.isNotEmpty()) {
                {
                    IconButton(onClick = { onEndpointChanged("") }) {
                        Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            supportingText = {
                Text(
                    text = endpointError ?: stringResource(R.string.home_endpoint_port_required_hint),
                )
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(
                onGo = {
                    if (connectEnabled) {
                        focusManager.clearFocus()
                        onConnectClick()
                    }
                },
            ),
            shape = RoundedCornerShape(AppDimens.ControlRadius),
        )

        OperationStatusMessage(status = operationStatus)

        Button(
            onClick = {
                focusManager.clearFocus()
                onConnectClick()
            },
            enabled = connectEnabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(AppIcons.Connect, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_connect))
        }
    }
}

@Composable
private fun UsbOtgConnectCard(
    attachments: List<UsbOtgAttachment>,
    connectingDeviceName: String?,
    onRefreshClick: () -> Unit,
    onConnectClick: (String) -> Unit,
) {
    SectionCard {
        SectionHeader(
            title = "USB OTG",
            trailing = {
                IconButton(
                    onClick = onRefreshClick,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = stringResource(R.string.home_refresh_usb_desc),
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )

        if (attachments.isEmpty()) {
            Text(
                text = stringResource(R.string.home_usb_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            attachments.forEach { attachment ->
                val connecting = attachment.deviceName == connectingDeviceName
                val modeLabel = when (attachment.mode) {
                    UsbOtgMode.Adb -> "USB ADB"
                    UsbOtgMode.Fastboot -> "Fastboot"
                }
                Surface(
                    shape = RoundedCornerShape(AppDimens.ControlRadius),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Usb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(
                                    if (attachment.hasPermission) R.string.device_authorized else R.string.device_unauthorized,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        FilledTonalButton(
                            onClick = { onConnectClick(attachment.deviceName) },
                            enabled = !connecting,
                        ) {
                            Text(stringResource(if (connecting) R.string.action_connecting else R.string.action_connect))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentDeviceItem(
    device: AdbDevice,
    showFillInput: Boolean,
    onClick: () -> Unit,
    onFillClick: () -> Unit,
    onTogglePin: () -> Unit,
    onEditAlias: () -> Unit,
    onRemove: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val canDismiss = device.connectionState != ConnectionState.Connected
    val dismissState = rememberSwipeToDismissBoxState()

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = canDismiss,
        onDismiss = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart && canDismiss) {
                onRemove()
            }
        },
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(AppDimens.CardRadius))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = AppIcons.Delete,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AppDimens.CardRadius))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(AppDimens.CardRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(
                1.dp,
                if (device.pinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (device.pinned) AppIcons.Pin else AppIcons.Device,
                    contentDescription = null,
                    tint = if (device.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildString {
                        append("${device.host}:${device.port}")
                        if (device.alias.isNotBlank() && device.name.isNotBlank()) {
                            append(" · ")
                            append(device.name)
                        }
                    }
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                AppStatusBadge(state = device.connectionState)

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = AppIcons.More,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (showFillInput) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.device_fill_input)) },
                                leadingIcon = { Icon(AppIcons.Edit, null, Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onFillClick()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.device_alias_title)) },
                            leadingIcon = { Icon(AppIcons.Edit, null, Modifier.size(18.dp)) },
                            onClick = {
                                menuExpanded = false
                                onEditAlias()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(if (device.pinned) R.string.device_unpin else R.string.device_pin))
                            },
                            leadingIcon = { Icon(AppIcons.Pin, null, Modifier.size(18.dp)) },
                            onClick = {
                                menuExpanded = false
                                onTogglePin()
                            },
                        )
                        if (canDismiss) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.action_delete),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        AppIcons.Delete,
                                        null,
                                        Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRemove()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AliasEditorDialog(
    device: AdbDevice,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by rememberSaveable(device.id) { mutableStateOf(device.alias) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.device_alias_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${device.name} (${device.host}:${device.port})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.device_alias_label)) },
                    singleLine = true,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(draft) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
    )
}

@Preview(name = "首页 - 已连接与最近设备", showBackground = true, widthDp = 390)
@Composable
private fun HomeContentPreview() {
    val active = AdbDevice(
        id = "192.168.1.86:5555",
        name = "Sony BRAVIA",
        alias = "客厅电视",
        host = "192.168.1.86",
        port = 5555,
        connectionState = ConnectionState.Connected,
        pinned = true,
    )
    AdbManagerTheme {
        HomeContent(
            uiState = HomeUiState(
                activeDevice = active,
                activeDeviceInfo = DeviceInfo(
                    brand = "Sony",
                    model = "BRAVIA 4K",
                    androidVersion = "14",
                    resolution = "3840x2160",
                    battery = "100%",
                    abi = "arm64-v8a",
                ),
                sessionKind = AdbSessionKind.Wifi,
                canDisconnect = true,
                recentDevices = listOf(
                    active,
                    AdbDevice(
                        id = "192.168.1.102:5555",
                        name = "Google Pixel 9",
                        host = "192.168.1.102",
                        port = 5555,
                        connectionState = ConnectionState.Disconnected,
                    ),
                ),
            ),
        )
    }
}
