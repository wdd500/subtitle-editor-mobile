package com.subtitleedit.mobile.core

/**
 * 收藏的常用文件夹（对应桌面版 Subtitle Edit 的“快速访问 / 收藏夹”）。
 *
 * 为什么走这条路而不是“记住最后浏览的文件夹”：系统选择器是否停在指定目录，
 * 完全由各家 ROM 自带的选择器决定（小米/澎湃这类实测会忽略），我们控制不了。
 * 收藏文件夹不一样——它是**自己列出目录内容、自己打开文件**，一点就直达，
 * 不经过系统选择器，所以任何机器上行为都一致。
 *
 * 一条收藏 = 一个 SAF 目录（tree URI）。这里的函数全是纯字符串处理，不依赖 Android，可直接单元测试。
 */
data class FavoriteFolder(
    /** 系统给的目录授权地址：content://…​/tree/primary%3APictures%2F7%20-%20UVs */
    val treeUri: String,
    /** 该目录的文档 id（primary:Pictures/7 - UVs），浏览、拼子项都靠它 */
    val docId: String,
    /** 显示名（默认取目录本身的名字，路径另有一行小字显示） */
    val name: String,
    val addedAt: Long
)

object FavoriteMemory {

    /** 字段分隔符：不可打印的 SOH，避免与 URI 里的字符冲突 */
    private val SEP: String = Char(1).toString()

    /** 最多收藏多少个目录（再多就挤掉最久没加的） */
    const val MAX = 12

    fun encode(f: FavoriteFolder): String =
        listOf(f.treeUri, f.docId, f.name, f.addedAt.toString()).joinToString(SEP)

    /** 解析一条收藏；格式不合返回 null */
    fun decode(line: String): FavoriteFolder? {
        val parts = line.split(SEP)
        if (parts.size != 4) return null
        val treeUri = parts[0].takeIf { it.isNotBlank() } ?: return null
        val docId = parts[1].takeIf { it.isNotBlank() } ?: return null
        val added = parts[3].toLongOrNull() ?: return null
        return FavoriteFolder(treeUri, docId, parts[2].ifBlank { nameOfDocId(docId) }, added)
    }

    /** 读出全部收藏：按加入时间从新到旧，同一个目录只留一条 */
    fun decodeAll(lines: Collection<String>): List<FavoriteFolder> =
        lines.mapNotNull { decode(it) }
            .sortedByDescending { it.addedAt }
            .distinctBy { it.treeUri }

    fun encodeAll(list: List<FavoriteFolder>): Set<String> = list.map { encode(it) }.toSet()

    /** 加一条收藏：同目录的旧记录被替换，超出 [MAX] 时挤掉最旧的 */
    fun add(list: List<FavoriteFolder>, folder: FavoriteFolder): List<FavoriteFolder> =
        (list.filterNot { it.treeUri == folder.treeUri } + folder)
            .sortedByDescending { it.addedAt }
            .take(MAX)

    fun remove(list: List<FavoriteFolder>, treeUri: String): List<FavoriteFolder> =
        list.filterNot { it.treeUri == treeUri }

    /** 还有没有别的收藏指向同一个目录（决定要不要收回该目录的访问授权） */
    fun stillUsed(list: List<FavoriteFolder>, treeUri: String): Boolean =
        list.any { it.treeUri == treeUri }

    // ---------------- URI / 文档 id 的纯字符串解析 ----------------

    /** 去掉 `content://` 前缀后按 / 切开；URI 里的目录 id 是百分号编码的，所以一段里不会有真斜杠 */
    private fun segments(uriString: String): List<String> =
        uriString.substringAfter("://", "").split('/')

    /**
     * tree URI（以及“已授权目录里的文件”这种深链 URI）指向的**授权目录** id：
     * `…/tree/primary%3APictures%2F7%20-%20UVs` → `primary:Pictures/7 - UVs`
     */
    fun treeDocId(uriString: String): String? {
        val segs = segments(uriString)
        val i = segs.indexOf("tree")
        if (i < 0 || i + 1 >= segs.size) return null
        return percentDecode(segs[i + 1]).takeIf { it.contains(':') }
    }

    /**
     * URI 指向的那个**东西**的 id：普通文档取 `document/…`，深链也取 `document/…`，
     * 只给了目录就取目录 id。
     */
    fun docIdOf(uriString: String): String? {
        val segs = segments(uriString)
        val i = segs.indexOf("document")
        if (i >= 0 && i + 1 < segs.size) return percentDecode(segs[i + 1])
        return treeDocId(uriString)
    }

    /** 这个 URI 属于哪个 provider（外部存储 / 下载 / 媒体库），用来把 id 归到正确的根 */
    fun authorityOf(uriString: String): String = segments(uriString).firstOrNull().orEmpty()

    /**
     * 文档 id → 看得懂的中文路径：
     * `primary:Pictures/7 - UVs` → `内部存储 › Pictures › 7 - UVs`
     */
    fun folderPathLabel(docId: String, authority: String = ""): String {
        val colon = docId.indexOf(':')
        if (colon <= 0) return docId
        val root = docId.substring(0, colon)
        val rootLabel = when {
            root == "primary" -> "内部存储"
            authority.endsWith("downloads.documents") -> "下载"
            authority.endsWith("media.documents") -> "媒体库"
            else -> "存储 $root"
        }
        val parts = docId.substring(colon + 1).split('/').filter { it.isNotEmpty() }
        return if (parts.isEmpty()) rootLabel else parts.joinToString(" › ", prefix = "$rootLabel › ")
    }

    /** 收藏目录的显示名：`primary:Pictures/7 - UVs` → `7 - UVs`；只有一级时取冒号后面那段 */
    fun nameOfDocId(docId: String): String {
        val tail = docId.substringAfterLast('/')
        return tail.substringAfter(':', tail).ifBlank { docId }
    }

    /** 目录 id + 子项名 → 子项的文档 id */
    fun childDocId(parentDocId: String, name: String): String =
        if (parentDocId.endsWith("/")) parentDocId + name else "$parentDocId/$name"

    /**
     * 某个文件的文档 id 相对某个收藏目录的位置；不在该目录下返回 null。
     * 用于“最近记录失效时，从收藏的目录里把同一个文件找回来”。
     */
    fun relativePathUnder(treeDocId: String, fileDocId: String): String? {
        if (fileDocId == treeDocId) return ""
        val prefix = if (treeDocId.endsWith("/")) treeDocId else "$treeDocId/"
        return fileDocId.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)
    }

    /** 收藏里“盖住”这个文件 id 最深的一个目录（找回文件时先试最贴近的那个） */
    fun coveringFolder(list: List<FavoriteFolder>, fileDocId: String): FavoriteFolder? =
        list.filter { relativePathUnder(it.docId, fileDocId) != null }
            .maxByOrNull { it.docId.length }

    /**
     * 老版本从文件管理器拿到的是绝对路径（`file:///storage/emulated/0/Movies/a.srt`），
     * 换成文档 id（`primary:Movies/a.srt`）才能挂到收藏的目录上重新打开。
     * 别的挂载点（SD 卡卷名不固定）认不出来，返回 null。
     */
    fun docIdForFileSystemPath(path: String): String? {
        val p = path.removePrefix("file://").removePrefix("/")
        val root = FS_ROOTS.firstOrNull { p.startsWith(it) } ?: return null
        val rest = p.removePrefix(root).trimStart('/')
        return if (rest.isEmpty()) "primary:" else "primary:$rest"
    }

    private val FS_ROOTS = listOf("storage/emulated/0/", "storage/self/primary/", "sdcard/")

    /** 文件大小的人话写法（浏览列表用）：0 → 空文件，1.5 KB… */
    fun humanSize(bytes: Long): String = when {
        bytes <= 0L -> "空文件"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
    }

    /** 百分号解码（含中文目录名）；纯实现，不依赖 Android 的 Uri */
    fun percentDecode(s: String): String {
        if (!s.contains('%')) return s
        val sb = StringBuilder()
        val bytes = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                val hi = Character.digit(s[i + 1], 16)
                val lo = Character.digit(s[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            if (bytes.size() > 0) {
                sb.append(bytes.toByteArray().toString(Charsets.UTF_8))
                bytes.reset()
            }
            sb.append(c)
            i++
        }
        if (bytes.size() > 0) sb.append(bytes.toByteArray().toString(Charsets.UTF_8))
        return sb.toString()
    }
}
