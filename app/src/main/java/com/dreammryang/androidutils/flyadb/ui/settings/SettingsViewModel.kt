package com.dreammryang.androidutils.flyadb.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dreammryang.androidutils.flyadb.core.CoreServices
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.data.AppSettingsStore
import com.dreammryang.androidutils.flyadb.core.data.RecentDeviceStore
import com.dreammryang.androidutils.flyadb.core.data.ThemeMode
import com.dreammryang.androidutils.flyadb.core.discovery.NetworkInfoProvider
import com.dreammryang.androidutils.flyadb.core.discovery.ScanRangeParser
import com.dreammryang.androidutils.flyadb.core.i18n.AppLanguage
import com.dreammryang.androidutils.flyadb.core.i18n.appString
import com.dreammryang.androidutils.flyadb.core.model.MirrorQualityPreset
import com.dreammryang.androidutils.flyadb.core.validation.NetworkInputValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 应用设置页面 UI 状态快照。
 */
data class SettingsUiState(
    val defaultPort: String = "5555",
    val connectionTimeoutSeconds: String = "10",
    val commandTimeoutSeconds: String = "30",
    val scanRanges: String = "",
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val mirrorQualityPreset: MirrorQualityPreset = MirrorQualityPreset.Balanced,
)

/**
 * 应用设置页面 ViewModel，管理连接参数、扫描网段、主题/动态取色、投屏画质、多语言及历史清理。
 */
class SettingsViewModel(
    private val settingsStore: AppSettingsStore = CoreServices.settingsStore,
    private val recentDeviceStore: RecentDeviceStore = CoreServices.recentDeviceStore,
    private val networkInfoProvider: NetworkInfoProvider = CoreServices.networkInfoProvider,
) : ViewModel() {
    private val state = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = state.asStateFlow()
    private var defaultScanRangeSaved = false

    init {
        viewModelScope.launch {
            settingsStore.settings.collect { settings ->
                val scanRanges = settings.scanRanges.ifBlank { currentDefaultScanRange() }
                state.value = state.value.copy(
                    defaultPort = settings.defaultPort.toString(),
                    connectionTimeoutSeconds = settings.connectionTimeoutSeconds.toString(),
                    commandTimeoutSeconds = settings.commandTimeoutSeconds.toString(),
                    scanRanges = scanRanges,
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor,
                    mirrorQualityPreset = settings.mirrorQualityPreset,
                )
                if (!defaultScanRangeSaved && settings.scanRanges.isBlank() && scanRanges.isNotBlank()) {
                    defaultScanRangeSaved = true
                    settingsStore.updateScanRanges(scanRanges)
                }
            }
        }
    }

    /** 更新并校验默认 ADB 端口号。 */
    fun onDefaultPortChanged(value: String) {
        val filtered = value.filter { it.isDigit() }.take(5)
        val error = NetworkInputValidator.portError(filtered)?.resolve(CoreServices.context)
        state.value = state.value.copy(defaultPort = filtered)
        val port = filtered.toIntOrNull()
        if (port != null && error == null) {
            viewModelScope.launch {
                settingsStore.updateDefaultPort(port)
            }
        }
    }

    fun onConnectionTimeoutChanged(value: String) {
        updateTimeout(
            value = value,
            onState = { text ->
                state.value = state.value.copy(connectionTimeoutSeconds = text)
            },
            onSave = settingsStore::updateConnectionTimeoutSeconds,
        )
    }

    fun onCommandTimeoutChanged(value: String) {
        updateTimeout(
            value = value,
            onState = { text ->
                state.value = state.value.copy(commandTimeoutSeconds = text)
            },
            onSave = settingsStore::updateCommandTimeoutSeconds,
        )
    }

    fun onScanRangesChanged(value: String) {
        val normalized = value
            .lineSequence()
            .joinToString("\n") { line -> line.trim().take(32) }
        val error = ScanRangeParser.validationError(normalized)?.resolve(CoreServices.context)
        state.value = state.value.copy(scanRanges = normalized)
        if (error == null) {
            viewModelScope.launch {
                settingsStore.updateScanRanges(normalized)
            }
        }
    }

    /** 更新外观主题模式并持久化。 */
    fun onThemeModeSelected(themeMode: ThemeMode) {
        state.value = state.value.copy(themeMode = themeMode)
        viewModelScope.launch {
            settingsStore.updateThemeMode(themeMode)
        }
    }

    /** 切换 Material You 动态取色开关并持久化。 */
    fun onDynamicColorChanged(enabled: Boolean) {
        state.value = state.value.copy(dynamicColor = enabled)
        viewModelScope.launch {
            settingsStore.updateDynamicColor(enabled)
        }
    }

    /** 更新 Scrcpy 投屏画质预设并持久化。 */
    fun onMirrorQualityPresetSelected(preset: MirrorQualityPreset) {
        state.value = state.value.copy(mirrorQualityPreset = preset)
        viewModelScope.launch {
            settingsStore.updateMirrorQualityPreset(preset)
        }
    }

    /** 切换应用界面语言。 */
    fun onLanguageSelected(language: AppLanguage) {
        AppLanguage.apply(language)
    }

    /** 清空全部最近连接设备历史记录。 */
    fun onClearRecentDevicesClicked() {
        viewModelScope.launch {
            recentDeviceStore.clear()
        }
    }

    private fun updateTimeout(
        value: String,
        onState: (String) -> Unit,
        onSave: suspend (Int) -> Unit,
    ) {
        val filtered = value.filter { it.isDigit() }.take(3)
        val seconds = filtered.toIntOrNull()
        val error = when {
            filtered.isBlank() -> appString(R.string.settings_timeout_required)
            seconds == null || seconds !in 1..300 -> appString(R.string.settings_timeout_range)
            else -> null
        }
        onState(filtered)
        if (seconds != null && error == null) {
            viewModelScope.launch {
                onSave(seconds)
            }
        }
    }

    private fun currentDefaultScanRange(): String {
        return networkInfoProvider.currentLocalNetworks()
            .firstOrNull()
            ?.subnetLabel
            .orEmpty()
    }
}
