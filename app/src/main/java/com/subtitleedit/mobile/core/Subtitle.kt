package com.subtitleedit.mobile.core

/**
 * 字幕文档 —— 对应 libse 中的 Subtitle 类。
 * 保存全部字幕段落、格式名以及（ASS/VTT 的）文件头，以便另存时保留样式定义。
 */
class Subtitle(
    val paragraphs: MutableList<Paragraph> = mutableListOf(),
    var formatName: String = SrtFormat.NAME,
    /** ASS/VTT 等格式的原始文件头（含样式表），保存时原样写回 */
    var header: String? = null,
    /** ASS [Events] 的 Format: 行（字段顺序可能因文件而异） */
    var eventFormatLine: String? = null
) {

    val count: Int get() = paragraphs.size

    /**
     * 当前时间点落在哪一条字幕：取“开始时间 <= timeMs 的最后一条”（二分上界）。
     * 相邻字幕共享边界时间（A.end == B.start）时，确定性地归入后一条 ——
     * 若按“包含即返回”，seek 到 B.start 可能命中 A，导致“上一条/下一条”
     * 导航光标永远卡在边界上。落在两条之间的空隙时同样归入前一条。
     */
    fun indexOfTimeMs(timeMs: Long): Int {
        val list = paragraphs
        if (list.isEmpty()) return -1
        var lo = 0
        var hi = list.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (list[mid].startTime.totalMilliseconds <= timeMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    /** 重新编号（从 1 开始），对应 Subtitle Edit 保存前的 fix 步骤 */
    fun renumber() {
        paragraphs.forEachIndexed { i, p -> p.number = i + 1 }
    }

    /** 按开始时间排序并编号 —— 对应 libse Subtitle.Sort / FixNer */
    fun sortAndFix() {
        paragraphs.sortBy { it.startTime.totalMilliseconds }
        renumber()
    }

    /** 修复常见错误：开始>=结束 时给 1 秒最小时长；空文本保留（与 SE 行为一致，仅提示） */
    fun fixCommonErrors() {
        var fixed = 0
        for (p in paragraphs) {
            if (p.startTime.totalMilliseconds >= p.endTime.totalMilliseconds) {
                p.endTime = TimeCode.fromTotalMillis(p.startTime.totalMilliseconds + 1_000)
                fixed++
            }
        }
        sortAndFix()
        fixedOverlaps()
    }

    /** 与下一条重叠时，把本条结束时间收缩到下一条开始时间 */
    fun fixedOverlaps() {
        for (i in 0 until paragraphs.size - 1) {
            val a = paragraphs[i]
            val b = paragraphs[i + 1]
            if (a.endTime.totalMilliseconds > b.startTime.totalMilliseconds &&
                a.startTime.totalMilliseconds < b.startTime.totalMilliseconds
            ) {
                a.endTime = TimeCode.fromTotalMillis(b.startTime.totalMilliseconds - 1)
            }
        }
    }

    fun totalDurationMs(): Long =
        if (paragraphs.isEmpty()) 0
        else paragraphs.maxOf { it.endTime.totalMilliseconds } - paragraphs.minOf { it.startTime.totalMilliseconds }

    fun copy(): Subtitle = Subtitle(
        paragraphs = paragraphs.map { it.copy() }.toMutableList(),
        formatName = formatName,
        header = header,
        eventFormatLine = eventFormatLine
    )

    companion object {
        const val MAX_HISTORY = 60
    }
}
