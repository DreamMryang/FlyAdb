package com.dreammryang.androidutils.flyadb.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.FastbootDeviceSummary
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard

@Composable
internal fun FastbootControls(
    state: ShellUiState,
    onRefresh: () -> Unit,
    onReboot: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val busy = state.summaryLoading || state.operationStatus is OperationStatus.Running
    val labels = listOf(
        R.string.fastboot_product,
        R.string.fastboot_serial,
        R.string.fastboot_bootloader_version,
        R.string.fastboot_slot,
        R.string.fastboot_mode,
    ).map { stringResource(it) }
    val unavailable = if (state.summary == null && state.summaryLoading) "—"
    else stringResource(R.string.fastboot_not_provided)
    val values = FastbootDeviceSummary.Variables.map { key ->
        val raw = state.summary?.values?.get(key)
        if (key == "is-userspace") {
            when (raw) {
                "yes" -> "fastbootd"
                "no" -> "Bootloader"
                else -> unavailable
            }
        } else {
            raw ?: unavailable
        }
    }

    SectionCard(verticalSpacing = 10.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.fastboot_summary_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(
                        if (state.connected) R.string.fastboot_connected else R.string.fastboot_not_connected,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.summaryLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                IconButton(onClick = onRefresh, enabled = state.connected && !busy) {
                    Icon(AppIcons.Refresh, stringResource(R.string.fastboot_refresh_summary), Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        onCopy(labels.zip(values).joinToString("\n") { "${it.first}: ${it.second}" })
                    },
                    enabled = state.summary != null,
                ) {
                    Icon(AppIcons.Copy, stringResource(R.string.fastboot_copy_summary), Modifier.size(18.dp))
                }
                Icon(
                    imageVector = if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.zip(values).forEach { (label, value) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = value,
                            modifier = Modifier.weight(1.4f),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                state.summaryError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = stringResource(R.string.fastboot_reboot_to),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                RebootActions.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (label, command) ->
                            FilledTonalButton(
                                onClick = { onReboot(command) },
                                enabled = state.connected && !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(label), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val RebootActions = listOf(
    R.string.fastboot_reboot_system to "fastboot reboot",
    R.string.fastboot_reboot_bootloader to "fastboot reboot bootloader",
    R.string.fastboot_reboot_recovery to "fastboot reboot recovery",
    R.string.fastboot_reboot_fastbootd to "fastboot reboot fastboot",
)
