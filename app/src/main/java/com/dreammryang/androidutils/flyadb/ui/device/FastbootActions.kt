package com.dreammryang.androidutils.flyadb.ui.device

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.validation.FileNamePolicy
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.OperationProgressIndicator
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FastbootActions(
    panel: FastbootPanel?,
    currentSlot: String?,
    onClosed: () -> Unit,
    onRefresh: () -> Unit,
    model: FastbootActionsViewModel = viewModel(),
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { model.select(it) }
    var exportEntry by remember { mutableStateOf<ArchiveEntry?>(null) }
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        exportEntry?.let { model.exportEntry(it, uri) }
        exportEntry = null
    }

    LaunchedEffect(panel) {
        if (panel != null && state.panel == null) model.open(panel)
    }
    LaunchedEffect(state.completed, state.panel) {
        if (state.completed && state.panel == FastbootPanel.Slot) onRefresh()
    }

    val active = state.panel ?: return
    val context = LocalContext.current
    val title = stringResource(
        when (active) {
            FastbootPanel.Flash -> R.string.fb_flash
            FastbootPanel.Boot -> R.string.fb_boot
            FastbootPanel.Archive -> R.string.fb_archive
            FastbootPanel.Slot -> R.string.fb_slot
        },
    )

    fun close() {
        if (!state.busy) {
            model.close()
            onClosed()
        }
    }

    val target = fastbootPartitionTarget(state.partition, state.slot)
    val invalidPartition = target == null
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)

    ModalBottomSheet(
        onDismissRequest = ::close,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            when (active) {
                FastbootPanel.Flash, FastbootPanel.Boot -> {
                    Surface(
                        shape = RoundedCornerShape(AppDimens.ControlRadius),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.name.ifEmpty { stringResource(R.string.fb_file_empty) },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.size >= 0) {
                                    Text(
                                        text = Formatter.formatFileSize(context, state.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { picker.launch(arrayOf("*/*")) },
                                enabled = !state.busy,
                            ) {
                                Icon(AppIcons.Folder, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.fb_choose_image))
                            }
                        }
                    }

                    if (active == FastbootPanel.Flash) {
                        OutlinedTextField(
                            value = state.partition,
                            onValueChange = model::partition,
                            label = { Text(stringResource(R.string.fb_partition)) },
                            placeholder = { Text("boot / init_boot / super") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = !state.busy,
                            isError = state.partition.isNotEmpty() && invalidPartition,
                            supportingText = if (state.partition.isNotEmpty() && invalidPartition) {
                                { Text(stringResource(R.string.fb_invalid_partition)) }
                            } else {
                                null
                            },
                            shape = RoundedCornerShape(AppDimens.ControlRadius),
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.fb_select_slot),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val slotSpecs = listOf(
                                "" to stringResource(R.string.fb_slot_default),
                                "a" to "Slot A",
                                "b" to "Slot B",
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                slotSpecs.forEach { (slotValue, label) ->
                                    FilterChip(
                                        selected = state.slot == slotValue,
                                        onClick = { model.slot(slotValue) },
                                        enabled = !state.busy,
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                    }
                }

                FastbootPanel.Archive -> {
                    Surface(
                        shape = RoundedCornerShape(AppDimens.ControlRadius),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = state.name.ifEmpty { stringResource(R.string.fb_file_empty) },
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { picker.launch(arrayOf("*/*")) },
                                enabled = !state.busy,
                            ) {
                                Text(stringResource(R.string.fb_choose_zip))
                            }
                        }
                    }

                    if (state.name.isNotEmpty() && state.entries.isEmpty() && !state.busy && !state.failed) {
                        Text(
                            text = stringResource(R.string.fb_archive_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (state.entries.isNotEmpty()) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(state.entries, key = { it.name }) { entry ->
                                var menuOpen by remember { mutableStateOf(false) }
                                Surface(
                                    shape = RoundedCornerShape(AppDimens.ControlRadius),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = entry.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (entry.size >= 0) {
                                                Text(
                                                    text = Formatter.formatFileSize(context, entry.size),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        Box {
                                            OutlinedButton(
                                                onClick = { menuOpen = true },
                                                enabled = !state.busy,
                                            ) {
                                                Text(stringResource(R.string.fb_open))
                                            }
                                            DropdownMenu(
                                                expanded = menuOpen,
                                                onDismissRequest = { menuOpen = false },
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.fb_flash)) },
                                                    onClick = {
                                                        menuOpen = false
                                                        model.selectEntry(entry, FastbootPanel.Flash)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.fb_boot)) },
                                                    onClick = {
                                                        menuOpen = false
                                                        model.selectEntry(entry, FastbootPanel.Boot)
                                                    },
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(R.string.fb_export)) },
                                                    onClick = {
                                                        menuOpen = false
                                                        exportEntry = entry
                                                        exporter.launch(
                                                            FileNamePolicy.sanitize(entry.name.substringAfterLast('/')),
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                FastbootPanel.Slot -> {
                    Text(
                        text = stringResource(R.string.fb_current_slot, currentSlot?.uppercase() ?: "—"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("a" to "Slot A", "b" to "Slot B").forEach { (slotVal, label) ->
                            FilterChip(
                                selected = state.slot == slotVal,
                                onClick = { model.slot(slotVal) },
                                enabled = !state.busy,
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            if (state.busy) {
                OperationProgressIndicator(state.progress)
                val progress = state.progress
                val detail = if (progress == null) {
                    stringResource(R.string.fb_preparing)
                } else {
                    stringResource(
                        R.string.fb_progress,
                        (progress * 100).toInt(),
                        Formatter.formatFileSize(context, state.bytesPerSecond),
                    )
                }
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }

            if (state.status.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(AppDimens.ControlRadius),
                    color = if (state.failed) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Text(
                        text = state.status,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 120.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        fontFamily = FontFamily.Monospace,
                        color = if (state.failed) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { if (state.busy) model.cancel() else close() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(if (state.busy) R.string.action_cancel else R.string.fb_done))
                }
                if (active != FastbootPanel.Archive) {
                    Button(
                        onClick = { confirm = true },
                        enabled = !state.busy && !state.completed && when (active) {
                            FastbootPanel.Flash -> state.image != null && !invalidPartition
                            FastbootPanel.Boot -> state.image != null
                            FastbootPanel.Slot -> state.slot.isNotEmpty() && state.slot != currentSlot?.lowercase()
                            FastbootPanel.Archive -> false
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.fb_start))
                    }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(title) },
            text = {
                Text(
                    when (active) {
                        FastbootPanel.Flash -> stringResource(R.string.fb_confirm_flash, target.orEmpty()) + "\n" + state.name
                        FastbootPanel.Boot -> stringResource(R.string.fb_confirm_boot) + "\n" + state.name
                        FastbootPanel.Slot -> stringResource(R.string.fb_slot_confirm, state.slot.uppercase())
                        FastbootPanel.Archive -> ""
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirm = false
                        if (active == FastbootPanel.Slot) model.switchSlot(state.slot) else model.start()
                    },
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
        )
    }
}
