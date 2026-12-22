package com.subtitleedit.mobile

import com.subtitleedit.mobile.core.CueDisplay
import com.subtitleedit.mobile.core.Paragraph
import com.subtitleedit.mobile.core.ReadingMemory
import com.subtitleedit.mobile.core.ReadingPosition
import com.subtitleedit.mobile.core.TimeCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 阅读位置记忆：序列化 + 文件被编辑后的重新定位（纯逻辑，无需设备） */
class ReadingPositionTest {

    private fun cues(vararg startMs: Long): List<Paragraph> =
        startMs.mapIndexed { i, s ->
            Paragraph(
                i + 1,
                TimeCode.fromTotalMillis(s),
                TimeCode.fromTotalMillis(s + 2_000),
                "line ${i + 1}"
            )
        }

    @Test fun encodeDecodeRoundTrip() {
        val pos = ReadingPosition(122, 37, 3_723_000L, 480, 1_700_000_000L)
        val line = ReadingMemory.encode("content://x/1.srt", pos)
        val back = ReadingMemory.decode(line)
        assertNotNull(back)
        assertEquals("content://x/1.srt", back!!.first)
        assertEquals(pos, back.second)
        assertNull(ReadingMemory.decode("only" + Char(1) + "two"))
    }

    @Test fun resolveKeepsIndexWhenStructureUnchanged() {
        val list = cues(1_000, 4_000, 7_000, 10_000)
        // 条数没变（例如只改了文本，或整体平移）→ 行号仍然可信
        val pos = ReadingPosition(2, 12, 7_000, 4, 0)
        assertEquals(2, ReadingMemory.resolve(pos, list))
    }

    @Test fun resolveFallsBackToAnchorAfterInsertions() {
        // 上次停在 10s 那一行（当时的第 3 行）；文件后来在前面插入了两条
        val old = cues(1_000, 4_000, 10_000, 20_000)
        val pos = ReadingPosition(2, 0, old[2].startTime.totalMilliseconds, old.size, 0)
        val new = cues(0, 500, 1_000, 4_000, 10_000, 20_000)
        assertEquals(4, ReadingMemory.resolve(pos, new))
    }

    @Test fun resolveClampsWhenFileShrinks() {
        val list = cues(1_000, 4_000, 7_000)
        val pos = ReadingPosition(99, 0, 6_800, 120, 0)
        assertEquals(2, ReadingMemory.resolve(pos, list))
    }

    @Test fun resolveEdgeCases() {
        assertEquals(-1, ReadingMemory.resolve(ReadingPosition(5, 0, 1_000, 10, 0), emptyList()))
        // 没有锚点的旧记录：退化为开头
        assertEquals(0, ReadingMemory.resolve(ReadingPosition(40, 0, 0, 9, 0), cues(1_000, 2_000)))
    }

    @Test fun clockFormatting() {
        assertEquals("00:00", CueDisplay.formatClock(0))
        assertEquals("12:34", CueDisplay.formatClock(754_000))
        assertEquals("01:02:03", CueDisplay.formatClock(3_723_000))
        assertEquals("上次读到 #3 · 01:02:03",
            ReadingPosition(2, 0, 3_723_000, 9, 0).describe())
    }
}
