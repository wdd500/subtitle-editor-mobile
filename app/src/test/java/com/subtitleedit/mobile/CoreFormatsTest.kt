package com.subtitleedit.mobile

import com.subtitleedit.mobile.core.EditOps
import com.subtitleedit.mobile.core.CueDisplay
import com.subtitleedit.mobile.core.HistoryStack
import com.subtitleedit.mobile.core.ListColumns
import com.subtitleedit.mobile.core.Paragraph
import com.subtitleedit.mobile.core.TimeCode
import com.subtitleedit.mobile.core.AssFormat
import com.subtitleedit.mobile.core.SubViewerFormat
import com.subtitleedit.mobile.core.Subtitle
import com.subtitleedit.mobile.core.SrtFormat
import com.subtitleedit.mobile.core.WebVttFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 核心解析/编辑层单元测试 —— 无需设备，可直接 run（gradlew test） */
class CoreFormatsTest {

    private val sampleSrt = """
        1
        00:00:01,000 --> 00:00:03,500
        Hello <i>world</i>

        2
        00:00:04,000 --> 00:00:06,000
        第一行
        第二行
    """.trimIndent()

    @Test fun cueAtSharedBoundaryResolvesToLaterCue() {
        // 相邻字幕共享边界（A.end == B.start）：定位到边界时必须归入后一条，
        // 否则“下一条”按钮的光标会卡死在边界上（模拟器实测 bug）。
        val sub = Subtitle()
        assertTrue(SrtFormat.parse("""
            1
            00:00:01,000 --> 00:00:04,000
            A

            2
            00:00:04,000 --> 00:00:07,000
            B

            3
            00:00:07,000 --> 00:00:10,000
            C
        """.trimIndent(), sub))
        assertEquals(-1, sub.indexOfTimeMs(0))
        assertEquals(0, sub.indexOfTimeMs(1000))
        assertEquals(0, sub.indexOfTimeMs(3999))
        assertEquals(1, sub.indexOfTimeMs(4000)) // 边界归入 B
        assertEquals(2, sub.indexOfTimeMs(7000)) // 边界归入 C
        assertEquals(2, sub.indexOfTimeMs(9999))
        assertEquals(2, sub.indexOfTimeMs(99999))
    }

    @Test fun srtParseAndSaveRoundTrip() {
        val sub = Subtitle()
        assertTrue(SrtFormat.parse(sampleSrt, sub))
        assertEquals(2, sub.count)
        assertEquals("Hello <i>world</i>", sub.paragraphs[0].text)
        assertEquals("第一行\n第二行", sub.paragraphs[1].text)
        assertEquals(6000L, sub.paragraphs[1].endTime.totalMilliseconds)

        val out = SrtFormat.generate(sub).toString()
        val sub2 = Subtitle()
        assertTrue(SrtFormat.parse(out, sub2))
        assertEquals(sub.count, sub2.count)
        assertEquals(sub.paragraphs[1].text, sub2.paragraphs[1].text)
    }

    @Test fun srtToleratesMissingNumberAndDotMillis() {
        val messy = "00:00:01.500 --> 00:00:02.250\ntext A\n\n3\n00:00:05,000 --> 00:00:06,000\ntext B"
        val sub = Subtitle()
        assertTrue(SrtFormat.parse(messy, sub))
        assertEquals(2, sub.count)
        assertEquals(1500L, sub.paragraphs[0].startTime.totalMilliseconds)
    }

    @Test fun vttParseKeepsHeaderAndParsesCues() {
        val vtt = """
            WEBVTT - test

            00:01.000 --> 00:03.000
            short form time

            cue-2
            00:00:05.000 --> 00:00:07.500 align:start position:10%
            hello vtt
        """.trimIndent()
        val sub = Subtitle()
        assertTrue(WebVttFormat.parse(vtt, sub))
        assertEquals(2, sub.count)
        assertEquals(1_000L, sub.paragraphs[0].startTime.totalMilliseconds)
        assertEquals("hello vtt", sub.paragraphs[1].text)
    }

    @Test fun assParseDialogueAndStyles() {
        val ass = """
            [Script Info]
            ScriptType: v4.00+

            [V4+ Styles]
            Format: Name, Fontname, Fontsize
            Style: Default,Arial,48

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:01:02.34,0:01:05.00,Default,,0,0,0,,你好{\i1}世界{\i0}\N第二行
            Dialogue: 0,0:01:06.00,0:01:08.00,Default,,0,0,0,,with ,comma, inside
        """.trimIndent()
        val sub = Subtitle()
        assertTrue(AssFormat.parse(ass, sub))
        assertEquals(2, sub.count)
        assertEquals(62_340L, sub.paragraphs[0].startTime.totalMilliseconds)
        assertEquals("你好{\\i1}世界{\\i0}\n第二行", sub.paragraphs[0].text)
        assertEquals("with ,comma, inside", sub.paragraphs[1].text)
        assertEquals(8, AssFormat.alignmentOf("{\\an8}top"))

        val out = AssFormat.generate(sub).toString()
        val sub2 = Subtitle()
        assertTrue(AssFormat.parse(out, sub2))
        assertEquals(sub.paragraphs[0].text, sub2.paragraphs[0].text)
    }

    /**
     * 回归：Android 的 ICU 正则不允许出现未转义的 '}'。
     * 以前 {\an8} 的正则写作 `\{\s*\\an([1-9])\s*}`，
     * 播放叠加字幕时 AssFormat.alignmentOf 抛 PatternSyntaxException，整个应用退出。
     */
    @Test fun assAlignmentRegexIsAndroidSafe() {
        assertEquals(7, AssFormat.alignmentOf("{ \\an7 }顶部"))
        assertEquals(3, AssFormat.alignmentOf("前置 {\\an3}"))
        assertEquals(2, AssFormat.alignmentOf("普通字幕"))
        assertEquals(2, AssFormat.alignmentOf(""))
        // 含杂散花括号也不能抛异常（ICU 正则对未转义的 '}' 会直接报错）
        assertEquals(2, AssFormat.alignmentOf("{ } { \\an } 普通 { }"))
        assertEquals(9, AssFormat.alignmentOf("{\\an9}{ }"))
    }

    @Test fun subViewerParse() {
        val sub100 = """
            [IN]
            Using Subviewer version 1.0

            [00:00:20.00]
            line one text

            [00:00:23.50]
            line two text

            [Out]
        """.trimIndent()
        val sub = Subtitle()
        assertTrue(SubViewerFormat.parse(sub100, sub))
        assertEquals(2, sub.count)
        assertEquals(20_000L, sub.paragraphs[0].startTime.totalMilliseconds)
        assertEquals(23_499L, sub.paragraphs[0].endTime.totalMilliseconds)
    }

    @Test fun editOpsMergeSplitShift() {
        val sub = Subtitle(mutableListOf(
            Paragraph(1, TimeCode(0, 0, 1, 0), TimeCode(0, 0, 3, 0), "AAA BBB"),
            Paragraph(2, TimeCode(0, 0, 4, 0), TimeCode(0, 0, 6, 0), "CCC")
        ))

        // split at caret 4 ("AAA " | "BBB")
        val newIdx = EditOps.splitAtCaret(sub, 0, 4)
        assertEquals(1, newIdx)
        assertEquals("AAA", sub.paragraphs[0].text)
        assertEquals("BBB", sub.paragraphs[1].text)

        // merge back
        assertTrue(EditOps.mergeWithNext(sub, 0))
        assertEquals(2, sub.count)

        // shift all +2s
        EditOps.shiftAll(sub, 2_000)
        assertEquals(3_000L, sub.paragraphs[0].startTime.totalMilliseconds)
    }

    @Test fun historyUndoRedo() {
        val sub = Subtitle(mutableListOf(
            Paragraph(1, TimeCode(0, 0, 1, 0), TimeCode(0, 0, 2, 0), "one")
        ))
        val hist = HistoryStack()
        hist.snapshotBeforeChange(sub)
        EditOps.appendEmpty(sub)
        assertEquals(2, sub.count)
        val restored = hist.undo(sub)!!
        assertEquals(1, restored.count)
        val again = hist.redo(restored)!!
        assertEquals(2, again.count)
    }

    @Test fun searchReplace() {
        val sub = Subtitle(mutableListOf(
            Paragraph(1, TimeCode(), TimeCode(0, 0, 5, 0), "Hello World hello"),
            Paragraph(2, TimeCode(), TimeCode(0, 0, 9, 0), "say HELLO")
        ))
        assertEquals(0, EditOps.findNext(sub, "world", 0))
        assertEquals(3, EditOps.replaceAll(sub, "hello", "hi"))
        assertTrue(!sub.paragraphs[0].text.contains("hello", ignoreCase = true))
        assertTrue(sub.paragraphs[0].text.contains("hi"))
    }

    // ---------- 列表列显隐：行号 / 开始时间 / 结束时间 / 时长 ----------

    private val cue = Paragraph(
        7, TimeCode(0, 1, 23, 456), TimeCode(0, 1, 25, 956), "文本"
    )

    @Test fun columnsDefaultShowEverything() {
        val c = ListColumns()
        assertTrue(c.showIndex && c.showStart && c.showEnd && c.showDuration)
        assertEquals("7", CueDisplay.indexText(cue, c))
        assertEquals("00:01:23.456 → 00:01:25.956 · 2.50s", CueDisplay.timeLine(cue, c))
    }

    @Test fun columnsHideLineNumber() {
        val c = ListColumns(showIndex = false)
        assertEquals("", CueDisplay.indexText(cue, c))
        // 隐藏行号不影响时间行
        assertEquals("00:01:23.456 → 00:01:25.956 · 2.50s", CueDisplay.timeLine(cue, c))
    }

    @Test fun columnsOnlyStartTime() {
        val c = ListColumns(showIndex = false, showEnd = false, showDuration = false)
        assertEquals("00:01:23.456", CueDisplay.timeLine(cue, c))
    }

    @Test fun columnsOnlyEndTimeAndDuration() {
        val c = ListColumns(showIndex = false, showStart = false)
        assertEquals("00:01:25.956 · 2.50s", CueDisplay.timeLine(cue, c))
    }

    @Test fun columnsOnlyDuration() {
        val c = ListColumns(showIndex = false, showStart = false, showEnd = false)
        // 仅剩时长时不出现前置分隔点
        assertEquals("2.50s", CueDisplay.timeLine(cue, c))
        assertEquals(1, CueDisplay.timeTokens(cue, c).size)
    }

    @Test fun columnsTextOnlyRowIsEmpty() {
        val c = ListColumns(showIndex = true, showStart = false, showEnd = false, showDuration = false)
        assertEquals("", CueDisplay.timeLine(cue, c))
        assertTrue(CueDisplay.timeTokens(cue, c).isEmpty())
        assertTrue(!c.hasTimeRow)
    }

    @Test fun columnsZeroAndNegativeDurationRendered() {
        val c = ListColumns(showIndex = false, showStart = true, showEnd = true, showDuration = true)
        val zero = Paragraph(1, TimeCode(0, 0, 5, 0), TimeCode(0, 0, 5, 0), "z")
        assertTrue(CueDisplay.timeLine(zero, c).endsWith("· 0.00s"))
        val neg = Paragraph(1, TimeCode(0, 0, 6, 0), TimeCode(0, 0, 5, 0), "n")
        assertTrue(CueDisplay.timeLine(neg, c).endsWith("· -1.00s"))
    }
}
