package com.subtitleedit.mobile.core

/**
 * Advanced SubStation Alpha / SSA (.ass/.ssa) —— 移植自 libse
 * AdvancedSubStationAlpha.cs / SubStationAlpha.cs 的核心规则：
 *  - [Events] 段之前（Script Info、样式表等）原样保留到 sub.header
 *  - Format: 行决定 Dialogue 字段顺序（默认 Layer,Start,End,Style,...,Text）
 *  - 时间 H:MM:SS.cc（厘秒）
 *  - 文本中的 \N 转为换行显示；{\...} 覆盖标记原样保留
 */
object AssFormat : SubtitleFormat {
    const val NAME = "ASS/SSA"
    override val name = NAME
    override val extensions = listOf("ass", "ssa")

    private val defaultEventFields =
        listOf("Layer", "Start", "End", "Style", "Name", "MarginL", "MarginR", "MarginV", "Effect", "Text")

    override fun parse(text: String, sub: Subtitle): Boolean {
        val s = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val lines = s.split('\n')
        val headerSb = StringBuilder()
        var fields = defaultEventFields
        var inEvents = false
        var foundEvents = false

        for (raw in lines) {
            val line = raw.trim()
            when {
                line.equals("[Events]", ignoreCase = true) -> {
                    inEvents = true
                    foundEvents = true
                    headerSb.appendLine("[Events]")
                }
                !inEvents -> headerSb.appendLine(raw)
                line.startsWith("Format:", ignoreCase = true) -> {
                    fields = line.substringAfter(':').split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    sub.eventFormatLine = "Format: ${fields.joinToString(", ")}"
                }
                line.startsWith("Dialogue:", ignoreCase = true) -> {
                    val body = line.substringAfter(':').trim()
                    val parts = body.split(',', limit = fields.size)
                    val iStart = fields.indexOfFirst { it.equals("Start", true) }.coerceAtLeast(0)
                    val iEnd = fields.indexOfFirst { it.equals("End", true) }.coerceAtLeast(1)
                    val iText = fields.indexOfFirst { it.equals("Text", true) }
                        .let { if (it >= 0) it else fields.size - 1 }
                    if (parts.size > iText) {
                        val st = TimeCode.parseAss(parts[iStart])
                        val en = TimeCode.parseAss(parts[iEnd])
                        if (st != null && en != null) {
                            val txt = parts[iText].replace("\\N", "\n").replace("\\n", "\n")
                            sub.paragraphs.add(Paragraph(sub.paragraphs.size + 1, st, en, txt))
                        }
                    }
                }
                // Comment:/Style:/其他 events 段行忽略或保留在 header 之外
            }
        }
        if (sub.paragraphs.isEmpty() && foundEvents) return false
        if (sub.paragraphs.isEmpty()) return false
        sub.header = headerSb.toString().trimEnd('\n')
        sub.formatName = NAME
        return true
    }

    override fun generate(sub: Subtitle): String {
        val sb = StringBuilder()
        val h = sub.header
        if (h != null && h.isNotBlank()) {
            sb.append(h.trimEnd('\n')).append('\n')
            if (!h.trimEnd('\n').contains("[Events]", ignoreCase = true)) {
                sb.append("[Events]\n")
            }
        } else {
            sb.append(defaultHeader())
        }
        val eventLine = sub.eventFormatLine ?: "Format: ${defaultEventFields.joinToString(", ")}"
        if (!sb.contains("Format:", ignoreCase = true)) {
            sb.append(eventLine).append('\n')
        }
        for (p in sub.paragraphs) {
            val text = p.text.replace("\r\n", "\n").replace("\n", "\\N")
            sb.append("Dialogue: 0,")
                .append(p.startTime.toAssString()).append(',')
                .append(p.endTime.toAssString())
                .append(",Default,,0,0,0,,")
                .append(text)
                .append('\n')
        }
        return sb.toString()
    }

    private fun defaultHeader(): String = """
        [Script Info]
        ; Subtitle Edit Mobile 生成
        ScriptType: v4.00+
        PlayResX: 1920
        PlayResY: 1080
        ScaledBorderAndShadow: yes

        [V4+ Styles]
        Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
        Style: Default,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,2,0,2,10,10,10,1

        [Events]
        Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
    """.trimIndent() + "\n"

    /** 提取 ASS 内联 {\an8} 之类的对齐标记，用于手机端叠加显示位置 */
    fun alignmentOf(text: String): Int {
        // 注意：右花括号必须转义，Android(ICU) 的正则不允许出现未转义的 '}'，
        // 否则会在播放字幕叠加时抛 PatternSyntaxException 直接崩溃。
        val m = Regex("""\{\s*\\an([1-9])\s*\}""").find(text) ?: return 2 // 默认底部居中
        return m.groupValues[1].toInt()
    }
}
