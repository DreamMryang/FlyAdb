package com.dreammryang.androidutils.flyadb.core.data

import android.content.Context
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dreammryang.androidutils.flyadb.core.R
import com.dreammryang.androidutils.flyadb.core.model.MirrorQualityPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

private val Context.appSettingsDataStore by preferencesDataStore(name = "app_settings")

/**
 * 应用全局偏好设置模型。
 *
 * @property defaultPort 默认 ADB TCP 连接端口。
 * @property connectionTimeoutSeconds 连接建立超时时间（秒）。
 * @property commandTimeoutSeconds 单次命令/Socket 读写超时时间（秒）。
 * @property scanRanges 手动配置的局域网扫描网段文本。
 * @property themeMode 应用外观主题模式。
 * @property dynamicColor 是否启用 Material You 动态取色。
 * @property mirrorQualityPreset Scrcpy 投屏画质预设。
 */
data class AppSettings(
    val defaultPort: Int = 5555,
    val connectionTimeoutSeconds: Int = 10,
    val commandTimeoutSeconds: Int = 30,
    val scanRanges: String = "",
    val themeMode: ThemeMode = ThemeMode.System,
    val dynamicColor: Boolean = true,
    val mirrorQualityPreset: MirrorQualityPreset = MirrorQualityPreset.Balanced,
)

/**
 * 应用外观主题枚举。
 */
enum class ThemeMode(@param:StringRes val labelRes: Int) {
    /** 跟随系统明暗模式。 */
    System(R.string.theme_system),

    /** 始终浅色模式。 */
    Light(R.string.theme_light),

    /** 始终深色模式。 */
    Dark(R.string.theme_dark),
}

/**
 * 基于 Preferences DataStore 的应用设置持久化仓库。
 */
class AppSettingsStore(context: Context) {
    private val dataStore = context.applicationContext.appSettingsDataStore

    /** 实时应用设置状态流（内置 IO 读取异常重试与恢复通知）。 */
    val settings: Flow<AppSettings> =
        dataStore.data
            .retryWhen { throwable, _ -> StorageReadErrors.awaitRetry("settings", throwable) }
            .onEach { StorageReadErrors.recovered("settings") }
            .map { preferences ->
                AppSettings(
                    defaultPort = preferences[Keys.DefaultPort] ?: 5555,
                    connectionTimeoutSeconds = preferences[Keys.ConnectionTimeoutSeconds] ?: 10,
                    commandTimeoutSeconds = preferences[Keys.CommandTimeoutSeconds] ?: 30,
                    scanRanges = preferences[Keys.ScanRanges].orEmpty(),
                    themeMode =
                        ThemeMode.entries.firstOrNull {
                            it.name == preferences[Keys.ThemeMode]
                        } ?: ThemeMode.System,
                    dynamicColor = preferences[Keys.DynamicColor] ?: true,
                    mirrorQualityPreset = MirrorQualityPreset.fromName(preferences[Keys.MirrorQualityPreset]),
                )
            }

    /** 更新默认 ADB 端口号。 */
    suspend fun updateDefaultPort(port: Int) = updatePreference(Keys.DefaultPort, port)

    /** 更新连接超时时间（秒）。 */
    suspend fun updateConnectionTimeoutSeconds(seconds: Int) =
        updatePreference(Keys.ConnectionTimeoutSeconds, seconds)

    /** 更新命令超时时间（秒）。 */
    suspend fun updateCommandTimeoutSeconds(seconds: Int) =
        updatePreference(Keys.CommandTimeoutSeconds, seconds)

    /** 更新手动配置的扫描网段文本。 */
    suspend fun updateScanRanges(value: String) = updatePreference(Keys.ScanRanges, value)

    /** 更新外观主题模式。 */
    suspend fun updateThemeMode(themeMode: ThemeMode) = updatePreference(Keys.ThemeMode, themeMode.name)

    /** 更新动态取色开关状态。 */
    suspend fun updateDynamicColor(enabled: Boolean) = updatePreference(Keys.DynamicColor, enabled)

    /** 更新投屏画质预设。 */
    suspend fun updateMirrorQualityPreset(preset: MirrorQualityPreset) =
        updatePreference(Keys.MirrorQualityPreset, preset.name)

    private suspend fun <T> updatePreference(key: Preferences.Key<T>, value: T) {
        dataStore.edit { preferences -> preferences[key] = value }
    }

    private object Keys {
        val DefaultPort = intPreferencesKey("default_port")
        val ConnectionTimeoutSeconds = intPreferencesKey("connection_timeout_seconds")
        val CommandTimeoutSeconds = intPreferencesKey("command_timeout_seconds")
        val ScanRanges = stringPreferencesKey("scan_ranges")
        val ThemeMode = stringPreferencesKey("theme_mode")
        val DynamicColor = booleanPreferencesKey("dynamic_color")
        val MirrorQualityPreset = stringPreferencesKey("mirror_quality_preset")
    }
}
