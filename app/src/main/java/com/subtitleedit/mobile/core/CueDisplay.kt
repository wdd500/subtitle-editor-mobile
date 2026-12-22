package com.subtitleedit.mobile.core

/**
 * 字幕列表的列显隐配置 —— 对应桌面版 Subtitle Edit 中
 * “字幕网格 (SubtitleListView) 可自定义显示哪些列”的行为，
 * 移动端因为宽度有限，把 序号 / 开始 / 结束 / 时长 做成可开关项。
 */
data class ListColumns(
    val showIndex: Boolean = true,
    val showStart: Boolean = true,
    val showEnd: Boolean = true,
    val showDuration: Boolean = true
) {
    /** 时间行是否需要渲染（三者全隐藏时整行不显示，列表退化为“只看文本”） */
    val hasTimeRow: Boolean
        get() = showStart || showEnd || showDuration

    companion object {
        val ALL = ListColumns()
        val TEXT_ONLY = ListColumns(showStart = true, showEnd = false, showDuration = false)
    }
}

/**
 * 一条字幕在列表中的显示拆分（纯函数，便于单元测试）。
 * 输出“令牌”而不是整串文本，UI 用 FlowRow 排版，窄屏可自动换行不裁剪。
 */
enum class TokenKind { TIME, ARROW, SEP, DURATION }

data class TimeToken(val kind: TokenKind, val text: String)

object CueDisplay {

    /** 时间行令牌序列：开始 → 结束 · 时长（按列显隐裁剪） */
    fun timeTokens(p: Paragraph, c: ListColumns): List<TimeToken> {
        val out = ArrayList<TimeToken>(5)
        if (c.showStart) out += TimeToken(TokenKind.TIME, p.startTime.toString())
        if (c.showEnd) {
            if (c.showStart) out += TimeToken(TokenKind.ARROW, "→")
            out += TimeToken(TokenKind.TIME, p.endTime.toString())
        }
        if (c.showDuration) {
            if (out.isNotEmpty()) out += TimeToken(TokenKind.SEP, "·")
            out += TimeToken(TokenKind.DURATION, formatDuration(p.durationTotalMilliseconds))
        }
        return out
    }

    /** 纯文本形式（用于标题/提示/测试断言） */
    fun timeLine(p: Paragraph, c: ListColumns): String =
        timeTokens(p, c).joinToString(" ") { it.text }

    /** 序号列文本；隐藏时返回空串 */
    fun indexText(p: Paragraph, c: ListColumns): String =
        if (c.showIndex) p.number.toString() else ""

    fun formatDuration(ms: Long): String = "%.2fs".format(ms / 1000.0)

    /** 短时钟格式：不足 1 小时显示 MM:SS，否则 HH:MM:SS（用于阅读位置提示） */
    fun formatClock(ms: Long): String {
        val total = (if (ms < 0) -ms else ms) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
}
