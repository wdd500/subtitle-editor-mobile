package com.subtitleedit.mobile.core

/**
 * SubViewer 1.0 (.sub) —— 移植自 libse SubViewer1.cs：
 *  - [IN] / [Out] 区块标记
 *  - 时间戳 [HH:MM:SS.ff]（两位小数为厘秒），文本行跟随其后
 */
object SubViewerFormat : SubtitleFormat {
    const val NAME = "SubViewer1"
    override val name = NAME
    override val extensions = listOf("sub")

    private val timeRe = Regex("""^\[(\d{1,2}:)?(\d{1,2}):(\d{1,2})[.,](\d{1,3})\]$""")

    override fun parse(text: String, sub: Subtitle): Boolean {
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val m = timeRe.matchEntire(line)
            if (m == null) { i++; continue }
            val tc = TimeCode.parseFlexibleLocal(m)
            i++
            val sb = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank() && !lines[i].trim().startsWith("[")) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(lines[i])
                i++
            }
            if (tc != null) {
                sub.paragraphs.add(
                    Paragraph(sub.paragraphs.size + 1, tc,
                        TimeCode.fromTotalMillis(tc.totalMilliseconds + 2_000), sb.toString())
                )
            }
        }
        // SubViewer 通常只存开始时间：结束时间取下一条开始-1ms 或 +2s
        for (idx in sub.paragraphs.indices) {
            val next = sub.paragraphs.getOrNull(idx + 1)
            if (next != null && next.startTime.totalMilliseconds > sub.paragraphs[idx].startTime.totalMilliseconds) {
                sub.paragraphs[idx].endTime =
                    TimeCode.fromTotalMillis(next.startTime.totalMilliseconds - 1)
            }
        }
        sub.formatName = NAME
        return sub.paragraphs.isNotEmpty()
    }

    private fun TimeCode.Companion.parseFlexibleLocal(m: MatchResult): TimeCode? {
        val h = m.groupValues[1].removeSuffix(":").toIntOrNull() ?: 0
        val min = m.groupValues[2].toInt()
        val sec = m.groupValues[3].toInt()
        var frac = m.groupValues[4].toInt()
        if (m.groupValues[4].length <= 2) frac *= 10 // 厘秒 → 毫秒
        return TimeCode(h, min, sec, frac)
    }

    override fun generate(sub: Subtitle): String {
        val sb = StringBuilder()
        sb.append("[IN]\n")
        sb.append("Using Subviewer version 1.0\n\n")
        for (p in sub.paragraphs) {
            sb.append(p.startTime.toSubViewerString()).append('\n')
            sb.append(p.text.replace("\r\n", "\n"))
            sb.append("\n\n")
        }
        sb.append("[Out]\n")
        return sb.toString()
    }
}

private fun TimeCode.toSubViewerString(): String =
    "[%02d:%02d:%02d.%02d]".format(hours, minutes, seconds, milliseconds / 10)
