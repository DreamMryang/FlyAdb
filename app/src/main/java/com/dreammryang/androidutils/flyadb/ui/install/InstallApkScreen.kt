package com.dreammryang.androidutils.flyadb.ui.install

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.ApkInstallOptions
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallApkSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onInstallSuccess: () -> Unit = {},
    viewModel: InstallApkViewModel = viewModel(),
) {
    if (!visible) return
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onApkSelected(uri)
    }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val running = uiState.operationStatus is OperationStatus.Running
    var optionsExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.operationStatus) {
        if (uiState.operationStatus is OperationStatus.Success) {
            onInstallSuccess()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!running) onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.install_apk_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            Surface(
                shape = RoundedCornerShape(AppDimens.ControlRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = AppIcons.Install,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.selectedName ?: stringResource(R.string.install_apk_no_file_selected),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val subtitle = buildSubtitle(uiState.selectedSizeBytes, uiState.selectedUriText)
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(AppDimens.ControlRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(AppDimens.ControlRadius))
                            .clickable(enabled = !running) { optionsExpanded = !optionsExpanded }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.install_options_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = if (optionsExpanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(visible = optionsExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 6.dp, end = 14.dp, bottom = 8.dp),
                        ) {
                            InstallOptionRow(
                                label = stringResource(R.string.install_option_downgrade),
                                checked = uiState.options.allowDowngrade,
                                enabled = !running,
                                onCheckedChange = { checked ->
                                    viewModel.onOptionsChanged(
                                        uiState.options.copy(allowDowngrade = checked)
                                    )
                                },
                            )
                            InstallOptionRow(
                                label = stringResource(R.string.install_option_test),
                                checked = uiState.options.allowTestPackages,
                                enabled = !running,
                                onCheckedChange = { checked ->
                                    viewModel.onOptionsChanged(
                                        uiState.options.copy(allowTestPackages = checked)
                                    )
                                },
                            )
                            InstallOptionRow(
                                label = stringResource(R.string.install_option_grant),
                                checked = uiState.options.grantRuntimePermissions,
                                enabled = !running,
                                onCheckedChange = { checked ->
                                    viewModel.onOptionsChanged(
                                        uiState.options.copy(grantRuntimePermissions = checked)
                                    )
                                },
                            )
                        }
                    }
                }
            }

            OperationStatusMessage(status = uiState.operationStatus)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = !running,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(AppIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_pick_apk))
                }
                if (running) {
                    OutlinedButton(
                        onClick = viewModel::onCancelClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                } else {
                    Button(
                        onClick = viewModel::onInstallClick,
                        enabled = uiState.installEnabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(AppIcons.Install, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.nav_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstallOptionRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun buildSubtitle(sizeBytes: Long?, uriText: String?): String? {
    val sizeText = sizeBytes?.takeIf { it > 0L }?.let(::formatApkSize)
    return when {
        sizeText != null && uriText != null -> "$sizeText · $uriText"
        sizeText != null -> sizeText
        else -> uriText
    }
}

private fun formatApkSize(bytes: Long): String {
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        "${(bytes / 1024).coerceAtLeast(1)} KB"
    }
}
