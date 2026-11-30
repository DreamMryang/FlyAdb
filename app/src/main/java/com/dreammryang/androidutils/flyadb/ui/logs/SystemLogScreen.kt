package com.dreammryang.androidutils.flyadb.ui.logs

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import com.dreammryang.androidutils.flyadb.ui.theme.AppTheme
import kotlinx.coroutines.launch

@Composable
fun SystemLogScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: SystemLogViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val clipLabel = stringResource(R.string.syslog_clip_label)
    val copiedToast = stringResource(R.string.syslog_copied_toast)

    SystemLogContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onRefreshClick = viewModel::loadLogs,
        onClearClick = viewModel::clearLogs,
        onCopyClick = {
            coroutineScope.launch {
                val clipData = ClipData.newPlainText(clipLabel, buildLogCopyText(uiState))
                clipboard.setClipEntry(ClipEntry(clipData))
                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
            }
        },
        onQueryChanged = viewModel::onQueryChanged,
        onLevelSelected = viewModel::onLevelSelected,
        onLineLimitSelected = viewModel::onLineLimitSelected,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SystemLogContent(
    bottomPadding: Dp = 0.dp,
    uiState: SystemLogUiState,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onClearClick: () -> Unit,
    onCopyClick: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onLevelSelected: (String) -> Unit,
    onLineLimitSelected: (Int) -> Unit,
) {
    val filteredLogs = remember(uiState.logs, uiState.level, uiState.query) {
        uiState.filteredLogs.takeLast(MaxDisplayLogs)
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.syslog_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onCopyClick, enabled = filteredLogs.isNotEmpty()) {
                        Icon(AppIcons.Copy, contentDescription = stringResource(R.string.syslog_copy_desc))
                    }
                    IconButton(onClick = onClearClick, enabled = uiState.logs.isNotEmpty()) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.syslog_clear_desc))
                    }
                    IconButton(onClick = onRefreshClick, enabled = !uiState.loading) {
                        Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.syslog_refresh_desc))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            if (filteredLogs.size > 12) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
                        }
                    },
                    modifier = Modifier.padding(bottom = bottomPadding),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Icon(AppIcons.ChevronDown, contentDescription = stringResource(R.string.logs_scroll_bottom))
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = AppDimens.ScreenPadding,
                top = 8.dp,
                end = AppDimens.ScreenPadding,
                bottom = AppDimens.ScreenPadding + bottomPadding + 64.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogFilters(
                        uiState = uiState,
                        onQueryChanged = onQueryChanged,
                        onLevelSelected = onLevelSelected,
                        onLineLimitSelected = onLineLimitSelected,
                    )
                    if (uiState.status !is OperationStatus.Idle) {
                        OperationStatusMessage(status = uiState.status, showProgress = uiState.loading)
                    }
                    SectionHeader(
                        title = stringResource(R.string.syslog_content_title),
                        trailing = {
                            Text(
                                text = stringResource(R.string.syslog_content_desc_format, filteredLogs.size, uiState.logs.size),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                }
            }

            if (filteredLogs.isEmpty()) {
                item(key = "empty") {
                    SectionCard {
                        EmptyState(
                            title = stringResource(R.string.syslog_empty_title),
                            message = stringResource(R.string.syslog_empty_message),
                            icon = AppIcons.Logs,
                        )
                    }
                }
            } else {
                itemsIndexed(filteredLogs) { _, line ->
                    LogLineCard(line = line)
                }
            }
        }
    }
}

@Composable
private fun LogFilters(
    uiState: SystemLogUiState,
    onQueryChanged: (String) -> Unit,
    onLevelSelected: (String) -> Unit,
    onLineLimitSelected: (Int) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = uiState.query,
            onValueChange = onQueryChanged,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.syslog_keyword_label)) },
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LogLevels.forEach { level ->
                val label = if (level == LogLevelAll) stringResource(R.string.logs_level_all) else level
                FilterChip(
                    selected = uiState.level == level,
                    onClick = { onLevelSelected(level) },
                    label = { Text(label) },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LogLineLimits.forEach { limit ->
                FilterChip(
                    selected = uiState.lineLimit == limit,
                    onClick = { onLineLimitSelected(limit) },
                    label = { Text("$limit") },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LogLineCard(line: String) {
    var expanded by remember(line) { mutableStateOf(false) }
    val parsed = remember(line) { parseLogLine(line) }
    val semantic = AppTheme.semanticColors
    val levelColor = when (parsed.level) {
        "E", "F", "A" -> semantic.logError
        "W" -> semantic.logWarn
        "I" -> semantic.logInfo
        "D" -> semantic.logDebug
        else -> semantic.logVerbose
    }
    val context = LocalContext.current
    val copyLabel = stringResource(R.string.syslog_copy_desc)
    val copied = stringResource(R.string.syslog_copied_toast)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText(copyLabel, line))
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                },
            ),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(20.dp)
                    .background(levelColor.copy(alpha = 0.16f), RoundedCornerShape(5.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = parsed.level,
                    color = levelColor,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelSmall,
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (parsed.header.isNotBlank()) {
                    Text(
                        text = parsed.header,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = parsed.body,
                    color = if (parsed.level == "E" || parsed.level == "F") levelColor
                    else MaterialTheme.colorScheme.onSurface,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class ParsedLog(
    val level: String,
    val header: String,
    val body: String,
)

private val ThreadTimeRegex =
    Regex("""^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d+)\s+(\d+)\s+\d+\s+([VDIWEFA])\s+([^:]+):\s*(.*)$""")
private val BriefRegex =
    Regex("""^([VDIWEFA])/([^(]+)\(\s*(\d+)\):\s*(.*)$""")

private fun parseLogLine(line: String): ParsedLog {
    ThreadTimeRegex.matchEntire(line)?.let { match ->
        val (time, pid, level, tag, msg) = match.destructured
        return ParsedLog(
            level = level,
            header = "$time · ${tag.trim()} ($pid)",
            body = msg.ifBlank { line },
        )
    }
    BriefRegex.matchEntire(line)?.let { match ->
        val (level, tag, pid, msg) = match.destructured
        return ParsedLog(
            level = level,
            header = "${tag.trim()} ($pid)",
            body = msg.ifBlank { line },
        )
    }
    return ParsedLog(level = "I", header = "", body = line)
}

private fun buildLogCopyText(uiState: SystemLogUiState): String {
    return uiState.filteredLogs
        .takeLast(MaxDisplayLogs)
        .joinToString(separator = "\n")
}

private const val MaxDisplayLogs = 1000

@Preview(name = "系统日志", showBackground = true, widthDp = 390)
@Composable
private fun SystemLogContentPreview() {
    AdbManagerTheme {
        SystemLogContent(
            uiState = SystemLogUiState(
                logs = listOf(
                    "05-29 17:32:08.000 1234 1234 I ActivityTaskManager: Displayed com.example/.MainActivity +182ms",
                    "05-29 17:32:09.120 1234 1298 W PackageManager: Slow operation: 95ms so far",
                    "05-29 17:32:10.440 4210 4210 E AndroidRuntime: FATAL EXCEPTION: main",
                ),
            ),
            onBackClick = {},
            onRefreshClick = {},
            onClearClick = {},
            onCopyClick = {},
            onQueryChanged = {},
            onLevelSelected = {},
            onLineLimitSelected = {},
        )
    }
}
