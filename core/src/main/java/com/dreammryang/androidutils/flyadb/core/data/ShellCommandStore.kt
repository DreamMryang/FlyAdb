package com.dreammryang.androidutils.flyadb.core.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen

private val Context.shellCommandDataStore by preferencesDataStore(name = "shell_commands")

/**
 * 终端常用命令书签模型。
 *
 * @property id 书签唯一 ID。
 * @property label 书签展示名称（可为空，为空时回退显示命令本身）。
 * @property command 命令正文。
 * @property fastboot 是否为 Fastboot 模式专属命令。
 */
data class ShellBookmark(
    val id: String,
    val label: String,
    val command: String,
    val fastboot: Boolean = false,
) {
    /** 优先展示用户自定义名称，否则回退显示命令文本。 */
    val displayLabel: String
        get() = label.trim().ifEmpty { command }
}

/**
 * 终端命令书签及 ADB / Fastboot 历史记录持久化仓库。
 */
class ShellCommandStore(context: Context) {
    private val dataStore = context.applicationContext.shellCommandDataStore

    private val rawData =
        dataStore.data
            .retryWhen { throwable, _ -> StorageReadErrors.awaitRetry("shell_commands", throwable) }
            .onEach { StorageReadErrors.recovered("shell_commands") }

    /** 已保存的命令书签列表流。 */
    val bookmarks: Flow<List<ShellBookmark>> =
        rawData.map { preferences -> decodeBookmarks(preferences[Keys.Bookmarks]) }

    /** ADB Shell 历史命令流（按最近使用倒序）。 */
    val adbHistory: Flow<List<String>> =
        rawData.map { preferences -> decodeHistory(preferences[Keys.AdbHistory]) }

    /** Fastboot 历史命令流（按最近使用倒序）。 */
    val fastbootHistory: Flow<List<String>> =
        rawData.map { preferences -> decodeHistory(preferences[Keys.FastbootHistory]) }

    /**
     * 新增或更新一条命令书签，上限保留 [MaxBookmarks] 条。
     */
    suspend fun upsertBookmark(
        label: String,
        command: String,
        fastboot: Boolean,
        existingId: String? = null,
    ) {
        val trimmedCommand = command.trim()
        if (trimmedCommand.isEmpty()) return
        val sanitizedLabel = label.trim().take(MaxLabelLength)
        dataStore.edit { preferences ->
            val current = decodeBookmarks(preferences[Keys.Bookmarks])
            val matchedId =
                existingId ?: current.firstOrNull {
                    it.fastboot == fastboot && it.command == trimmedCommand
                }?.id
            val updated =
                if (matchedId != null) {
                    val target =
                        ShellBookmark(
                            id = matchedId,
                            label = sanitizedLabel,
                            command = trimmedCommand,
                            fastboot = fastboot,
                        )
                    if (existingId != null) {
                        current.map { if (it.id == matchedId) target else it }
                    } else {
                        listOf(target) + current.filterNot { it.id == matchedId }
                    }
                } else {
                    val created =
                        ShellBookmark(
                            id = UUID.randomUUID().toString(),
                            label = sanitizedLabel,
                            command = trimmedCommand,
                            fastboot = fastboot,
                        )
                    listOf(created) + current
                }.take(MaxBookmarks)
            preferences[Keys.Bookmarks] = encodeBookmarks(updated)
        }
    }

    /** 根据 [id] 删除一条命令书签。 */
    suspend fun removeBookmark(id: String) {
        dataStore.edit { preferences ->
            val next = decodeBookmarks(preferences[Keys.Bookmarks]).filterNot { it.id == id }
            if (next.isEmpty()) {
                preferences.remove(Keys.Bookmarks)
            } else {
                preferences[Keys.Bookmarks] = encodeBookmarks(next)
            }
        }
    }

    /** 按 [orderedIds] 顺序更新指定模式书签的自定义排列顺序。 */
    suspend fun reorderBookmarks(orderedIds: List<String>, fastboot: Boolean) {
        if (orderedIds.isEmpty()) return
        dataStore.edit { preferences ->
            val current = decodeBookmarks(preferences[Keys.Bookmarks])
            val next = reorderBookmarkList(current, orderedIds, fastboot)
            if (next != current) {
                preferences[Keys.Bookmarks] = encodeBookmarks(next)
            }
        }
    }

    /** 记录一条执行过的命令到对应模式的历史记录顶部，自动去重并保留最近 [MaxHistory] 条。 */
    suspend fun recordHistory(command: String, fastboot: Boolean) {
        val trimmed = command.trim()
        if (trimmed.isEmpty()) return
        val key = if (fastboot) Keys.FastbootHistory else Keys.AdbHistory
        dataStore.edit { preferences ->
            val current = decodeHistory(preferences[key])
            val next = (listOf(trimmed) + current.filterNot { it == trimmed }).take(MaxHistory)
            preferences[key] = encodeHistory(next)
        }
    }

    /** 从对应模式的历史记录中移除指定命令。 */
    suspend fun removeHistory(command: String, fastboot: Boolean) {
        val key = if (fastboot) Keys.FastbootHistory else Keys.AdbHistory
        dataStore.edit { preferences ->
            val next = decodeHistory(preferences[key]).filterNot { it == command }
            if (next.isEmpty()) {
                preferences.remove(key)
            } else {
                preferences[key] = encodeHistory(next)
            }
        }
    }

    /** 清空指定模式的全部历史命令。 */
    suspend fun clearHistory(fastboot: Boolean) {
        val key = if (fastboot) Keys.FastbootHistory else Keys.AdbHistory
        dataStore.edit { preferences -> preferences.remove(key) }
    }

    private fun decodeBookmarks(raw: String?): List<ShellBookmark> =
        raw.orEmpty()
            .lineSequence()
            .mapNotNull(ShellCommandCodec::decodeBookmark)
            .toList()

    private fun encodeBookmarks(items: List<ShellBookmark>): String =
        items.joinToString(separator = "\n", transform = ShellCommandCodec::encodeBookmark)

    private fun decodeHistory(raw: String?): List<String> =
        raw.orEmpty()
            .lineSequence()
            .filter { it.isNotBlank() }
            .map(ShellCommandCodec::unescape)
            .toList()

    private fun encodeHistory(items: List<String>): String =
        items.joinToString(separator = "\n", transform = ShellCommandCodec::escape)

    private object Keys {
        val Bookmarks = stringPreferencesKey("bookmarks")
        val AdbHistory = stringPreferencesKey("adb_history")
        val FastbootHistory = stringPreferencesKey("fastboot_history")
    }

    internal companion object {
        const val MaxBookmarks = 50
        const val MaxHistory = 30
        private const val MaxLabelLength = 36
    }
}

/**
 * 按 [orderedIds] 重排指定模式（ADB 或 Fastboot）的书签列表，保留另一模式书签的相对位置。
 */
fun reorderBookmarkList(
    current: List<ShellBookmark>,
    orderedIds: List<String>,
    fastboot: Boolean,
): List<ShellBookmark> {
    if (orderedIds.isEmpty()) return current
    val modeItems = current.filter { it.fastboot == fastboot }
    if (modeItems.size <= 1) return current
    val byId = modeItems.associateBy { it.id }
    val seen = HashSet<String>(orderedIds.size)
    val reorderedMode = buildList(modeItems.size) {
        for (id in orderedIds) {
            if (seen.add(id)) {
                byId[id]?.let(::add)
            }
        }
        for (item in modeItems) {
            if (item.id !in seen) {
                add(item)
            }
        }
    }
    var modeIndex = 0
    return current.map { item ->
        if (item.fastboot == fastboot) reorderedMode[modeIndex++] else item
    }
}

/**
 * 终端书签与历史记录单行编解码器。
 */
internal object ShellCommandCodec {
    /** 将 [ShellBookmark] 编码为管道符分隔的单行字符串。 */
    fun encodeBookmark(item: ShellBookmark): String =
        listOf(
            escape(item.id),
            escape(item.label),
            escape(item.command),
            if (item.fastboot) "1" else "0",
        ).joinToString("|")

    /** 从单行字符串解码 [ShellBookmark]，命令为空或格式不匹配时返回 `null`。 */
    fun decodeBookmark(raw: String): ShellBookmark? {
        val parts = raw.split("|")
        if (parts.size != 4) return null
        val command = unescape(parts[2]).trim()
        if (command.isEmpty()) return null
        return ShellBookmark(
            id = unescape(parts[0]),
            label = unescape(parts[1]),
            command = command,
            fastboot = parts[3] == "1",
        )
    }

    /** 转义换行与分隔符以安全存储于单行文本中。 */
    fun escape(value: String): String =
        value
            .replace("%", "%25")
            .replace("|", "%7C")
            .replace("\n", "%0A")
            .replace("\r", "%0D")

    /** 还原转义字符。 */
    fun unescape(value: String): String =
        value
            .replace("%0D", "\r")
            .replace("%0A", "\n")
            .replace("%7C", "|")
            .replace("%25", "%")
}
