package com.dreammryang.androidutils.flyadb.ui.diagnostics

import android.content.ClipData
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticFormatter
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticLog
import com.dreammryang.androidutils.flyadb.core.diagnostics.DiagnosticModule
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import kotlinx.coroutines.launch

@Composable
fun DiagnosticLogScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: DiagnosticLogViewModel = viewModel(),
) {
    val logs by viewModel.logs.collectAsState()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val clipLabel = stringResource(R.string.diagnostics_clip_label)
    val copiedToast = stringResource(R.string.diagnostics_copied_toast)

    DiagnosticLogContent(
        bottomPadding = bottomPadding,
        logs = logs,
        onBackClick = onBackClick,
        onClearClick = viewModel::clear,
        onCopyClick = {
            coroutineScope.launch {
                clipboard.setClipEntry(
                    ClipEntry(ClipData.newPlainText(clipLabel, viewModel.copyText(logs))),
                )
                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiagnosticLogContent(
    bottomPadding: Dp = 0.dp,
    logs: List<DiagnosticLog>,
    onBackClick: () -> Unit,
    onClearClick: () -> Unit,
    onCopyClick: () -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_diagnostics_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onCopyClick, enabled = logs.isNotEmpty()) {
                        Icon(AppIcons.Copy, contentDescription = stringResource(R.string.syslog_copy_desc))
                    }
                    IconButton(onClick = onClearClick, enabled = logs.isNotEmpty()) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.syslog_clear_desc))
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                SectionHeader(
                    title = stringResource(R.string.diagnostics_recent_errors_title),
                    description = stringResource(R.string.diagnostics_count_format, logs.size),
                )
            }
            if (logs.isEmpty()) {
                item(key = "empty") {
                    SectionCard {
                        EmptyState(
                            title = stringResource(R.string.diagnostics_empty_title),
                            message = stringResource(R.string.diagnostics_empty_message),
                            icon = AppIcons.CheckCircle,
                        )
                    }
                }
            } else {
                items(logs, key = { it.id }) { log ->
                    DiagnosticLogCard(log)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticLogCard(log: DiagnosticLog) {
    SectionCard(
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.28f),
        verticalSpacing = 8.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TagPill(text = stringResource(log.module.labelRes))
                Text(
                    text = log.operation,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = DiagnosticFormatter.formatTime(log.timeMillis),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }

        log.target?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
            )
        }

        Text(
            text = log.message,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.bodyMedium,
        )

        if (log.suggestion.isNotBlank()) {
            Text(
                text = log.suggestion,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        log.errorMessage?.takeIf { it.isNotBlank() }?.let { raw ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = raw,
                        modifier = Modifier.padding(10.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Preview(name = "诊断日志", showBackground = true, widthDp = 390)
@Composable
private fun DiagnosticLogContentPreview() {
    AdbManagerTheme {
        DiagnosticLogContent(
            logs = listOf(
                DiagnosticLog(
                    id = 1,
                    timeMillis = System.currentTimeMillis(),
                    module = DiagnosticModule.WifiAdb,
                    operation = "连接设备",
                    target = "192.168.1.20:5555",
                    message = "无法连接到设备",
                    suggestion = "请确认设备与本机处于同一网络，并在目标设备上允许调试授权。",
                ),
            ),
            onBackClick = {},
            onClearClick = {},
            onCopyClick = {},
        )
    }
}
