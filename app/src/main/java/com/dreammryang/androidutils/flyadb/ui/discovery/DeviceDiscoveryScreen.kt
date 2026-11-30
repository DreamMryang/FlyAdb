package com.dreammryang.androidutils.flyadb.ui.discovery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsEndpoint
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsServiceType
import com.dreammryang.androidutils.flyadb.core.discovery.AdbProbeState
import com.dreammryang.androidutils.flyadb.core.discovery.AdbScanResult
import com.dreammryang.androidutils.flyadb.core.discovery.ScanRangeParser
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.core.validation.NetworkInputValidator
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.AppTheme

@Composable
fun DeviceDiscoveryScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    onUseEndpoint: (String, Int) -> Unit,
    onPairEndpoint: (String, Int) -> Unit,
    viewModel: DeviceDiscoveryViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(viewModel) {
        viewModel.startDiscovery()
        onDispose {
            viewModel.stopDiscovery()
        }
    }

    DeviceDiscoveryContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onRefreshNetworkClick = viewModel::refreshNetwork,
        onDefaultPortChanged = viewModel::onDefaultPortChanged,
        onScanRangesChanged = viewModel::onScanRangesChanged,
        onStartScanClick = viewModel::startScan,
        onStopScanClick = viewModel::stopScan,
        onUseEndpoint = onUseEndpoint,
        onPairEndpoint = onPairEndpoint,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceDiscoveryContent(
    bottomPadding: Dp = 0.dp,
    uiState: DeviceDiscoveryUiState,
    onBackClick: () -> Unit,
    onRefreshNetworkClick: () -> Unit,
    onDefaultPortChanged: (String) -> Unit = {},
    onScanRangesChanged: (String) -> Unit = {},
    onStartScanClick: () -> Unit,
    onStopScanClick: () -> Unit,
    onUseEndpoint: (String, Int) -> Unit,
    onPairEndpoint: (String, Int) -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.discovery_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshNetworkClick, enabled = !uiState.scanning) {
                        Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.discovery_refresh_network_desc))
                    }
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
            item(key = "mdns-card") {
                SectionCard {
                    SectionHeader(title = stringResource(R.string.discovery_auto_discovery_title))
                    MdnsDiscoveryStatus(
                        running = uiState.mdnsRunning,
                        endpoints = uiState.mdnsEndpoints,
                        error = uiState.mdnsError,
                    )
                    uiState.mdnsEndpoints.forEach { endpoint ->
                        MdnsEndpointRow(
                            endpoint = endpoint,
                            onUseEndpoint = onUseEndpoint,
                            onPairEndpoint = onPairEndpoint,
                        )
                    }
                }
            }

            item(key = "scan-controls") {
                ScanControlCard(
                    uiState = uiState,
                    onDefaultPortChanged = onDefaultPortChanged,
                    onScanRangesChanged = onScanRangesChanged,
                    onStartScanClick = onStartScanClick,
                    onStopScanClick = onStopScanClick,
                )
            }

            item(key = "scan-results-header") {
                SectionHeader(
                    title = stringResource(R.string.discovery_results_title),
                    description = if (uiState.results.isNotEmpty()) {
                        stringResource(R.string.apps_list_desc_format, uiState.results.size)
                    } else {
                        null
                    },
                )
            }

            if (uiState.results.isEmpty()) {
                item(key = "scan-empty") {
                    SectionCard {
                        EmptyState(
                            title = stringResource(
                                if (uiState.scanning) R.string.discovery_searching else R.string.discovery_no_results,
                            ),
                            icon = AppIcons.Radar,
                        )
                    }
                }
            } else {
                items(uiState.results, key = { it.endpoint }) { result ->
                    ScanResultRow(result = result, onUseEndpoint = onUseEndpoint)
                }
            }
        }
    }
}

@Composable
private fun MdnsDiscoveryStatus(
    running: Boolean,
    endpoints: List<AdbMdnsEndpoint>,
    error: String?,
) {
    when {
        error != null -> Text(
            text = stringResource(R.string.discovery_mdns_error_suffix_format, error),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
        endpoints.isNotEmpty() -> Text(
            text = stringResource(R.string.discovery_mdns_found_format, endpoints.size),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        running -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                text = stringResource(R.string.discovery_mdns_running),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        else -> Text(
            text = stringResource(R.string.discovery_mdns_none_found),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun MdnsEndpointRow(
    endpoint: AdbMdnsEndpoint,
    onUseEndpoint: (String, Int) -> Unit,
    onPairEndpoint: (String, Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(AppDimens.ControlRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = endpoint.type.icon(),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = endpoint.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${stringResource(endpoint.type.labelRes)} · ${endpoint.endpoint}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            FilledTonalButton(
                onClick = {
                    if (endpoint.type == AdbMdnsServiceType.Pairing) {
                        onPairEndpoint(endpoint.host, endpoint.port)
                    } else {
                        onUseEndpoint(endpoint.host, endpoint.port)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(endpoint.type.actionLabelRes))
            }
        }
    }
}

private fun AdbMdnsServiceType.icon(): ImageVector {
    return when (this) {
        AdbMdnsServiceType.Pairing -> AppIcons.Wifi
        AdbMdnsServiceType.Connect -> AppIcons.Connect
        AdbMdnsServiceType.Legacy -> AppIcons.Connect
    }
}

@Composable
internal fun ScanControlCard(
    uiState: DeviceDiscoveryUiState,
    onDefaultPortChanged: (String) -> Unit = {},
    onScanRangesChanged: (String) -> Unit = {},
    onStartScanClick: () -> Unit,
    onStopScanClick: () -> Unit,
) {
    val context = LocalContext.current
    val portError = if (uiState.defaultPort.isBlank()) {
        stringResource(R.string.discovery_port_required)
    } else {
        NetworkInputValidator.portError(uiState.defaultPort)?.resolve(context)
    }
    val scanRangesError = ScanRangeParser.validationError(uiState.scanRanges)?.resolve(context)

    SectionCard {
        SectionHeader(
            title = stringResource(R.string.discovery_scan_range_title),
            description = scanRangeDescription(uiState),
        )
        OutlinedTextField(
            value = uiState.defaultPort,
            onValueChange = onDefaultPortChanged,
            enabled = !uiState.scanning,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.settings_default_port_title)) },
            placeholder = { Text("5555") },
            isError = portError != null,
            supportingText = portError?.let { err -> { Text(err) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = RoundedCornerShape(AppDimens.ControlRadius),
        )
        OutlinedTextField(
            value = uiState.scanRanges,
            onValueChange = onScanRangesChanged,
            enabled = !uiState.scanning,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.settings_scan_ranges_title)) },
            placeholder = { Text(stringResource(R.string.settings_scan_ranges_placeholder)) },
            isError = scanRangesError != null,
            supportingText = scanRangesError?.let { err -> { Text(err) } },
            minLines = 1,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            shape = RoundedCornerShape(AppDimens.ControlRadius),
        )
        if (uiState.scanning) {
            LinearProgressIndicator(
                progress = {
                    if (uiState.totalCount == 0) 0f
                    else (uiState.scannedCount.toFloat() / uiState.totalCount).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    R.string.discovery_scan_progress_format,
                    uiState.scannedCount,
                    uiState.totalCount,
                    uiState.results.size,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        OperationStatusMessage(status = uiState.status, showProgress = false)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onStartScanClick,
                enabled = uiState.network != null && !uiState.scanning && portError == null && scanRangesError == null,
                modifier = Modifier.weight(1f),
            ) {
                Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_start_scan))
            }
            OutlinedButton(
                onClick = onStopScanClick,
                enabled = uiState.scanning,
                modifier = Modifier.weight(1f),
            ) {
                Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_cancel))
            }
        }
    }
}

@Composable
internal fun ScanResultRow(
    result: AdbScanResult,
    onUseEndpoint: (String, Int) -> Unit,
) {
    val semantic = AppTheme.semanticColors
    val (badgeBg, badgeFg) = when (result.state) {
        AdbProbeState.AdbAvailable -> semantic.successContainer to semantic.onSuccessContainer
        AdbProbeState.AdbUnauthorized -> semantic.warningContainer to semantic.onWarningContainer
        AdbProbeState.AdbSecure -> semantic.infoContainer to semantic.onInfoContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.CardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AppIcons.Device,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = result.endpoint,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TagPill(
                        text = stringResource(result.state.labelRes),
                        containerColor = badgeBg,
                        contentColor = badgeFg,
                    )
                    Text(
                        text = "${result.latencyMs} ms",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            FilledTonalButton(onClick = { onUseEndpoint(result.host, result.port) }) {
                Text(stringResource(R.string.action_connect))
            }
        }
    }
}

@Composable
private fun scanRangeDescription(uiState: DeviceDiscoveryUiState): String {
    if (uiState.networks.isEmpty()) return stringResource(R.string.discovery_connect_wifi_first)
    val portLabel = uiState.ports.takeIf { it.isNotEmpty() }?.joinToString(" / ") ?: "--"
    return stringResource(
        R.string.discovery_scan_range_format,
        uiState.networks.joinToString(", ") { it.subnetLabel },
        portLabel,
    )
}

@Preview(name = "局域网扫描", showBackground = true, widthDp = 390)
@Composable
private fun DeviceDiscoveryContentPreview() {
    AdbManagerTheme {
        DeviceDiscoveryContent(
            uiState = DeviceDiscoveryUiState(
                networks = listOf(
                    requireNotNull(
                        ScanRangeParser.subnetForLocalAddress(
                            "10.71.180.42",
                            sourceLabelRes = R.string.discovery_source_current_network,
                        ),
                    ),
                ),
                scanning = true,
                scannedCount = 88,
                totalCount = 253,
                results = listOf(
                    AdbScanResult("192.168.1.86", 5555, AdbProbeState.AdbUnauthorized, 32),
                    AdbScanResult("192.168.1.98", 5555, AdbProbeState.AdbAvailable, 18),
                ),
                status = OperationStatus.Running("正在扫描 192.168.1.0/24"),
            ),
            onBackClick = {},
            onRefreshNetworkClick = {},
            onStartScanClick = {},
            onStopScanClick = {},
            onUseEndpoint = { _, _ -> },
            onPairEndpoint = { _, _ -> },
        )
    }
}
