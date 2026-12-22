package com.subtitleedit.mobile.core

/**
 * 字幕时间码 —— 对应 Subtitle Edit 核心库 (libse) 中的 TimeCode 结构。
 * 内部以“时/分/秒/毫秒”保存，并可无损换算为总毫秒数。
 */
data class TimeCode(
    var hours: Int = 0,
    var minutes: Int = 0,
    var seconds: Int = 0,
    var milliseconds: Int = 0
) : Comparable<TimeCode> {

    val totalMilliseconds: Long
        get() = hours * 3_600_000L + minutes * 60_000L + seconds * 1_000L + milliseconds

    fun isNegative(): Boolean = totalMilliseconds < 0

    companion object {
        val ZERO = TimeCode()

        fun fromTotalMillis(ms: Long): TimeCode {
            val neg = ms < 0
            val abs = if (neg) -ms else ms
            var rest = abs
            val h = rest / 3_600_000
            rest -= h * 3_600_000
            val m = rest / 60_000
            rest -= m * 60_000
            val s = rest / 1_000
            val mil = (rest - s * 1_000).toInt()
            val tc = TimeCode(h.toInt(), m.toInt(), s.toInt(), mil)
            return if (neg) TimeCode(-h.toInt(), -m.toInt(), -s.toInt(), -mil) else tc
        }

        /**
         * SRT 风格：HH:MM:SS,mmm（宽容处理 . 分隔、2 位小时、1~3 位毫秒）
         * 移植自 libse Srt.cs 的解析容错规则。
         */
        fun parseSrtLine(text: String): TimeCode? = parseFlexible(text)

        /** VTT 风格：HH:MM:SS.mmm，允许省略小时 (MM:SS.mmm) */
        fun parseVtt(text: String): TimeCode? = parseFlexible(text.trim())

        /**
         * ASS/SSA 风格：H:MM:SS.cc（厘秒），也容忍 H:MM:SS.cc.mmm 的写法
         * 移植自 libse AdvancedSubStationAlpha.cs。
         */
        fun parseAss(text: String): TimeCode? {
            val s = text.trim()
            val m = Regex("""^(\d{1,2}):(\d{1,2}):(\d{1,2})[.,](\d{1,3})$""").matchEntire(s) ?: return null
            var centis = m.groupValues[4].toInt()
            if (m.groupValues[4].length == 3) centis /= 10 // 3 位按毫秒处理，转厘秒
            val extra = Regex("""^(\d{1,2}):(\d{1,2}):(\d{1,2})[.,](\d{2})[.,](\d)$""").matchEntire(s)
            if (extra != null) centis = extra.groupValues[4].toInt() * 10 + extra.groupValues[5].toInt()
            return TimeCode(
                m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(), centis * 10
            )
        }

        private val FULL_RE = Regex("""^(\d{1,3}):(\d{1,2}):(\d{1,2})[.,](\d{1,3})$""")
        private val SHORT_RE = Regex("""^(\d{1,2}):(\d{1,2})[.,](\d{1,3})$""")

        private fun parseFlexible(text: String): TimeCode? {
            val s = text.trim()
            val m = FULL_RE.matchEntire(s)
                ?: SHORT_RE.matchEntire(s)?.let { Regex("""^(0):(\d{1,2}):(\d{1,2})[.,](\d{1,3})$""").matchEntire("0:$s") }
            if (m == null) return null
            var millis = m.groupValues[4].toInt()
            if (m.groupValues[4].length == 2) millis *= 10 // 两位小数按厘秒理解
            return TimeCode(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(), millis)
        }
    }

    /** SRT 输出：HH:MM:SS,mmm */
    fun toSrtString(): String = "%02d:%02d:%02d,%03d".format(hours, minutes, seconds, milliseconds)

    /** VTT 输出：HH:MM:SS.mmm */
    fun toVttString(): String = "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, milliseconds)

    /** ASS 输出：H:MM:SS.cc */
    fun toAssString(): String = "%d:%02d:%02d.%02d".format(hours, minutes, seconds, milliseconds / 10)

    /** 通用显示：HH:MM:SS.mmm */
    override fun toString(): String = "%02d:%02d:%02d.%03d".format(hours, minutes, seconds, milliseconds)

    /** 编辑界面输入框解析（宽容） */
    fun copyWithTotalMillis(ms: Long): TimeCode = fromTotalMillis(ms)

    override fun compareTo(other: TimeCode): Int = totalMilliseconds.compareTo(other.totalMilliseconds)
}
