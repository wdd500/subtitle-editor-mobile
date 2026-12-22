package com.subtitleedit.mobile.core

/**
 * SubRip (.srt) —— 移植自 libse/src/Srt.cs 的核心规则：
 *  - 序号行可选、时间行分隔符宽容（-->、-- >、->、==）
 *  - 毫秒允许 , 或 . 分隔，1~3 位
 *  - 多行文本保留；块与块之间以空行分隔
 */
object SrtFormat : SubtitleFormat {
    const val NAME = "SubRip"
    override val name = NAME
    override val extensions = listOf("srt")

    private val timeToken = """\d{1,3}:\d{1,2}:\d{1,2}[.,:]\d{1,3}"""
    private val timeLineRe = Regex(
        """($timeToken)\s*(?:-{1,2}>{1,2}|=+>|→)\s*($timeToken)"""
    )

    override fun parse(text: String, sub: Subtitle): Boolean {
        var s = text.removePrefix("\uFEFF")
        s = s.replace("\r\n", "\n").replace('\r', '\n')
        val lines = s.split('\n')
        var i = 0
        while (i < lines.size) {
            while (i < lines.size && lines[i].isBlank()) i++
            if (i >= lines.size) break

            var number: Int? = null
            val trimmed = lines[i].trim()
            if (trimmed.matches(Regex("""\d+"""))) {
                number = trimmed.toInt()
                i++
            }
            if (i >= lines.size) break

            val m = timeLineRe.find(lines[i])
            if (m == null) {
                // 容错：没有有效时间行，跳过该行（SE 会做更复杂的修复，这里保持简单可预期）
                i++
                continue
            }
            val start = TimeCode.parseSrtLine(m.groupValues[1]) ?: run { i++; continue }
            val end = TimeCode.parseSrtLine(m.groupValues[2]) ?: run { i++; continue }
            i++

            val sb = StringBuilder()
            while (i < lines.size && lines[i].isNotBlank()) {
                // 防止把下一条的序号行并入文本
                if (sb.isNotEmpty() && lines[i].trim().matches(Regex("""\d+""")) &&
                    i + 1 < lines.size && timeLineRe.containsMatchIn(lines[i + 1])
                ) break
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(lines[i])
                i++
            }
            sub.paragraphs.add(
                Paragraph(number ?: (sub.paragraphs.size + 1), start, end, sb.toString())
            )
        }
        sub.formatName = NAME
        return sub.paragraphs.isNotEmpty()
    }

    override fun generate(sub: Subtitle): String {
        val sb = StringBuilder()
        sub.paragraphs.forEachIndexed { index, p ->
            sb.append(index + 1).append('\n')
            sb.append(p.startTime.toSrtString())
            sb.append(" --> ")
            sb.append(p.endTime.toSrtString())
            sb.append('\n')
            sb.append(p.text.replace("\r\n", "\n"))
            sb.append("\n\n")
        }
        return sb.toString()
    }
}
