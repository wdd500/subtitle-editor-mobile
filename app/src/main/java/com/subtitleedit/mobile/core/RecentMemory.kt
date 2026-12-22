package com.subtitleedit.mobile.core

/**
 * “最近打开 / 历史记录”的一条记录（纯字符串序列化，可单元测试）。
 *
 * 存四段：文件地址、显示名、类型（字幕/视频）、打开时间。
 * 旧版本（1.7 及之前）只存三段、也没有时间，所以列表是按文件名排的；
 * 现在按**最近打开的时间**排，并把旧记录读进来（时间记 0，排在最后）。
 */
data class RecentItem(
    val uriString: String,
    val name: String,
    val isSubtitle: Boolean,
    val openedAt: Long,
    /** 上次浏览到的位置（仅字幕文件可能有；没有记忆则为 null） */
    val position: ReadingPosition? = null
) {
    val typeTag: String get() = if (isSubtitle) "s" else "v"
}

object RecentMemory {

    /** 字段分隔符：不可打印的 SOH */
    private val SEP: String = Char(1).toString()

    /** 列表最多显示多少条、最多存多少条 */
    const val MAX = 16

    fun encode(uri: String, name: String, isSubtitle: Boolean, openedAt: Long): String =
        listOf(uri, name, if (isSubtitle) "s" else "v", openedAt.toString()).joinToString(SEP)

    /** 解析一行；四段是新格式，三段是 1.7 及之前的旧记录（时间按 0 处理） */
    fun decode(line: String): RecentItem? {
        val parts = line.split(SEP)
        if (parts.size < 3) return null
        val uri = parts[0].takeIf { it.isNotBlank() } ?: return null
        val at = parts.getOrNull(3)?.toLongOrNull() ?: 0L
        return RecentItem(uri, parts[1], parts[2] == "s", at)
    }

    fun decodeAll(lines: Collection<String>): List<RecentItem> =
        lines.mapNotNull { decode(it) }

    fun encodeAll(items: List<RecentItem>): Set<String> =
        items.map { encode(it.uriString, it.name, it.isSubtitle, it.openedAt) }.toSet()

    /** 按打开时间从新到旧排，同一文件只留最新一条，并按 [MAX] 截断 */
    fun sortAndCap(items: List<RecentItem>, max: Int = MAX): List<RecentItem> =
        items.sortedWith(
            compareByDescending<RecentItem> { it.openedAt }.thenByDescending { it.name }
        ).distinctBy { it.uriString }.take(max)

    /** 新打开一个文件：同一个地址的旧记录被顶到最前 */
    fun add(items: List<RecentItem>, item: RecentItem): List<RecentItem> =
        sortAndCap(items.filterNot { it.uriString == item.uriString } + item)

    /**
     * 把一条失效的记录换成新的地址（名字不变，时间刷成现在）：
     * 用户从收藏的目录里重新连上同一个文件时用，历史不会因为失效而丢。
     */
    fun replaceUri(
        items: List<RecentItem>,
        oldUriString: String,
        newUriString: String,
        now: Long
    ): List<RecentItem> {
        val old = items.firstOrNull { it.uriString == oldUriString } ?: return items
        val moved = old.copy(uriString = newUriString, openedAt = now)
        return sortAndCap(items.filterNot { it.uriString == oldUriString } + moved)
    }
}
