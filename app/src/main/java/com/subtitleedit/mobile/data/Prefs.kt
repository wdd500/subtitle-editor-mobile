package com.subtitleedit.mobile.data

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.subtitleedit.mobile.core.FavoriteFolder
import com.subtitleedit.mobile.core.FavoriteMemory
import com.subtitleedit.mobile.core.ListColumns
import com.subtitleedit.mobile.core.ReadingMemory
import com.subtitleedit.mobile.core.ReadingPosition
import com.subtitleedit.mobile.core.RecentItem
import com.subtitleedit.mobile.core.RecentMemory

/**
 * 偏好设置：字号、主题、自动滚动、帧率、最近打开、收藏的常用文件夹（含持久化 SAF 授权）、阅读位置记忆。
 */
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("se_mobile_prefs", Context.MODE_PRIVATE)

    init {
        // 1.8 起彻底不做“记住上次浏览的文件夹”（各家 ROM 的选择器会忽略起始位置，实测不可控）。
        // 老版本写过的这两项留着也没人读，顺手清掉，避免设置里出现看不懂的数据。
        if (sp.contains("last_folder") || sp.contains("seed_form")) {
            sp.edit().remove("last_folder").remove("seed_form").apply()
        }
    }

    var listFontSp: Float
        get() = sp.getFloat("list_font", 15f)
        set(v) = sp.edit().putFloat("list_font", v).apply()

    var overlayFontSp: Float
        get() = sp.getFloat("overlay_font", 20f)
        set(v) = sp.edit().putFloat("overlay_font", v).apply()

    var autoScroll: Boolean
        get() = sp.getBoolean("auto_scroll", true)
        set(v) = sp.edit().putBoolean("auto_scroll", v).apply()

    /** 帧率，用于“按帧微调”按钮（默认 25，与 PAL 视频一致） */
    var fps: Double
        get() = sp.getFloat("fps", 25f).toDouble()
        set(v) = sp.edit().putFloat("fps", v.toFloat()).apply()

    /** 0=跟随系统 1=浅色 2=深色 */
    var themeMode: Int
        get() = sp.getInt("theme", 0)
        set(v) = sp.edit().putInt("theme", v).apply()

    /** 编辑开始时间时是否联动结束时间（保持时长不变） */
    var keepTime: Boolean
        get() = sp.getBoolean("keep_time", false)
        set(v) = sp.edit().putBoolean("keep_time", v).apply()

    /** 是否在视频画面上叠加显示字幕 */
    var overlayVisible: Boolean
        get() = sp.getBoolean("overlay_visible", true)
        set(v) = sp.edit().putBoolean("overlay_visible", v).apply()

    /** 是否显示视频下方的字幕控制区（进度条 + 播放/上一条/下一条） */
    var controlsVisible: Boolean
        get() = sp.getBoolean("controls_visible", true)
        set(v) = sp.edit().putBoolean("controls_visible", v).apply()

    /** 超长字幕是否自动增高显示全文（关闭则固定折叠为两行 + 省略号） */
    var expandLongCues: Boolean
        get() = sp.getBoolean("expand_long_cues", true)
        set(v) = sp.edit().putBoolean("expand_long_cues", v).apply()

    // ---- 字幕列表列显隐（序号 / 开始时间 / 结束时间 / 时长）----

    var colIndex: Boolean
        get() = sp.getBoolean("col_index", true)
        set(v) = sp.edit().putBoolean("col_index", v).apply()

    var colStart: Boolean
        get() = sp.getBoolean("col_start", true)
        set(v) = sp.edit().putBoolean("col_start", v).apply()

    var colEnd: Boolean
        get() = sp.getBoolean("col_end", true)
        set(v) = sp.edit().putBoolean("col_end", v).apply()

    var colDuration: Boolean
        get() = sp.getBoolean("col_duration", true)
        set(v) = sp.edit().putBoolean("col_duration", v).apply()

    fun columns(): ListColumns = ListColumns(colIndex, colStart, colEnd, colDuration)

    fun setColumns(c: ListColumns) {
        colIndex = c.showIndex
        colStart = c.showStart
        colEnd = c.showEnd
        colDuration = c.showDuration
    }

    // ---- 最近打开（历史记录）----

    /** 全部历史记录原始内容（不去重、不带阅读位置），供上层增删改后再写回 */
    private fun recentRaw(): List<RecentItem> =
        RecentMemory.decodeAll(sp.getStringSet("recent", emptySet())!!)

    /** 列表显示用的最近记录：按打开时间从新到旧，带上记住的阅读位置 */
    fun recentFiles(): List<RecentItem> {
        val positions = readingPositions()
        return RecentMemory.sortAndCap(recentRaw()).map { it.copy(position = positions[it.uriString]) }
    }

    fun addRecent(uri: Uri, name: String, isSubtitle: Boolean, now: Long = System.currentTimeMillis()) {
        val items = RecentMemory.add(recentRaw(), RecentItem(uri.toString(), name, isSubtitle, now))
        sp.edit().putStringSet("recent", RecentMemory.encodeAll(items)).apply()
    }

    /**
     * 一条失效的历史记录换到新地址（同一个文件从收藏目录里重新连上时用它）；
     * 同时把阅读位置搬到新地址，这样“继续上次浏览”不会因为换了个写法而丢。
     */
    fun replaceRecentUri(oldUriString: String, newUriString: String, now: Long = System.currentTimeMillis()) {
        if (oldUriString == newUriString) return
        val items = RecentMemory.replaceUri(recentRaw(), oldUriString, newUriString, now)
        sp.edit().putStringSet("recent", RecentMemory.encodeAll(items)).apply()
        copyReadingPosition(oldUriString, newUriString)
    }

    /** 删掉单独一条历史记录（打不开的旧记录可以逐条清掉，不用全清） */
    fun removeRecent(uriString: String) {
        val items = recentRaw().filterNot { it.uriString == uriString }
        sp.edit().putStringSet("recent", RecentMemory.encodeAll(items)).apply()
        clearReadingPosition(uriString)
    }

    fun clearRecent() = sp.edit().remove("recent").apply()

    // ---- 收藏的常用文件夹（快速访问）----

    /** 收藏列表：按加入时间从新到旧 */
    fun favoriteFolders(): List<FavoriteFolder> =
        FavoriteMemory.decodeAll(sp.getStringSet(KEY_FAVORITES, emptySet())!!)

    /** 收藏一个目录；返回替换后的完整列表（调用方据此判断该目录的授权是否要保留） */
    fun addFavoriteFolder(folder: FavoriteFolder): List<FavoriteFolder> {
        val next = FavoriteMemory.add(favoriteFolders(), folder)
        sp.edit().putStringSet(KEY_FAVORITES, FavoriteMemory.encodeAll(next)).apply()
        return next
    }

    /** 取消收藏一个目录；返回剩余的收藏（调用方据此决定是否收回该目录的访问授权） */
    fun removeFavoriteFolder(treeUri: String): List<FavoriteFolder> {
        val next = FavoriteMemory.remove(favoriteFolders(), treeUri)
        sp.edit().putStringSet(KEY_FAVORITES, FavoriteMemory.encodeAll(next)).apply()
        return next
    }

    fun clearFavoriteFolders() = sp.edit().remove(KEY_FAVORITES).apply()

    // ---- 阅读位置记忆（每个字幕文件记住最后一次浏览到的行）----

    /** 是否记忆阅读位置（关闭后不再写入，也不会自动跳转） */
    var rememberPosition: Boolean
        get() = sp.getBoolean("remember_position", true)
        set(v) = sp.edit().putBoolean("remember_position", v).apply()

    private fun readingPositions(): Map<String, ReadingPosition> =
        sp.getStringSet(KEY_POSITIONS, emptySet())!!.mapNotNull { ReadingMemory.decode(it) }.toMap()

    fun readingPosition(uriString: String): ReadingPosition? = readingPositions()[uriString]

    /** 已记住阅读位置的文件数量（设置面板显示用） */
    fun readingPositionCount(): Int = sp.getStringSet(KEY_POSITIONS, emptySet())!!.size

    /** 记录（或更新）某字幕文件的阅读位置；关闭记忆时不写入 */
    fun saveReadingPosition(uriString: String, pos: ReadingPosition) {
        if (!rememberPosition) return
        val set = HashSet(sp.getStringSet(KEY_POSITIONS, emptySet())!!)
        set.removeAll { ReadingMemory.decode(it)?.first == uriString }
        set.add(ReadingMemory.encode(uriString, pos))
        val trimmed = if (set.size > 40) set.sortedByDescending { it }.take(40).toSet() else set
        sp.edit().putStringSet(KEY_POSITIONS, trimmed).apply()
    }

    /** 换地址后把记忆挪过去（最近记录从失效地址换成收藏目录里的地址） */
    fun copyReadingPosition(fromUriString: String, toUriString: String) {
        val pos = readingPosition(fromUriString) ?: return
        saveReadingPosition(toUriString, pos)
        clearReadingPosition(fromUriString)
    }

    fun clearReadingPosition(uriString: String) {
        val set = HashSet(sp.getStringSet(KEY_POSITIONS, emptySet())!!)
        if (set.removeAll { ReadingMemory.decode(it)?.first == uriString }) {
            sp.edit().putStringSet(KEY_POSITIONS, set).apply()
        }
    }

    fun clearReadingPositions() = sp.edit().remove(KEY_POSITIONS).apply()

    companion object {
        private const val KEY_POSITIONS = "reading_positions"
        private const val KEY_FAVORITES = "favorite_folders"

        fun parseUri(s: String): Uri = s.toUri()
    }
}
