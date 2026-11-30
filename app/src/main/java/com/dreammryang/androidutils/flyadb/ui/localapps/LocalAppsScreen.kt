package com.dreammryang.androidutils.flyadb.ui.localapps

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.localapps.LocalAppIcons
import com.dreammryang.androidutils.flyadb.core.localapps.LocalInstalledApp
import com.dreammryang.androidutils.flyadb.core.model.OperationStatus
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.EmptyState
import com.dreammryang.androidutils.flyadb.ui.components.OperationStatusMessage
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.components.TagPill
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import java.util.Locale

@Composable
fun LocalAppsScreen(
    bottomPadding: Dp = 0.dp,
    onBackClick: () -> Unit,
    viewModel: LocalAppsViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.loadApps()
    }

    LocalAppsContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onBackClick = onBackClick,
        onQueryChanged = viewModel::onQueryChanged,
        onRefreshClick = { viewModel.loadApps(force = true) },
        onInstallClick = viewModel::installToDevice,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalAppsContent(
    bottomPadding: Dp = 0.dp,
    uiState: LocalAppsUiState,
    onBackClick: () -> Unit,
    onQueryChanged: (String) -> Unit,
    onRefreshClick: () -> Unit,
    onInstallClick: (LocalInstalledApp) -> Unit,
) {
    val filteredApps = remember(uiState.apps, uiState.query) { uiState.filteredApps }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.local_apps_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(AppIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshClick, enabled = !uiState.loading) {
                        Icon(AppIcons.Refresh, contentDescription = stringResource(R.string.local_apps_refresh_desc))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.loading,
            onRefresh = onRefreshClick,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = AppDimens.ScreenPadding,
                    top = 8.dp,
                    end = AppDimens.ScreenPadding,
                    bottom = AppDimens.ScreenPadding + bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = uiState.query,
                            onValueChange = onQueryChanged,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.local_apps_search_label)) },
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

                        if (uiState.operationStatus !is OperationStatus.Idle) {
                            OperationStatusMessage(status = uiState.operationStatus)
                        }

                        SectionHeader(
                            title = stringResource(R.string.local_apps_user_apps_title),
                            description = stringResource(R.string.local_apps_list_desc_format, filteredApps.size),
                        )
                    }
                }

                if (!uiState.loading && filteredApps.isEmpty()) {
                    item(key = "empty") {
                        SectionCard {
                            EmptyState(
                                title = stringResource(R.string.local_apps_empty_title),
                                message = stringResource(R.string.local_apps_empty_message),
                                icon = AppIcons.DeviceApps,
                            )
                        }
                    }
                } else {
                    items(filteredApps, key = { it.packageName }) { app ->
                        LocalAppCard(
                            app = app,
                            installing = uiState.operationStatus is OperationStatus.Running,
                            onInstallClick = onInstallClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LocalAppCard(
    app: LocalInstalledApp,
    installing: Boolean,
    onInstallClick: (LocalInstalledApp) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.CardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageAppIcon(packageName = app.packageName, modifier = Modifier.size(42.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = app.packageName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaText =
                    buildString {
                        if (app.versionName.isNotBlank()) {
                            append(app.versionName)
                            append(" · ")
                        }
                        append(formatSize(app.apkSizeBytes))
                        if (!app.isSingleApk && app.installable) {
                            append(" · ")
                            append(stringResource(R.string.local_apps_split_badge, app.totalApkCount))
                        }
                    }
                Text(
                    text = metaText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (app.installable) {
                FilledTonalButton(
                    onClick = { onInstallClick(app) },
                    enabled = !installing,
                ) {
                    Text(stringResource(R.string.nav_install))
                }
            } else {
                TagPill(
                    text = stringResource(R.string.local_apps_install_unsupported),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PackageAppIcon(packageName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState(
        initialValue = LocalAppIcons.peek(packageName)?.asImageBitmap(),
        key1 = packageName,
    ) {
        if (value == null) value = LocalAppIcons.load(context, packageName)?.asImageBitmap()
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val icon = bitmap
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        } else {
            Icon(
                imageVector = AppIcons.DeviceApps,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0L) return appString(R.string.local_apps_unknown_size)
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        "${bytes / 1024} KB"
    }
}

@Preview(name = "本机应用", showBackground = true, widthDp = 390)
@Composable
private fun LocalAppsContentPreview() {
    AdbManagerTheme {
        LocalAppsContent(
            uiState = LocalAppsUiState(
                apps = listOf(
                    LocalInstalledApp(
                        packageName = "com.example.player",
                        label = "视频播放器",
                        sourcePath = "/data/app/player/base.apk",
                        versionName = "1.2.0",
                        isSingleApk = true,
                        apkSizeBytes = 18_500_000,
                    ),
                ),
            ),
            onBackClick = {},
            onQueryChanged = {},
            onRefreshClick = {},
            onInstallClick = {},
        )
    }
}
