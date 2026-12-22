package com.subtitleedit.mobile

import com.subtitleedit.mobile.core.CueMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 排版估算（列表行自动增高 / 视频叠加自动适配）的单元测试。
 */
class CueMetricsTest {

    @Test
    fun wideCharsCountAsOneEm() {
        assertEquals(3.0, CueMetrics.widthInEm("一二三"), 1e-6)
        assertEquals(1.65, CueMetrics.widthInEm("abc"), 1e-6)
        assertEquals(4.65, CueMetrics.widthInEm("一二三a b"), 1e-6) // a + 空格 + b 按窄字符计
    }

    @Test
    fun singleLineWrapsIntoSeveralVisualLines() {
        // 40 个全角字符、每行容量 20em → 2 个视觉行
        assertEquals(2, CueMetrics.visualLineCount("一".repeat(40), 20.0))
        // 不换行的超长单行字幕：100 字 ÷ 17.33em ≈ 5.77 → 6 行（宁可多算）
        assertEquals(6, CueMetrics.estimatedLines("一".repeat(100), 260f, 15f))
    }

    @Test
    fun sourceLineBreaksAddVisualLines() {
        assertEquals(3, CueMetrics.visualLineCount("一二三\n四五六\n七八九", 3.0))
        // 空行也占一行高度
        assertEquals(2, CueMetrics.visualLineCount("一二三\n", 10.0))
    }

    @Test
    fun markupDoesNotInflateMeasure() {
        // {\an8} 这类覆盖标签不计入宽度
        assertEquals(0, CueMetrics.visualLineCount("{\\an8}", 10.0))
        assertEquals(1, CueMetrics.visualLineCount("{\\an8}一二三", 10.0))
        assertEquals(2, CueMetrics.visualLineCount("<i>一二三四五</i>", 3.0))
        assertEquals(0, CueMetrics.visualLineCount("", 10.0))
    }

    @Test
    fun collapsedModeWouldClipLongSingleLine() {
        val long = "一".repeat(100)
        assertTrue(CueMetrics.isClipped(long, 260f, 15f, CueMetrics.COLLAPSED_LINES))
        assertFalse(CueMetrics.isClipped("短字幕", 260f, 15f, CueMetrics.COLLAPSED_LINES))
    }

    @Test
    fun singleLineCueAutoGrowsInsteadOfClipping() {
        val long = "一".repeat(100)
        // 单行字幕：折叠高度放不下 → 自动增高整行
        assertTrue(CueMetrics.shouldAutoGrowSingleLine(long, 260f, 15f))
        // 放得下就不增高
        assertFalse(CueMetrics.shouldAutoGrowSingleLine("短字幕", 260f, 15f))
        // 多行字幕仍走“展开全文”，不自动增高
        assertEquals(2, CueMetrics.sourceLineCount("第一行\n第二行"))
        assertFalse(CueMetrics.shouldAutoGrowSingleLine("一二三\n四五六", 4f, 15f))
        // 只有空行/标记不算单行字幕
        assertEquals(0, CueMetrics.sourceLineCount("{\\an8}"))
        assertEquals(1, CueMetrics.sourceLineCount("第一行\n\n"))
    }

    @Test
    fun neededHeightGrowsWithLineCount() {
        assertEquals(27, CueMetrics.neededHeightDp("一二三", 20f, 300f))
        val h1 = CueMetrics.neededHeightDp("一二三", 20f, 300f)
        val h2 = CueMetrics.neededHeightDp("一".repeat(40), 20f, 300f)
        assertTrue("两行应比一行更高：$h1 vs $h2", h2 > h1)
    }

    @Test
    fun overlayKeepsDesiredFontWhenItFits() {
        val sp = CueMetrics.fitOverlayFontSp(20f, 320f, 180f, "一二三，四五六。")
        assertEquals(20f, sp, 0.001f)
    }

    @Test
    fun overlayShrinksUntilSingleLineSubtitleFits() {
        val long = "一".repeat(200)
        val sp = CueMetrics.fitOverlayFontSp(20f, 320f, 180f, long)
        assertTrue("应缩小字号：$sp", sp < 20f)
        assertTrue(
            "缩小后必须完整放下：need=${CueMetrics.neededHeightDp(long, sp, 320f)}",
            CueMetrics.neededHeightDp(long, sp, 320f) <= 180
        )
    }

    @Test
    fun overlayStopsAtFloorForAbsurdInput() {
        val huge = "一".repeat(4000)
        val sp = CueMetrics.fitOverlayFontSp(20f, 320f, 60f, huge)
        assertEquals(20f * 0.45f, sp, 0.001f)
    }
}
