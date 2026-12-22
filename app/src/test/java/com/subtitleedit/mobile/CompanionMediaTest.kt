package com.subtitleedit.mobile

import com.subtitleedit.mobile.core.CompanionMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 字幕 ↔ 同名媒体配对规则测试 */
class CompanionMediaTest {

    @Test fun baseNameAndExtension() {
        assertEquals("movie", CompanionMedia.baseName("movie.srt"))
        assertEquals("movie.tar", CompanionMedia.baseName("movie.tar.gz"))
        assertEquals("srt", CompanionMedia.extension("movie.SRT"))
    }

    @Test fun recognizesCategories() {
        assertTrue(CompanionMedia.isMedia("movie.mkv"))
        assertTrue(CompanionMedia.isMedia("song.flac"))
        assertTrue(CompanionMedia.isSubtitle("movie.ssa"))
        assertFalse(CompanionMedia.isMedia("movie.txt"))
        assertFalse(CompanionMedia.isSubtitle("movie.mp4"))
    }

    @Test fun matchingAllowsDecorations() {
        assertTrue(CompanionMedia.baseMatches("movie", "movie"))
        assertTrue(CompanionMedia.baseMatches("movie", "movie.1080p"))
        assertTrue(CompanionMedia.baseMatches("movie", "movie[grp]"))
        assertTrue(CompanionMedia.baseMatches("my_show", "my-show"))
        assertFalse(CompanionMedia.baseMatches("movie", "moviefan"))
    }

    @Test fun picksExactNameFirstThenBiggerFile() {
        val srt = "movie.srt"
        val cands = listOf(
            CompanionMedia.Candidate("movie.cd1.mkv", 900L),
            CompanionMedia.Candidate("movie.mp4", 700L),
            CompanionMedia.Candidate("trailer.mp4", 5000L),
            CompanionMedia.Candidate("movie.txt", 10L)
        )
        val best = CompanionMedia.pickBestMedia(srt, cands)
        assertNotNull(best)
        assertEquals("movie.mp4", best!!.name)
    }

    @Test fun noCompanionReturnsNull() {
        assertNull(CompanionMedia.pickBestMedia("movie.srt", listOf(CompanionMedia.Candidate("cover.jpg", 1L))))
        assertNull(CompanionMedia.pickBestSubtitle("movie.mp4", emptyList()))
    }
}
