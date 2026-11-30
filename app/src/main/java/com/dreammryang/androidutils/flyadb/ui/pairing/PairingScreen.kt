package com.dreammryang.androidutils.flyadb.ui.pairing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsEndpoint
import com.dreammryang.androidutils.flyadb.core.discovery.AdbMdnsServiceType
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.PinCodeField
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.AppTheme
import kotlinx.coroutines.delay

@Composable
fun PairingScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    onContinueToConnect: (host: String, connectPort: Int?) -> Unit = { _, _ -> },
    onPairedAndConnected: () -> Unit = onBackClick,
    discoveredHost: String = "",
    discoveredPort: String = "",
    onDiscoveredEndpointConsumed: () -> Unit = {},
    viewModel: PairingViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DisposableEffect(viewModel) {
        viewModel.startAutoDiscovery()
        onDispose {
            viewModel.stopAutoDiscovery()
            viewModel.consumePairedAndConnected()
        }
    }

    LaunchedEffect(discoveredHost, discoveredPort) {
        val port = discoveredPort.toIntOrNull()
        if (discoveredHost.isNotBlank() && port != null) {
            viewModel.onDiscoveredEndpointSelected(discoveredHost, port)
            onDiscoveredEndpointConsumed()
        }
    }

    LaunchedEffect(uiState.pairedAndConnected) {
        if (uiState.pairedAndConnected) {
            delay(500)
            viewModel.consumePairedAndConnected()
            onPairedAndConnected()
        }
    }

    PairingContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onIpChanged = viewModel::onIpChanged,
        onPairingPortChanged = viewModel::onPairingPortChanged,
        onPairingCodeChanged = viewModel::onPairingCodeChanged,
        onSelectDiscovered = { ep -> viewModel.onDiscoveredEndpointSelected(ep.host, ep.port) },
        onPairClick = viewModel::onPairClicked,
        onContinueToConnect = { onContinueToConnect(uiState.ip, uiState.connectPort) },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PairingContent(
    bottomPadding: Dp = 0.dp,
    uiState: PairingUiState,
    onBackClick: () -> Unit,
    onIpChanged: (String) -> Unit,
    onPairingPortChanged: (String) -> Unit,
    onPairingCodeChanged: (String) -> Unit,
    onSelectDiscovered: (AdbMdnsEndpoint) -> Unit = {},
    onPairClick: () -> Unit,
    onContinueToConnect: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.action_wireless_pairing),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = stringResource(R.string.action_back),
                        )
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
                .verticalScroll(rememberScrollState())
                .padding(
                    start = AppDimens.ScreenPadding,
                    top = 8.dp,
                    end = AppDimens.ScreenPadding,
                    bottom = AppDimens.ScreenPadding + bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(AppDimens.SectionGap),
        ) {
            AutoDiscoveryCard(
                listening = uiState.mdnsListening,
                endpoints = uiState.discoveredEndpoints,
                onSelect = onSelectDiscovered,
            )

            PairingFormCard(
                uiState = uiState,
                onIpChanged = onIpChanged,
                onPairingPortChanged = onPairingPortChanged,
                onPairingCodeChanged = onPairingCodeChanged,
                onPairClick = {
                    focusManager.clearFocus()
                    onPairClick()
                },
                onContinueToConnect = onContinueToConnect,
            )

            PairingGuideCard()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutoDiscoveryCard(
    listening: Boolean,
    endpoints: List<AdbMdnsEndpoint>,
    onSelect: (AdbMdnsEndpoint) -> Unit,
) {
    val semantic = AppTheme.semanticColors
    if (endpoints.isNotEmpty()) {
        SectionCard(
            containerColor = semantic.infoContainer.copy(alpha = 0.55f),
            borderColor = semantic.info.copy(alpha = 0.35f),
            verticalSpacing = 8.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = AppIcons.Wifi,
                    contentDescription = null,
                    tint = semantic.onInfoContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.pairing_auto_found_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = semantic.onInfoContainer,
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                endpoints.forEach { ep ->
                    AssistChip(
                        onClick = { onSelect(ep) },
                        label = { Text("${ep.name} (${ep.endpoint})") },
                        leadingIcon = {
                            Icon(AppIcons.Connect, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                    )
                }
            }
        }
    } else if (listening) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AppDimens.CardRadius),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
                Text(
                    text = stringResource(R.string.pairing_auto_listening),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PairingFormCard(
    uiState: PairingUiState,
    onIpChanged: (String) -> Unit,
    onPairingPortChanged: (String) -> Unit,
    onPairingCodeChanged: (String) -> Unit,
    onPairClick: () -> Unit,
    onContinueToConnect: () -> Unit,
) {
    SectionCard(verticalSpacing = 14.dp) {
        SectionHeader(title = stringResource(R.string.pairing_info_title))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            OutlinedTextField(
                value = uiState.ip,
                onValueChange = onIpChanged,
                modifier = Modifier.weight(0.62f),
                label = { Text(stringResource(R.string.pairing_ip_label)) },
                placeholder = { Text("192.168.1.88") },
                singleLine = true,
                isError = uiState.ipError != null,
                supportingText = uiState.ipError?.let { err -> { Text(err) } },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
                shape = RoundedCornerShape(AppDimens.ControlRadius),
            )
            OutlinedTextField(
                value = uiState.pairingPort,
                onValueChange = onPairingPortChanged,
                modifier = Modifier.weight(0.38f),
                label = { Text(stringResource(R.string.pairing_port_label)) },
                placeholder = { Text("37829") },
                singleLine = true,
                isError = uiState.portError != null,
                supportingText = uiState.portError?.let { err -> { Text(err) } },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                shape = RoundedCornerShape(AppDimens.ControlRadius),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.pairing_code_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PinCodeField(
                value = uiState.pairingCode,
                onValueChange = onPairingCodeChanged,
                isError = uiState.codeError != null,
                onDone = {
                    if (uiState.pairEnabled) onPairClick()
                },
            )
            uiState.codeError?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        OperationStatusMessage(status = uiState.operationStatus)

        if (uiState.readyToConnect && !uiState.pairedAndConnected) {
            FilledTonalButton(
                onClick = onContinueToConnect,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(AppIcons.Connect, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_go_connect))
            }
        }

        Button(
            onClick = onPairClick,
            enabled = uiState.pairEnabled,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(AppIcons.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_start_pairing))
        }
    }
}

@Composable
private fun PairingGuideCard() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(verticalSpacing = 10.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.pairing_guide_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Icon(
                imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                contentDescription = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GuideStep("1", stringResource(R.string.pairing_guide_step1))
                GuideStep("2", stringResource(R.string.pairing_guide_step2))
                GuideStep("3", stringResource(R.string.pairing_guide_step3))
            }
        }
    }
}

@Composable
private fun GuideStep(index: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "$index.",
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Preview(name = "无线配对 - 自动发现", showBackground = true, widthDp = 390)
@Composable
private fun PairingContentPreview() {
    AdbManagerTheme {
        PairingContent(
            uiState = PairingUiState(
                ip = "192.168.1.86",
                pairingPort = "39145",
                pairingCode = "482",
                mdnsListening = true,
                discoveredEndpoints = listOf(
                    AdbMdnsEndpoint(
                        name = "adb-wireless",
                        host = "192.168.1.86",
                        port = 39145,
                        type = AdbMdnsServiceType.Pairing,
                    ),
                ),
            ),
            onBackClick = {},
            onIpChanged = {},
            onPairingPortChanged = {},
            onPairingCodeChanged = {},
            onPairClick = {},
        )
    }
}
