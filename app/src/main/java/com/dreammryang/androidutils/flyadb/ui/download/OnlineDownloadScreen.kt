package com.dreammryang.androidutils.flyadb.ui.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.download.DownloadState
import com.dreammryang.androidutils.flyadb.core.download.DownloadTask
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens

@Composable
fun OnlineDownloadScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: OnlineDownloadViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    OnlineDownloadContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onModeChanged = viewModel::onModeChanged,
        onUrlChanged = viewModel::onUrlChanged,
        onTargetPathChanged = viewModel::onTargetPathChanged,
        onStartClick = viewModel::onStartClick,
        onCancelClick = viewModel::onCancelClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnlineDownloadContent(
    bottomPadding: Dp = 0.dp,
    uiState: OnlineDownloadUiState,
    onBackClick: () -> Unit,
    onModeChanged: (OnlineDownloadMode) -> Unit,
    onUrlChanged: (String) -> Unit,
    onTargetPathChanged: (String) -> Unit,
    onStartClick: () -> Unit,
    onCancelClick: () -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.online_download_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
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
            DownloadFormCard(
                uiState = uiState,
                onModeChanged = onModeChanged,
                onUrlChanged = onUrlChanged,
                onTargetPathChanged = onTargetPathChanged,
                onStartClick = onStartClick,
                onCancelClick = onCancelClick,
            )
            DownloadTaskCard(task = uiState.task)
            OperationStatusMessage(status = uiState.operationStatus, showProgress = false)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadFormCard(
    uiState: OnlineDownloadUiState,
    onModeChanged: (OnlineDownloadMode) -> Unit,
    onUrlChanged: (String) -> Unit,
    onTargetPathChanged: (String) -> Unit,
    onStartClick: () -> Unit,
    onCancelClick: () -> Unit,
) {
    SectionCard(verticalSpacing = 14.dp) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            OnlineDownloadMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = uiState.mode == mode,
                    onClick = { onModeChanged(mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = OnlineDownloadMode.entries.size,
                    ),
                ) {
                    Text(stringResource(mode.labelRes))
                }
            }
        }

        OutlinedTextField(
            value = uiState.url,
            onValueChange = onUrlChanged,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.online_download_url_label)) },
            placeholder = { Text("https://example.com/app.apk") },
            singleLine = true,
            isError = uiState.urlError != null,
            supportingText = uiState.urlError?.let { err -> { Text(err) } },
            trailingIcon = if (uiState.url.isNotEmpty()) {
                {
                    IconButton(onClick = { onUrlChanged("") }) {
                        Icon(AppIcons.Close, null, Modifier.size(18.dp))
                    }
                }
            } else {
                null
            },
            shape = RoundedCornerShape(AppDimens.ControlRadius),
        )

        if (uiState.mode == OnlineDownloadMode.PushFile) {
            OutlinedTextField(
                value = uiState.targetPath,
                onValueChange = onTargetPathChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.online_download_target_path_label)) },
                placeholder = { Text("/sdcard/Download/") },
                singleLine = true,
                isError = uiState.targetPathError != null,
                supportingText = {
                    Text(uiState.targetPathError ?: "/sdcard/Download/")
                },
                shape = RoundedCornerShape(AppDimens.ControlRadius),
            )
        }

        val running = uiState.operationStatus is OperationStatus.Running
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onStartClick,
                enabled = uiState.actionEnabled,
                modifier = Modifier.weight(1f),
            ) {
                Icon(AppIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.action_start))
            }
            if (running) {
                OutlinedButton(onClick = onCancelClick) {
                    Icon(AppIcons.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(task: DownloadTask?) {
    SectionCard {
        SectionHeader(title = stringResource(R.string.online_download_task_status_title))
        if (task == null) {
            EmptyState(
                title = stringResource(R.string.online_download_no_task),
                icon = AppIcons.Download,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = task.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TagPill(text = stringResource(task.state.labelRes))
            }
            Text(
                text = task.message,
                color = if (task.state == DownloadState.Failed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            LinearProgressIndicator(
                progress = { task.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (task.targetPath.isNotBlank()) {
                Text(
                    text = stringResource(R.string.online_download_target_format, task.targetPath),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Preview(name = "在线下载", showBackground = true, widthDp = 390)
@Composable
private fun OnlineDownloadPreview() {
    AdbManagerTheme {
        OnlineDownloadContent(
            uiState = OnlineDownloadUiState(
                mode = OnlineDownloadMode.PushFile,
                url = "https://example.com/config.json",
                targetPath = "/sdcard/Download/",
                actionEnabled = true,
                task = DownloadTask(
                    fileName = "config.json",
                    targetPath = "/sdcard/Download/config.json",
                    progress = 0.56f,
                    state = DownloadState.Downloading,
                    message = "已下载 56%",
                ),
            ),
            onBackClick = {},
            onModeChanged = {},
            onUrlChanged = {},
            onTargetPathChanged = {},
            onStartClick = {},
            onCancelClick = {},
        )
    }
}
