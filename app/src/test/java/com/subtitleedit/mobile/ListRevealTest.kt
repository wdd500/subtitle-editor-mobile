package com.subtitleedit.mobile

import com.subtitleedit.mobile.core.ListReveal
import com.subtitleedit.mobile.core.RowGeom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * “滚动到可见”的纯逻辑：控制条切换上/下一条时，列表要不要滚、滚到哪里。
 * 视口高 600px，每行 100px。
 */
class ListRevealTest {

    private fun rows(vararg indexAndOffset: Pair<Int, Int>): List<RowGeom> =
        indexAndOffset.map { (i, off) -> RowGeom(i, off, 100) }

    @Test fun fullyVisibleRowNeedsNoScroll() {
        val r = rows(3 to 200, 4 to 300, 5 to 400)
        assertNull(ListReveal.reveal(r, 4, 600))
        assertTrue(ListReveal.isFullyVisible(r, 3, 600))
    }

    @Test fun partiallyCoveredRowIsNotVisible() {
        // 行 3 顶部在视口上方（被裁掉 60px），应视为不可见
        val r = rows(3 to -60, 4 to 40, 5 to 140)
        assertFalse(ListReveal.isFullyVisible(r, 3, 600))
        assertEquals(3 to -250, ListReveal.reveal(r, 3, 600))
    }

    @Test fun rowBelowViewportIsRevealedNearMiddle() {
        val r = rows(0 to 0, 1 to 100, 2 to 200)
        val jump = ListReveal.reveal(r, 9, 600)
        assertEquals(9, jump?.first)
        // 偏移为负：行顶落在视口顶部下方 (600-100)/2 = 250px，整行必然可见
        assertEquals(-250, jump?.second)
    }

    @Test fun unknownRowIsTreatedAsInvisible() {
        val r = rows(0 to 0, 1 to 100)
        assertFalse(ListReveal.isFullyVisible(r, 7, 600))
        assertEquals(7 to -250, ListReveal.reveal(r, 7, 600))
    }

    @Test fun emptyLayoutFallsBackToOneThirdOfViewport() {
        assertEquals(4 to -200, ListReveal.reveal(emptyList(), 4, 600))
    }

    @Test fun invalidInputReturnsNull() {
        assertNull(ListReveal.reveal(rows(0 to 0), -1, 600))
        assertNull(ListReveal.reveal(rows(0 to 0), 3, 0))
    }

    @Test fun oversizedRowFillsViewportAndNeedsNoScroll() {
        val tall = listOf(RowGeom(2, -100, 900), RowGeom(3, 800, 100))
        // 行 2 高 900px > 视口 600px：铺满视口即算可见，不再继续滚动
        assertTrue(ListReveal.isFullyVisible(tall, 2, 600))
        assertNull(ListReveal.reveal(tall, 2, 600))
    }

    @Test fun oversizedRowOutsideViewportScrollsToTop() {
        val rows = listOf(RowGeom(0, 0, 100), RowGeom(1, 100, 900))
        assertEquals(1 to 0, ListReveal.reveal(rows, 1, 600))
    }

    @Test fun zeroSizedRowsDoNotBreakAverageHeight() {
        val r = listOf(RowGeom(0, 0, 0), RowGeom(1, 0, 0))
        assertEquals(5 to -200, ListReveal.reveal(r, 5, 600))
    }
}
