package com.subtitleedit.mobile.core

/**
 * WebVTT (.vtt) —— 移植自 libse WebVtt.cs 的核心规则：
 *  - 文件头 WEBVTT（头区块保留到 sub.header，另存时写回）
 *  - NOTE 块跳过；cue 可带标识行
 *  - 时间 HH:MM:SS.mmm，允许省略小时
 */
object WebVttFormat : SubtitleFormat {
    const val NAME = "WebVTT"
    override val name = NAME
    override val extensions = listOf("vtt")

    private val timeToken = """\d{1,3}:\d{1,2}:\d{1,2}\.\d{1,3}|\d{1,2}:\d{1,2}\.\d{1,3}"""
    private val timeLineRe = Regex("""($timeToken)\s*-->\s*($timeToken)(\s+.*)?""")

    override fun parse(text: String, sub: Subtitle): Boolean {
        var s = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val lines = s.split('\n')
        var i = 0

        // 读取头部（WEBVTT 行 + 可选头部字段，直到空行）
        val headerSb = StringBuilder()
        if (i < lines.size && lines[i].trim().startsWith("WEBVTT", ignoreCase = true)) {
            while (i < lines.size && lines[i].isNotBlank()) {
                headerSb.appendLine(lines[i])
                i++
            }
            sub.header = headerSb.toString()
        }

        while (i < lines.size) {
            while (i < lines.size && lines[i].isBlank()) i++
            if (i >= lines.size) break

            // NOTE 块
            if (lines[i].trim().startsWith("NOTE")) {
                while (i < lines.size && lines[i].isNotBlank()) i++
                continue
            }

            var cueId: String? = null
            if (!timeLineRe.containsMatchIn(lines[i])) {
                // 可能是 cue 标识行
                cueId = lines[i].trim()
                i++
                if (i >= lines.size) break
            }
            val m = timeLineRe.find(lines[i])
            if (m == null) { i++; continue }
            val start = TimeCode.parseVtt(m.groupValues[1]) ?: run { i++; continue }
            val end = TimeCode.parseVtt(m.groupValues[2]) ?: run { i++; continue }
            i++
            val sb = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(lines[i])
                i++
            }
            sub.paragraphs.add(Paragraph(cueId?.toIntOrNull() ?: sub.paragraphs.size + 1, start, end, sb.toString()))
        }
        sub.formatName = NAME
        return sub.paragraphs.isNotEmpty()
    }

    override fun generate(sub: Subtitle): String {
        val sb = StringBuilder()
        val h = sub.header
        if (h != null && h.isNotBlank()) {
            sb.append(h.trimEnd('\n')).append('\n').append('\n')
        } else {
            sb.append("WEBVTT\n\n")
        }
        sub.paragraphs.forEachIndexed { index, p ->
            sb.append(index + 1).append('\n')
            sb.append(p.startTime.toVttString())
            sb.append(" --> ")
            sb.append(p.endTime.toVttString())
            sb.append('\n')
            sb.append(p.text.replace("\r\n", "\n"))
            sb.append("\n\n")
        }
        return sb.toString()
    }
}
