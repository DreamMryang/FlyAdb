package com.dreammryang.androidutils.flyadb.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.data.ThemeMode
import com.dreammryang.androidutils.flyadb.core.discovery.ScanRangeParser
import com.dreammryang.androidutils.flyadb.core.i18n.AppLanguage
import com.dreammryang.androidutils.flyadb.core.model.MirrorQualityPreset
import com.dreammryang.androidutils.flyadb.core.validation.NetworkInputValidator
import com.dreammryang.androidutils.flyadb.ui.components.AppIcons
import com.dreammryang.androidutils.flyadb.ui.components.SectionCard
import com.dreammryang.androidutils.flyadb.ui.components.SectionHeader
import com.dreammryang.androidutils.flyadb.ui.theme.AdbManagerTheme
import com.dreammryang.androidutils.flyadb.ui.theme.AppDimens
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    bottomPadding: Dp = 0.dp,
    onDiagnosticsClick: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SettingsContent(
        bottomPadding = bottomPadding,
        uiState = uiState,
        onDefaultPortChanged = viewModel::onDefaultPortChanged,
        onConnectionTimeoutChanged = viewModel::onConnectionTimeoutChanged,
        onCommandTimeoutChanged = viewModel::onCommandTimeoutChanged,
        onScanRangesChanged = viewModel::onScanRangesChanged,
        onThemeModeSelected = viewModel::onThemeModeSelected,
        onDynamicColorChanged = viewModel::onDynamicColorChanged,
        onMirrorQualityPresetSelected = viewModel::onMirrorQualityPresetSelected,
        onLanguageSelected = viewModel::onLanguageSelected,
        onClearRecentDevicesClicked = viewModel::onClearRecentDevicesClicked,
        onDiagnosticsClick = onDiagnosticsClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    bottomPadding: Dp = 0.dp,
    uiState: SettingsUiState,
    onDefaultPortChanged: (String) -> Unit,
    onConnectionTimeoutChanged: (String) -> Unit,
    onCommandTimeoutChanged: (String) -> Unit,
    onScanRangesChanged: (String) -> Unit,
    onThemeModeSelected: (ThemeMode) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onMirrorQualityPresetSelected: (MirrorQualityPreset) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onClearRecentDevicesClicked: () -> Unit,
    onDiagnosticsClick: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uriHandler = LocalUriHandler.current
    var language by remember(configuration) { mutableStateOf(AppLanguage.current()) }
    var editing by rememberSaveable { mutableStateOf<SettingField?>(null) }
    var showDeveloperGuideDialog by rememberSaveable { mutableStateOf(false) }
    var developerOptionsEnabled by remember(context) { mutableStateOf(isDeveloperOptionsEnabled(context)) }
    var languageMenuExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clearedMsg = stringResource(R.string.settings_recent_cleared)
    val projectUrl = stringResource(R.string.settings_project_url)
    val devOpenFailedMsg = stringResource(R.string.settings_developer_open_failed)
    val systemOpenFailedMsg = stringResource(R.string.settings_system_settings_open_failed)

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val enabledNow = isDeveloperOptionsEnabled(context)
                developerOptionsEnabled = enabledNow
                if (enabledNow) {
                    showDeveloperGuideDialog = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun showSettingsSnackbar(message: String) {
        scope.launch {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    fun openDeveloperOptions() {
        if (!launchSystemSettings(context, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) {
            val openedFallback = launchSystemSettings(context, Settings.ACTION_SETTINGS)
            showSettingsSnackbar(if (openedFallback) devOpenFailedMsg else systemOpenFailedMsg)
        }
    }

    fun openAboutPhoneSettings() {
        if (!launchSystemSettings(context, Settings.ACTION_DEVICE_INFO_SETTINGS)) {
            if (!launchSystemSettings(context, Settings.ACTION_SETTINGS)) {
                showSettingsSnackbar(systemOpenFailedMsg)
            }
        }
    }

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
                        text = stringResource(R.string.settings_title),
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
            item(key = "group-appearance") {
                SectionCard(verticalSpacing = 12.dp) {
                    SectionHeader(title = stringResource(R.string.settings_group_appearance))

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.settings_theme_mode_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = uiState.themeMode == mode,
                                    onClick = { onThemeModeSelected(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                                ) {
                                    Text(stringResource(mode.labelRes))
                                }
                            }
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AppDimens.ControlRadius))
                                .clickable { onDynamicColorChanged(!uiState.dynamicColor) }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = AppIcons.Palette,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_dynamic_color_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = stringResource(R.string.settings_dynamic_color_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = uiState.dynamicColor,
                                onCheckedChange = onDynamicColorChanged,
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Box {
                        SettingRow(
                            icon = AppIcons.Translate,
                            title = stringResource(R.string.settings_language),
                            value = stringResource(language.labelRes),
                            onClick = { languageMenuExpanded = true },
                        )
                        DropdownMenu(
                            expanded = languageMenuExpanded,
                            onDismissRequest = { languageMenuExpanded = false },
                        ) {
                            AppLanguage.entries.forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(lang.labelRes)) },
                                    onClick = {
                                        languageMenuExpanded = false
                                        language = lang
                                        onLanguageSelected(lang)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "group-connection") {
                SectionCard(verticalSpacing = 8.dp) {
                    SectionHeader(title = stringResource(R.string.settings_group_connection))
                    SettingField.entries.forEach { field ->
                        SettingRow(
                            icon = field.icon,
                            title = stringResource(field.titleRes),
                            value = field.displayValue(uiState),
                            onClick = { editing = field },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    SettingRow(
                        icon = AppIcons.Code,
                        title = stringResource(R.string.settings_developer_options_title),
                        value = stringResource(
                            if (developerOptionsEnabled) {
                                R.string.settings_developer_options_enabled
                            } else {
                                R.string.settings_developer_options_disabled
                            },
                        ),
                        onClick = {
                            val enabledNow = isDeveloperOptionsEnabled(context)
                            developerOptionsEnabled = enabledNow
                            if (enabledNow) {
                                openDeveloperOptions()
                            } else {
                                showDeveloperGuideDialog = true
                            }
                        },
                    )
                }
            }

            item(key = "group-media") {
                SectionCard(verticalSpacing = 10.dp) {
                    SectionHeader(title = stringResource(R.string.settings_group_media))
                    Text(
                        text = stringResource(R.string.settings_mirror_quality_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        MirrorQualityPreset.entries.forEachIndexed { index, preset ->
                            SegmentedButton(
                                selected = uiState.mirrorQualityPreset == preset,
                                onClick = { onMirrorQualityPresetSelected(preset) },
                                shape = SegmentedButtonDefaults.itemShape(index, MirrorQualityPreset.entries.size),
                            ) {
                                Text(stringResource(preset.labelRes))
                            }
                        }
                    }
                }
            }

            item(key = "group-data") {
                SectionCard(verticalSpacing = 8.dp) {
                    SectionHeader(title = stringResource(R.string.settings_group_data))
                    SettingRow(
                        icon = AppIcons.Logs,
                        title = stringResource(R.string.settings_diagnostics_title),
                        onClick = onDiagnosticsClick,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    SettingRow(
                        icon = AppIcons.Delete,
                        title = stringResource(R.string.settings_clear_recent_devices_title),
                        destructive = true,
                        onClick = {
                            onClearRecentDevicesClicked()
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    message = clearedMsg,
                                    duration = SnackbarDuration.Short,
                                )
                            }
                        },
                    )
                }
            }

            item(key = "group-about") {
                SectionCard(verticalSpacing = 8.dp) {
                    SectionHeader(title = stringResource(R.string.settings_group_about))
                    SettingRow(
                        icon = AppIcons.Info,
                        title = stringResource(R.string.settings_project_url_title),
                        value = projectUrl,
                        onClick = { runCatching { uriHandler.openUri(projectUrl) } },
                    )
                }
            }
        }
    }

    editing?.let { field ->
        SettingEditorDialog(
            field = field,
            initialValue = field.value(uiState),
            onDismiss = { editing = null },
            onSave = { value ->
                when (field) {
                    SettingField.ConnectionTimeout -> onConnectionTimeoutChanged(value)
                    SettingField.CommandTimeout -> onCommandTimeoutChanged(value)
                }
                editing = null
            },
        )
    }

    if (showDeveloperGuideDialog) {
        DeveloperOptionsGuideDialog(
            onDismiss = { showDeveloperGuideDialog = false },
            onGoToAboutPhone = {
                showDeveloperGuideDialog = false
                openAboutPhoneSettings()
            },
            onTryOpenDeveloper = {
                showDeveloperGuideDialog = false
                openDeveloperOptions()
            },
        )
    }
}

@Composable
private fun DeveloperOptionsGuideDialog(
    onDismiss: () -> Unit,
    onGoToAboutPhone: () -> Unit,
    onTryOpenDeveloper: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_developer_guide_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_developer_guide_desc),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.settings_developer_guide_steps),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(onClick = onTryOpenDeveloper) {
                        Text(stringResource(R.string.settings_developer_guide_try_open))
                    }
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        confirmButton = {
            Button(onClick = onGoToAboutPhone) {
                Text(stringResource(R.string.settings_developer_guide_go_about))
            }
        },
    )
}

@Suppress("DEPRECATION")
private fun isDeveloperOptionsEnabled(context: Context): Boolean {
    val resolver = context.contentResolver
    val globalDevEnabled = runCatching {
        Settings.Global.getInt(resolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0
    }.getOrDefault(false)
    if (globalDevEnabled) return true

    // 部分定制 ROM（如小米 MIUI/HyperOS）可能写入 Secure 表，或仅在开启 USB/无线调试后可识别
    val secureDevEnabled = runCatching {
        Settings.Secure.getInt(resolver, Settings.Secure.DEVELOPMENT_SETTINGS_ENABLED, 0) != 0
    }.getOrDefault(false)
    if (secureDevEnabled) return true

    val adbEnabled = runCatching {
        Settings.Global.getInt(resolver, Settings.Global.ADB_ENABLED, 0) != 0
    }.getOrDefault(false)
    if (adbEnabled) return true

    val secureAdbEnabled = runCatching {
        Settings.Secure.getInt(resolver, Settings.Secure.ADB_ENABLED, 0) != 0
    }.getOrDefault(false)
    if (secureAdbEnabled) return true

    return runCatching {
        Settings.Global.getInt(resolver, "adb_wifi_enabled", 0) != 0
    }.getOrDefault(false)
}

private fun launchSystemSettings(context: Context, action: String): Boolean {
    val intent = Intent(action).apply {
        if (context !is Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

@Composable
private fun SettingRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppDimens.ControlRadius))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
            tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = contentColor,
        )
        if (!value.isNullOrBlank()) {
            Text(
                text = value,
                modifier = Modifier.widthIn(max = 150.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.outline,
        )
    }
}

private enum class SettingField(val titleRes: Int, val icon: ImageVector) {
    ConnectionTimeout(R.string.settings_connection_timeout_title, AppIcons.Timer),
    CommandTimeout(R.string.settings_command_timeout_title, AppIcons.Timer);

    fun value(state: SettingsUiState): String = when (this) {
        ConnectionTimeout -> state.connectionTimeoutSeconds
        CommandTimeout -> state.commandTimeoutSeconds
    }

    @Composable
    fun displayValue(state: SettingsUiState): String = "${value(state)} ${stringResource(R.string.unit_seconds)}"
}

@Composable
private fun SettingEditorDialog(
    field: SettingField,
    initialValue: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by rememberSaveable(field) { mutableStateOf(initialValue) }
    val error = when {
        draft.isBlank() -> stringResource(R.string.settings_timeout_required)
        draft.toIntOrNull() !in 1..300 -> stringResource(R.string.settings_timeout_range)
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(field.titleRes)) },
        text = {
            OutlinedTextField(
                modifier = Modifier.fillMaxWidth(),
                value = draft,
                onValueChange = { value ->
                    draft = value.filter(Char::isDigit).take(3)
                },
                isError = error != null,
                supportingText = error?.let { err -> { Text(err) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                ),
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft) },
                enabled = error == null,
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
    )
}

@Preview(name = "设置页", showBackground = true, widthDp = 390)
@Composable
private fun SettingsContentPreview() {
    AdbManagerTheme {
        SettingsContent(
            uiState = SettingsUiState(),
            onDefaultPortChanged = {},
            onConnectionTimeoutChanged = {},
            onCommandTimeoutChanged = {},
            onScanRangesChanged = {},
            onThemeModeSelected = {},
            onDynamicColorChanged = {},
            onMirrorQualityPresetSelected = {},
            onLanguageSelected = {},
            onClearRecentDevicesClicked = {},
            onDiagnosticsClick = {},
        )
    }
}
