package com.subtitleedit.mobile

import com.subtitleedit.mobile.core.FavoriteFolder
import com.subtitleedit.mobile.core.FavoriteMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收藏常用文件夹的纯逻辑：编解码、去重与上限、URI/文档 id 解析、
 * 旧地址找回时“哪个收藏目录盖得住这个文件”。
 */
class FavoriteMemoryTest {

    private fun folder(docId: String, added: Long = 1000L) = FavoriteFolder(
        treeUri = "content://com.android.externalstorage.documents/tree/" +
            docId.replace("/", "%2F").replace(" ", "%20"),
        docId = docId,
        name = FavoriteMemory.nameOfDocId(docId),
        addedAt = added
    )

    // ---------------- 编解码 / 列表维护 ----------------

    @Test
    fun `一条收藏可以原样编回来`() {
        val f = FavoriteFolder(
            "content://x/documents/tree/primary%3APictures%2F7%20-%20UVs",
            "primary:Pictures/7 - UVs",
            "7 - UVs",
            123L
        )
        assertEquals(f, FavoriteMemory.decode(FavoriteMemory.encode(f)))
    }

    @Test
    fun `名字留空时用目录末段补上`() {
        val f = FavoriteFolder("content://x/tree/primary%3AMovies", "primary:Movies", "", 1L)
        val back = FavoriteMemory.decode(FavoriteMemory.encode(f))
        assertNotNull(back)
        assertEquals("Movies", back!!.name)
    }

    @Test
    fun `坏数据返回 null 而不是崩`() {
        assertNull(FavoriteMemory.decode(""))
        assertNull(FavoriteMemory.decode("only\u0001two\u0001three"))
        assertNull(FavoriteMemory.decode("\u0001primary:Movies\u0001Movies\u0001abc"))
    }

    @Test
    fun `读出来的列表按时间新到旧且同一目录只留一条`() {
        val lines = listOf(
            FavoriteMemory.encode(folder("primary:A", 1L)),
            FavoriteMemory.encode(folder("primary:A", 9L)),
            FavoriteMemory.encode(folder("primary:B", 5L))
        )
        val all = FavoriteMemory.decodeAll(lines)
        assertEquals(2, all.size)
        assertEquals("primary:A", all[0].docId)
        assertEquals("primary:B", all[1].docId)
    }

    @Test
    fun `重复收藏同一个目录只替换不新增`() {
        val list = listOf(folder("primary:Pictures", 1L))
        val next = FavoriteMemory.add(list, folder("primary:Pictures", 50L))
        assertEquals(1, next.size)
        assertEquals(50L, next[0].addedAt)
    }

    @Test
    fun `超出上限时挤掉最旧的`() {
        var list = emptyList<FavoriteFolder>()
        for (i in 1..(FavoriteMemory.MAX + 3)) list = FavoriteMemory.add(list, folder("primary:d$i", i.toLong()))
        assertEquals(FavoriteMemory.MAX, list.size)
        assertFalse(list.any { it.docId == "primary:d1" })
        assertTrue(list.any { it.docId == "primary:d${FavoriteMemory.MAX + 3}" })
    }

    @Test
    fun `取消收藏后判断目录是否还被别处用着`() {
        val a = folder("primary:Pictures", 1L)
        val b = folder("primary:Movies", 2L)
        val list = listOf(a, b)
        assertTrue(FavoriteMemory.stillUsed(FavoriteMemory.remove(list, b.treeUri), a.treeUri))
        assertFalse(FavoriteMemory.stillUsed(FavoriteMemory.remove(list, a.treeUri), a.treeUri))
    }

    // ---------------- URI 与文档 id ----------------

    @Test
    fun `tree URI 解出目录 id 与百分号编码的中文`() {
        val uri = "content://com.android.externalstorage.documents/tree/primary%3A%E5%BD%B1%E8%A7%86"
        assertEquals("primary:影视", FavoriteMemory.treeDocId(uri))
    }

    @Test
    fun `树内深链取到的是文件所在目录而不是授权根`() {
        val deep = "content://com.android.externalstorage.documents/tree/primary%3APictures" +
            "/document/primary%3APictures%2F7%20-%20UVs%2Fep01.srt"
        assertEquals("primary:Pictures", FavoriteMemory.treeDocId(deep))
        assertEquals("primary:Pictures/7 - UVs/ep01.srt", FavoriteMemory.docIdOf(deep))
    }

    @Test
    fun `普通文档地址也能解出 id 与 provider`() {
        val uri = "content://com.android.providers.media.documents/document/video%3A12345"
        assertEquals("video:12345", FavoriteMemory.docIdOf(uri))
        assertEquals("com.android.providers.media.documents", FavoriteMemory.authorityOf(uri))
    }

    @Test
    fun `只有目录 id 时 docIdOf 退回目录本身`() {
        val tree = "content://x/tree/primary%3APictures%2F7%20-%20UVs"
        assertEquals("primary:Pictures/7 - UVs", FavoriteMemory.docIdOf(tree))
    }

    @Test
    fun `路径标签用人话显示并认得下载与媒体库`() {
        assertEquals(
            "内部存储 › Pictures › 7 - UVs",
            FavoriteMemory.folderPathLabel("primary:Pictures/7 - UVs")
        )
        assertEquals("内部存储", FavoriteMemory.folderPathLabel("primary:"))
        assertEquals(
            "下载 › 字幕",
            FavoriteMemory.folderPathLabel(
                "download:字幕",
                "com.android.providers.downloads.documents"
            )
        )
    }

    @Test
    fun `认不出的 id 原样显示而不是抛异常`() {
        assertEquals("某provider的内部id", FavoriteMemory.folderPathLabel("某provider的内部id"))
    }

    @Test
    fun `子项文档 id 拼接不出现双斜杠`() {
        assertEquals("primary:Pictures/a.srt", FavoriteMemory.childDocId("primary:Pictures", "a.srt"))
        assertEquals("primary:Pictures/a.srt", FavoriteMemory.childDocId("primary:Pictures/", "a.srt"))
    }

    // ---------------- 旧记录找回 ----------------

    @Test
    fun `文件相对收藏目录的路径，不在目录下返回 null`() {
        assertEquals("ep01.srt", FavoriteMemory.relativePathUnder("primary:Pictures/7 - UVs", "primary:Pictures/7 - UVs/ep01.srt"))
        assertEquals("", FavoriteMemory.relativePathUnder("primary:Pictures/7 - UVs", "primary:Pictures/7 - UVs"))
        assertNull(FavoriteMemory.relativePathUnder("primary:Movies", "primary:Pictures/a.srt"))
        // 前缀像但不是真目录的情况不能误判
        assertNull(FavoriteMemory.relativePathUnder("primary:Pic", "primary:Pictures/a.srt"))
    }

    @Test
    fun `多个收藏盖住同一个文件时选最深的那个`() {
        val shallow = folder("primary:Pictures", 1L)
        val deep = folder("primary:Pictures/7 - UVs", 2L)
        val picked = FavoriteMemory.coveringFolder(
            listOf(shallow, deep),
            "primary:Pictures/7 - UVs/ep01.srt"
        )
        assertEquals("primary:Pictures/7 - UVs", picked?.docId)
    }

    @Test
    fun `老版本的绝对路径换成文档 id`() {
        assertEquals("primary:Movies/a.srt", FavoriteMemory.docIdForFileSystemPath("file:///storage/emulated/0/Movies/a.srt"))
        assertEquals("primary:a.srt", FavoriteMemory.docIdForFileSystemPath("/storage/emulated/0/a.srt"))
        assertEquals("primary:Download/b.srt", FavoriteMemory.docIdForFileSystemPath("/sdcard/Download/b.srt"))
        // SD 卡卷名不固定，认不出来就不猜
        assertNull(FavoriteMemory.docIdForFileSystemPath("/storage/1A2B-3C4D/Movies/a.srt"))
    }

    // ---------------- 小工具 ----------------

    @Test
    fun `文件大小显示`() {
        assertEquals("空文件", FavoriteMemory.humanSize(0L))
        assertEquals("512 B", FavoriteMemory.humanSize(512L))
        assertEquals("1.0 KB", FavoriteMemory.humanSize(1024L))
        assertEquals("1.5 MB", FavoriteMemory.humanSize(1572864L))
    }

    @Test
    fun `显示名取末级目录，只有一级时取冒号后面`() {
        assertEquals("7 - UVs", FavoriteMemory.nameOfDocId("primary:Pictures/7 - UVs"))
        assertEquals("Movies", FavoriteMemory.nameOfDocId("primary:Movies"))
        assertEquals("影视", FavoriteMemory.nameOfDocId("primary:影视"))
    }

    @Test
    fun `百分号解码保留空格与中文`() {
        assertEquals("primary:Pictures/7 - UVs", FavoriteMemory.percentDecode("primary%3APictures%2F7%20-%20UVs"))
        assertEquals("影视", FavoriteMemory.percentDecode("%E5%BD%B1%E8%A7%86"))
        assertEquals("没编码", FavoriteMemory.percentDecode("没编码"))
        assertEquals("坏编码%zz", FavoriteMemory.percentDecode("坏编码%zz"))
    }
}
