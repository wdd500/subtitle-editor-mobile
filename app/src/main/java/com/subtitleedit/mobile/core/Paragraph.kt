package com.subtitleedit.mobile.core

/**
 * 一条字幕（段落）—— 对应 libse 中的 Paragraph 类。
 */
data class Paragraph(
    var number: Int = 1,
    var startTime: TimeCode = TimeCode.ZERO,
    var endTime: TimeCode = TimeCode.ZERO,
    var text: String = ""
) {
    val durationTotalMilliseconds: Long
        get() = endTime.totalMilliseconds - startTime.totalMilliseconds

    fun isOverlapping(other: Paragraph): Boolean =
        startTime.totalMilliseconds < other.endTime.totalMilliseconds &&
                other.startTime.totalMilliseconds < endTime.totalMilliseconds

    fun containsTime(ms: Long): Boolean =
        startTime.totalMilliseconds <= ms && ms <= endTime.totalMilliseconds

    /** 行数（按换行符统计，不含内联标记换行） */
    fun lineCount(): Int = text.split('\n').size

    /** 去除内联标记后的字符数（与 Subtitle Edit 编辑框计数一致的风格） */
    fun charCount(): Int {
        var t = Regex("""\{[^}]*\}""").replace(text, "")
        t = Regex("""</?[biu]>|</?font[^>]*>|\\[Nn]""", RegexOption.IGNORE_CASE).replace(t, "\n")
        return t.replace("\n", "").replace(" ", "").length
    }

    fun copy(): Paragraph = copy(number, startTime.copy(), endTime.copy(), text)
}
