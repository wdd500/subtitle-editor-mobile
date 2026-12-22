package com.subtitleedit.mobile.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.subtitleedit.mobile.core.CompanionMedia
import com.subtitleedit.mobile.core.Subtitle
import com.subtitleedit.mobile.core.SubtitleFormat
import com.subtitleedit.mobile.core.SubtitleFormats
import com.subtitleedit.mobile.core.SubtitleTextCodec

/**
 * 通过 SAF (content:// Uri) 读写字幕文件；自动识别编码。 */
class SubtitleFileRepo(private val context: Context) {

    data class Opened(
        val subtitle: Subtitle,
        val format: SubtitleFormat,
        val charsetName: String,
        val displayName: String
    )

    fun displayName(uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) return c.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
    }

    /** 读取并解析字幕；失败时返回异常 */
    fun readSubtitle(uri: Uri): Result<Opened> = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("无法打开输入流")
        val decoded = SubtitleTextCodec.decode(bytes)
        val name = displayName(uri)
        val format = SubtitleFormats.detect(name, decoded.text)
        val sub = Subtitle()
        if (!format.parse(decoded.text, sub)) error("格式 ${format.name} 解析失败")
        sub.sortAndFix()
        persistPermission(uri)
        Opened(sub, format, decoded.charsetName, name)
    }

    fun writeSubtitle(uri: Uri, sub: Subtitle, format: SubtitleFormat): Result<Unit> = runCatching {
        val text = format.generate(sub).toString()
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(SubtitleTextCodec.encode(text))
        } ?: error("无法打开输出流")
        Unit
    }

    /** 将输出写入用户通过 SAF “创建文档”选择的新位置 */
    fun writeSubtitleNew(uri: Uri, sub: Subtitle, format: SubtitleFormat): Result<Unit> = runCatching {
        val text = format.generate(sub).toString()
        context.contentResolver.openOutputStream(uri, "w")?.use { out ->
            out.write(SubtitleTextCodec.encode(text))
        } ?: error("无法创建输出文件")
        persistPermission(uri)
        Unit
    }

    /**
     * 把这次打开/另存的权限存成长期有效，重启和重装后“最近打开”仍然能用。
     * 先按读+写要（就地保存需要写权限），若 provider 不给写就退回只读。
     */
    private fun persistPermission(uri: Uri) {
        if (uri.scheme != "content") return
        val read = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        val readWrite = read or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, readWrite) }
            .onFailure { runCatching { context.contentResolver.takePersistableUriPermission(uri, read) } }
    }

    // ---------------- 同目录同名配对（字幕 ↔ 视频/音频）----------------

    /** 同目录里发现的一个候选文件 */
    data class Sibling(val uri: Uri, val name: String, val sizeBytes: Long)

    /**
     * 列出该文件所在目录里的其他文件（SAF 文档 URI 才支持）。
     * 只用于“打开字幕顺手找同名视频 / 打开视频顺手找同名字幕”，失败时返回空列表。
     */
    fun siblings(uri: Uri, limit: Int = 400): List<Sibling> {
        if (uri.scheme != "content") return emptyList()
        if (!DocumentsContract.isDocumentUri(context, uri)) return emptyList()
        val docId = DocumentsContract.getDocumentId(uri)
        val parentId = docId.substringBeforeLast('/', "")
        if (parentId.isEmpty()) return emptyList()
        val children = DocumentsContract.buildChildDocumentsUri(uri.authority, parentId)
        val out = ArrayList<Sibling>()
        runCatching {
            context.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null, null, null
            )?.use { c ->
                val idIdx = c.getColumnIndex(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID
                )
                val nameIdx = c.getColumnIndex(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                )
                val sizeIdx = c.getColumnIndex(
                    DocumentsContract.Document.COLUMN_SIZE
                )
                if (idIdx < 0 || nameIdx < 0) return@use
                val selfId = docId
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getString(idIdx) ?: continue
                    if (id == selfId) continue
                    val name = c.getString(nameIdx) ?: continue
                    val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L
                    out.add(
                        Sibling(
                            DocumentsContract.buildDocumentUri(uri.authority, id),
                            name,
                            size
                        )
                    )
                }
            }
        }
        return out
    }

    /**
     * 在同目录里找与 [uri] 配对的媒体文件；[exclude] 用于避免重复打开正在用的那个。
     */
    fun findCompanionMedia(uri: Uri, exclude: Uri?): Sibling? =
        pickCompanion(uri, exclude, CompanionMedia.mediaExtensions, media = true)

    /** 在同目录里找与媒体 [uri] 配对的字幕文件 */
    fun findCompanionSubtitle(uri: Uri, exclude: Uri?): Sibling? =
        pickCompanion(uri, exclude, CompanionMedia.subtitleExtensions, media = false)

    /**
     * SAF 只把“用户选中的那一个文件”授权给我们，所以列目录通常不行。
     * 这里按名字直接试探同目录里的候选文件，两条路径都试：
     *  1) 同一 provider 的兄弟文档 URI（文件来自某个已授权的树时可用）；
     *  2) 用户已经授权过的文件夹（“授权所在文件夹”）下的同名文件。
     */
    private fun pickCompanion(uri: Uri, exclude: Uri?, extensions: List<String>, media: Boolean): Sibling? {
        val name = displayName(uri)
        val base = CompanionMedia.baseName(name)
        val docId = if (uri.scheme == "content" &&
            DocumentsContract.isDocumentUri(context, uri)
        ) DocumentsContract.getDocumentId(uri) else null
        val parentId = docId?.substringBeforeLast('/', "") ?: ""

        // 先试列出同目录（有些 provider 允许）
        val sibs = siblings(uri)
        val fromListing = if (sibs.isNotEmpty()) {
            val picked = if (media) CompanionMedia.pickBestMedia(name, sibs.map { CompanionMedia.Candidate(it.name, it.sizeBytes) })
            else CompanionMedia.pickBestSubtitle(name, sibs.map { CompanionMedia.Candidate(it.name, it.sizeBytes) })
            picked?.let { p -> sibs.firstOrNull { it.name == p.name } }
        } else null
        if (fromListing != null && fromListing.uri != exclude && canRead(fromListing.uri)) return fromListing

        // 再按名字试探
        for (ext in extensions) {
            for (cand in candidateUris(uri, parentId, "$base.$ext")) {
                if (exclude != null && cand == exclude) continue
                if (!canRead(cand)) continue
                val n = displayName(cand)
                // 大小写 / 修饰名都可能不同，最后再按规则确认一次
                val ok = if (media) CompanionMedia.baseMatches(base, CompanionMedia.baseName(n))
                else CompanionMedia.baseMatches(base, CompanionMedia.baseName(n))
                if (ok) return Sibling(cand, n, sizeOf(cand))
            }
        }
        return null
    }

    /** 同一个目录里叫 [fileName] 的文件可能长在哪几种 URI 上 */
    private fun candidateUris(uri: Uri, parentId: String, fileName: String): List<Uri> {
        val out = ArrayList<Uri>()
        if (uri.scheme != "content") return out
        val authority = uri.authority ?: return out
        if (parentId.isNotEmpty()) {
            out.add(DocumentsContract.buildDocumentUri(authority, "$parentId/$fileName"))
        }
        for (tree in authorizedTrees()) {
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            if (treeId.isEmpty()) continue
            // 收藏的目录常常是上层目录（例如收藏了 Pictures，文件在 Pictures/7 - UVs 里）：
            // 先按文件真正所在的目录拼（能配对到深层文件夹），再退一层试直接放在授权目录根下的同名文件
            if (parentId.isNotEmpty() && (parentId == treeId || parentId.startsWith("$treeId/"))) {
                out.add(DocumentsContract.buildDocumentUriUsingTree(tree, "$parentId/$fileName"))
            }
            out.add(DocumentsContract.buildDocumentUriUsingTree(tree, "$treeId/$fileName"))
        }
        return out.distinct()
    }

    /** 用户通过“授权所在文件夹”给过权限的目录 */
    fun authorizedTrees(): List<Uri> =
        context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }

    /** 记住一个目录的读取权限（OpenDocumentTree 的结果） */
    fun persistTreePermission(treeUri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                treeUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    /** 收回一个目录的长期授权（取消收藏、且没有别的收藏指向同一目录时调用） */
    fun releaseTreePermission(treeUri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                treeUri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    // ---------------- 收藏目录的直接浏览（快速访问，不经过系统选择器）----------------

    /** 授权目录里的一个条目（子目录或文件） */
    data class FolderEntry(
        val name: String,
        val docId: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long,
        val mimeType: String
    ) {
        val isSubtitle: Boolean get() = isSubtitleName(name)
        val isMedia: Boolean get() = CompanionMedia.isMedia(name)
    }

    /** 某个目录 id 在授权目录里的显示路径（面包屑用），例如 `Pictures › 7 - UVs` */
    fun pathUnderTree(treeDocId: String, docId: String): String =
        com.subtitleedit.mobile.core.FavoriteMemory.relativePathUnder(treeDocId, docId)
            ?.split('/')?.filter { it.isNotEmpty() }?.joinToString(" › ") ?: ""

    /**
     * 列出已授权目录里 [parentDocId] 下的内容（子目录在前，同类按名字排）。
     * 失败时返回异常：授权被收回、目录被删除、provider 不支持都能走到这里。
     */
    fun listFolder(treeUri: Uri, parentDocId: String, limit: Int = 400): Result<List<FolderEntry>> =
        runCatching {
            var out = queryChildren(treeUri, parentDocId, limit)
            // 外部存储的根目录有个坑：`primary:Pictures` 列不出子项，
            // 同一个目录写成 `primary:Pictures/` 才有结果（DocumentsUI 的 ExternalStorageProvider）
            if (out.isEmpty() && !parentDocId.endsWith("/")) {
                out = queryChildren(treeUri, "$parentDocId/", limit)
            }
            out.sortedWith(
                compareByDescending<FolderEntry> { it.isDirectory }.thenBy { it.name.lowercase() }
            )
        }

    /** 真正去 provider 查一次子项；查不到返回空列表（不抛） */
    private fun queryChildren(treeUri: Uri, parentDocId: String, limit: Int): List<FolderEntry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val out = ArrayList<FolderEntry>()
        runCatching {
            context.contentResolver.query(children, projection, null, null, null)?.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val timeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idIdx < 0 || nameIdx < 0) return@use
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getString(idIdx) ?: continue
                    val name = c.getString(nameIdx) ?: continue
                    val mime = mimeIdx.takeIf { it >= 0 }?.let { c.getString(it) }.orEmpty()
                    val size = sizeIdx.takeIf { it >= 0 && !c.isNull(sizeIdx) }?.let { c.getLong(it) } ?: 0L
                    val time = timeIdx.takeIf { it >= 0 && !c.isNull(timeIdx) }?.let { c.getLong(it) } ?: 0L
                    out.add(
                        FolderEntry(
                            name = name,
                            docId = id,
                            isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            sizeBytes = size,
                            lastModified = time,
                            mimeType = mime
                        )
                    )
                }
            }
        }
        return out
    }

    /** 已授权目录里某个文档 id 对应的地址（可直接 openInputStream） */
    fun uriInTree(treeUri: Uri, docId: String): Uri? = runCatching {
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
    }.getOrNull()

    /** 授权目录本身指向的文档 id */
    fun treeDocumentId(treeUri: Uri): String? = runCatching {
        DocumentsContract.getTreeDocumentId(treeUri)
    }.getOrNull()?.takeIf { it.isNotEmpty() }

    /** 授权目录自己的显示名（provider 给的名字，SD 卡卷这类比路径末段更准）；拿不到返回 null */
    fun treeDisplayName(treeUri: Uri, treeDocId: String): String? = runCatching {
        val c = context.contentResolver.query(
            DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
        )
        c?.use {
            val i = it.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            if (i >= 0 && it.moveToFirst()) it.getString(i) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * 最近记录里的文件读不动时（授权过期、重装过、系统没给可保存的授权），
     * 从已经授权过的目录（收藏的常用文件夹）里把**同一个文件**找回来：
     * 先试路径最深的那个授权目录，成功返回可直接打开的地址。
     */
    fun findInAuthorizedTrees(fileUri: Uri): Uri? {
        if (fileUri.scheme != "content") return null
        val targetId = runCatching { DocumentsContract.getDocumentId(fileUri) }.getOrNull()
            ?: com.subtitleedit.mobile.core.FavoriteMemory.docIdOf(fileUri.toString())
        if (targetId.isNullOrEmpty()) return null
        val trees = authorizedTrees()
            .sortedByDescending { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrDefault("").length }
        for (tree in trees) {
            val built = uriInTree(tree, targetId) ?: continue
            if (canRead(built)) return built
        }
        return null
    }

    /**
     * 把一条打不开的旧地址换成一个仍然可用的地址，两条路都试：
     *  1) 它本来就是文档地址 → 挂到已授权（收藏）的目录下面重新拼一遍；
     *  2) 老版本从文件管理器拿到的是 `file:///storage/emulated/0/…` → 先换成文档 id，再走第 1 条。
     * 全都失败返回 null，界面据此给出“请用常用文件夹重新进入”的可操作提示。
     */
    fun recoverUri(stored: Uri): Uri? {
        if (stored.scheme == "file") {
            val docId = com.subtitleedit.mobile.core.FavoriteMemory
                .docIdForFileSystemPath(stored.path.orEmpty())
            if (docId != null) {
                uriForDocId(docId)?.let { return it }
            }
            // file:// 地址在没有权限时本来就读不动，直接交给调用方报错
            return null
        }
        val direct = findInAuthorizedTrees(stored)
        if (direct != null) return direct
        val docId = com.subtitleedit.mobile.core.FavoriteMemory.docIdOf(stored.toString())
        return docId?.let { uriForDocId(it) }
    }

    /**
     * 按文档 id 找一个能打开的地址：只试**路径盖得住它的已授权目录**
     * （收藏的常用文件夹），不碰没有权限的 provider。
     */
    fun uriForDocId(docId: String): Uri? {
        val trees = authorizedTrees()
            .sortedByDescending { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrDefault("").length }
        for (tree in trees) {
            val treeId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: continue
            if (com.subtitleedit.mobile.core.FavoriteMemory.relativePathUnder(treeId, docId) == null) continue
            val built = uriInTree(tree, docId) ?: continue
            if (canRead(built)) return built
        }
        return null
    }

    /** 这个地址现在还读得动吗（点历史记录之前先探一下，避免“点了没反应”） */
    fun canAccess(uri: Uri): Boolean = canRead(uri)

    private fun canRead(uri: Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.read(ByteArray(1)) }
        true
    }.getOrDefault(false)

    private fun sizeOf(uri: Uri): Long = runCatching {
        val c = context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_SIZE),
            null, null, null
        )
        c?.use {
            val i = it.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            if (i >= 0 && it.moveToFirst() && !it.isNull(i)) it.getLong(i) else 0L
        } ?: 0L
    }.getOrDefault(0L)

    fun isSupportedSubtitle(name: String): Boolean = isSubtitleName(name)

    companion object {
        /** 按扩展名判断是不是受支持的字幕文件（嵌套的 FolderEntry 也要用，所以放这里） */
        fun isSubtitleName(name: String): Boolean =
            SubtitleFormats.all.any { f -> f.extensions.any { name.lowercase().endsWith(".$it") } }
    }
}
