package com.subtitleedit.mobile.core

/**
 * 内联标记处理与大小写转换 —— 对应 libse 的 Utilities.RemoveHtmlTags /
 * subRipTagToHtml 以及 Edit → 大小写转换功能。
 */
object TextFormatting {

    private val assOverrideRe = Regex("""\{[^{}]*\}""")
    private val htmlTagRe = Regex("""</?(?:i|b|u|font|c|v)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val assLineBreakRe = Regex("""\\[Nn]""")

    /** 去掉所有内联标记，得到纯文本（列表预览/搜索用） */
    fun stripMarkup(text: String): String =
        assLineBreakRe.replace(assOverrideRe.replace(text, " "), "\n").let { htmlTagRe.replace(it, "") }

    /** 列表中的一行预览：压缩空白 */
    fun oneLinePreview(text: String): String =
        stripMarkup(text).replace('\n', ' ').replace(Regex("""\s{2,}"""), " ").trim()

    /**
     * 视频叠加显示用的行列表：SRT 的 <i>/<b> 转成样式由 UI 决定，这里只做纯文本行。
     * ASS {\an8} 之类由 AssFormat.alignmentOf 单独处理。
     */
    fun displayLines(text: String): List<String> =
        stripMarkup(text).split('\n').map { it.trimEnd() }.filter { it.isNotBlank() }

    /** SRT 风格标签包裹选区（对应 SE 编辑工具栏 B/I/U 按钮） */
    fun wrapSelection(text: String, start: Int, end: Int, tag: String): String {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        return text.substring(0, s) + "<$tag>" + text.substring(s, e) + "</$tag>" + text.substring(e)
    }

    enum class CasingMode { UPPERCASE, LOWERCASE, SENTENCE }

    /** 逐行大小写转换（CJK 文本不受影响）—— 对应 SE 的 MakeUppercase/MakeLowercase/MakeSentenceCase */
    fun changeCasing(text: String, mode: CasingMode): String = when (mode) {
        CasingMode.UPPERCASE -> text.uppercase()
        CasingMode.LOWERCASE -> text.lowercase()
        CasingMode.SENTENCE -> sentenceCase(text)
    }

    private fun sentenceCase(text: String): String {
        val sb = StringBuilder(text.lowercase())
        var atLineStart = true
        var afterSentence = false
        for (i in sb.indices) {
            val c = sb[i]
            if (c == '\n') { atLineStart = true; continue }
            if (c == '.' || c == '!' || c == '?') { afterSentence = true; continue }
            if (Character.isLetter(c) && (atLineStart || afterSentence)) {
                sb[i] = Character.toUpperCase(c)
                atLineStart = false
                afterSentence = false
            } else if (!c.isWhitespace()) {
                atLineStart = false
            }
        }
        return sb.toString()
    }
}
