package com.subtitleedit.mobile.core

import kotlin.math.abs

/**
 * 阅读位置记忆 —— 对应桌面版 Subtitle Edit 中
 * “记住上次打开该文件时读到的字幕行 (previousLine)” 的行为。
 *
 * 保存四样东西：列表中的行号、该行内的像素偏移、该行的开始时间锚点、
 * 以及当时文件的字幕总数。字幕总数 + 时间锚点让记忆在“文件后来被编辑过”
 * 的情况下依然能落到正确的一行（见 ReadingMemory.resolve）。
 */
data class ReadingPosition(
    val cueIndex: Int,
    val scrollOffset: Int,
    val anchorStartMs: Long,
    val totalCues: Int,
    val updatedAt: Long
) {
    /** 人类可读的定位描述，用于最近文件列表与打开后的提示 */
    fun describe(): String = buildString {
        append("上次读到 #").append(cueIndex + 1)
        if (anchorStartMs > 0) {
            append(" · ")
            append(CueDisplay.formatClock(anchorStartMs))
        }
    }
}

/**
 * 阅读位置的序列化 + “重新定位”纯函数：不依赖 Android，可直接单元测试。
 */
object ReadingMemory {

    /** 字段分隔符：不可打印的 SOH，避免与 URI 中的字符冲突 */
    private val SEP: String = Char(1).toString()

    /** 单行序列化：uri + index + offset + anchorMs + totalCues + updatedAt */
    fun encode(uri: String, p: ReadingPosition): String = listOf(
        uri,
        p.cueIndex.toString(),
        p.scrollOffset.toString(),
        p.anchorStartMs.toString(),
        p.totalCues.toString(),
        p.updatedAt.toString()
    ).joinToString(SEP)

    /** 解析一行，返回 (uri, 位置)；格式不合返回 null */
    fun decode(line: String): Pair<String, ReadingPosition>? {
        val parts = line.split(SEP)
        if (parts.size != 6) return null
        val index = parts[1].toIntOrNull() ?: return null
        val offset = parts[2].toIntOrNull() ?: return null
        val anchor = parts[3].toLongOrNull() ?: return null
        val total = parts[4].toIntOrNull() ?: return null
        val updated = parts[5].toLongOrNull() ?: return null
        return parts[0] to ReadingPosition(index, offset.coerceAtLeast(0), anchor, total, updated)
    }

    /**
     * 把记忆里的行号映射到“当前这份字幕”的真实行号：
     *  1) 字幕条数没变 → 结构没动过（改文本、整体平移都不影响行号），直接用行号；
     *  2) 条数变了（插入/删除过）→ 按开始时间锚点找最接近的一条；
     *  3) 没有锚点或行号越界 → 退化为列表开头，让用户从头看。
     */
    fun resolve(pos: ReadingPosition, paragraphs: List<Paragraph>): Int {
        if (paragraphs.isEmpty()) return -1
        val indexValid = pos.cueIndex in paragraphs.indices
        if (indexValid && pos.totalCues == paragraphs.size) return pos.cueIndex
        if (pos.anchorStartMs > 0) {
            var best = 0
            var bestDiff = Long.MAX_VALUE
            paragraphs.forEachIndexed { i, p ->
                val d = abs(p.startTime.totalMilliseconds - pos.anchorStartMs)
                if (d < bestDiff) {
                    bestDiff = d
                    best = i
                }
            }
            return best
        }
        return if (indexValid) pos.cueIndex else 0
    }
}
