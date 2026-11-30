package com.dreammryang.androidutils.flyadb.core.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dreammryang.androidutils.flyadb.core.model.AdbDevice
import com.dreammryang.androidutils.flyadb.core.model.ConnectionState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

private val Context.recentDeviceDataStore by preferencesDataStore(name = "recent_devices")

/**
 * 最近连接 Wi-Fi 设备持久化存储（最多保留 16 条，支持置顶与自定义别名）。
 */
class RecentDeviceStore(context: Context) {
    private val dataStore = context.applicationContext.recentDeviceDataStore

    /** 最近设备列表流（置顶设备优先）。 */
    val devices: Flow<List<AdbDevice>> =
        dataStore.data
            .retryWhen { throwable, _ -> StorageReadErrors.awaitRetry("recent_devices", throwable) }
            .onEach { StorageReadErrors.recovered("recent_devices") }
            .map { preferences ->
                decodeList(preferences[Keys.Devices])
                    .sortedByDescending { it.pinned }
            }

    /**
     * 插入或更新最近设备记录，自动继承历史别名与置顶状态并限制列表上限。
     */
    suspend fun upsert(
        device: AdbDevice,
        replaceIds: Set<String> = emptySet(),
    ) {
        dataStore.edit { preferences ->
            val current = decodeList(preferences[Keys.Devices])
            val next = mergeRecentDeviceList(current, device, replaceIds, MaxRecentDevices)
            preferences[Keys.Devices] = encodeList(next)
        }
    }

    /** 根据设备 [id] 移除最近连接记录。 */
    suspend fun remove(id: String) {
        dataStore.edit { preferences ->
            val next = decodeList(preferences[Keys.Devices]).filterNot { it.id == id }
            if (next.isEmpty()) {
                preferences.remove(Keys.Devices)
            } else {
                preferences[Keys.Devices] = encodeList(next)
            }
        }
    }

    /** 更新指定设备的自定义别名（最长截断为 40 字符）。 */
    suspend fun updateAlias(id: String, alias: String) {
        val sanitized = alias.trim().take(MaxAliasLength)
        dataStore.edit { preferences ->
            val next =
                decodeList(preferences[Keys.Devices]).map { item ->
                    if (item.id == id) item.copy(alias = sanitized) else item
                }
            preferences[Keys.Devices] = encodeList(next)
        }
    }

    /** 设置指定设备的置顶状态并重新排序。 */
    suspend fun setPinned(id: String, pinned: Boolean) {
        dataStore.edit { preferences ->
            val next =
                decodeList(preferences[Keys.Devices])
                    .map { item -> if (item.id == id) item.copy(pinned = pinned) else item }
                    .sortedByDescending { it.pinned }
            preferences[Keys.Devices] = encodeList(next)
        }
    }

    /** 清空所有最近连接设备记录。 */
    suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.remove(Keys.Devices)
        }
    }

    private fun decodeList(raw: String?): List<AdbDevice> =
        raw.orEmpty()
            .lineSequence()
            .mapNotNull(RecentDeviceCodec::decode)
            .toList()

    private fun encodeList(devices: List<AdbDevice>): String =
        devices.joinToString(separator = "\n", transform = RecentDeviceCodec::encode)

    private object Keys {
        val Devices = stringPreferencesKey("devices")
    }

    internal companion object {
        const val MaxRecentDevices = 16
        private const val MaxAliasLength = 40
    }
}

/**
 * 将新连接的设备 [device] 合并进最近设备列表 [current]，优先继承同 ID（否则继承 [replaceIds] 中旧记录）的别名与置顶状态，
 * 并将连接状态归一化为未连接后按置顶优先截断保留上限。
 */
internal fun mergeRecentDeviceList(
    current: List<AdbDevice>,
    device: AdbDevice,
    replaceIds: Set<String> = emptySet(),
    maxDevices: Int = RecentDeviceStore.MaxRecentDevices,
): List<AdbDevice> {
    val idsToMerge = replaceIds + device.id
    val existing = current.filter { it.id in idsToMerge }
    val primaryExisting = existing.firstOrNull { it.id == device.id }
    val merged =
        device.copy(
            alias =
                device.alias.ifBlank {
                    primaryExisting?.alias?.takeIf(String::isNotBlank)
                        ?: existing.firstNotNullOfOrNull { it.alias.takeIf(String::isNotBlank) }.orEmpty()
                },
            pinned = device.pinned || existing.any { it.pinned },
            connectionState = ConnectionState.Disconnected,
        )
    return (listOf(merged) + current.filterNot { it.id in idsToMerge })
        .sortedByDescending { it.pinned }
        .take(maxDevices)
}

/**
 * 最近设备记录的轻量管道符文本编解码器。
 */
internal object RecentDeviceCodec {
    /** 将 [AdbDevice] 编码为单行转义文本。 */
    fun encode(device: AdbDevice): String =
        listOf(
            escape(device.id),
            escape(device.name),
            escape(device.host),
            device.port.toString(),
            escape(device.alias),
            if (device.pinned) "1" else "0",
        ).joinToString("|")

    /** 从单行文本解码 [AdbDevice]，兼容旧版 4 字段与新版 6 字段格式。 */
    fun decode(value: String): AdbDevice? {
        val parts = value.split("|")
        if (parts.size != 4 && parts.size != 6) return null
        val port = parts[3].toIntOrNull() ?: return null
        val alias = if (parts.size >= 5) unescape(parts[4]) else ""
        val pinned = if (parts.size >= 6) parts[5] == "1" || parts[5].equals("true", ignoreCase = true) else false
        return AdbDevice(
            id = unescape(parts[0]),
            name = unescape(parts[1]),
            host = unescape(parts[2]),
            port = port,
            connectionState = ConnectionState.Disconnected,
            alias = alias,
            pinned = pinned,
        )
    }

    private fun escape(value: String): String =
        value
            .replace("%", "%25")
            .replace("|", "%7C")
            .replace("\n", "%0A")

    private fun unescape(value: String): String =
        value
            .replace("%0A", "\n")
            .replace("%7C", "|")
            .replace("%25", "%")
}
