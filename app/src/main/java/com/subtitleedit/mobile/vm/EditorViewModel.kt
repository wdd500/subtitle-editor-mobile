package com.subtitleedit.mobile.vm

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import com.subtitleedit.mobile.core.EditOps
import com.subtitleedit.mobile.core.FavoriteFolder
import com.subtitleedit.mobile.core.FavoriteMemory
import com.subtitleedit.mobile.core.HistoryStack
import com.subtitleedit.mobile.core.ListColumns
import com.subtitleedit.mobile.core.Paragraph
import com.subtitleedit.mobile.core.ReadingMemory
import com.subtitleedit.mobile.core.ReadingPosition
import com.subtitleedit.mobile.core.RecentItem
import com.subtitleedit.mobile.core.Subtitle
import com.subtitleedit.mobile.core.SubtitleFormat
import com.subtitleedit.mobile.core.SubtitleFormats
import com.subtitleedit.mobile.core.TextFormatting
import com.subtitleedit.mobile.data.Prefs
import com.subtitleedit.mobile.data.Saf
import com.subtitleedit.mobile.data.SubtitleFileRepo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** 播放器桥：由 UI 层注入，ViewModel 通过它控制视频 */
interface PlayerBridge {
    val hasVideo: Boolean
    fun seekTo(ms: Long)
    fun currentTimeMs(): Long
    fun playPauseToggle()
}

/** 文档级状态（低频变化：打开/保存/撤销等） */
data class DocState(
    val hasSubtitle: Boolean = false,
    val fileName: String = "",
    val formatName: String = "",
    val cueCount: Int = 0,
    val dirty: Boolean = false,
    val videoName: String = "",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val listFontSp: Float = 15f,
    val overlayFontSp: Float = 20f,
    val autoScroll: Boolean = true,
    val fps: Double = 25.0,
    val themeMode: Int = 0,
    val columns: ListColumns = ListColumns.ALL,
    val overlayVisible: Boolean = true,
    val controlsVisible: Boolean = true,
    val expandLongCues: Boolean = true
)

/** 播放级状态（高频变化：播放位置/当前行） */
data class PlaybackState(
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val isPlaying: Boolean = false,
    val currentCueIndex: Int = -1,
    val selectedCueIndex: Int = -1
)

data class SnackBar(val id: Long, val text: String)

/** 一次性“跳转请求”：打开文件后把列表滚到上次阅读的位置 */
data class RestoreRequest(val id: Long, val index: Int, val offset: Int)

/** 一次性“让这一行可见”请求：控制条切换上/下一条、编辑弹层翻页时发出 */
data class RevealRequest(val id: Long, val index: Int)

/**
 * 编辑器 ViewModel —— 对应 Subtitle Edit 主窗体 (SubtitleForm) 的职责：
 * 持有当前字幕文档、历史栈、播放同步、以及所有编辑命令。
 */
class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SubtitleFileRepo(app)
    val prefs = Prefs(app)

    private var subtitle = Subtitle()
    private var sourceUri: Uri? = null
    var videoUri: Uri? = null
        private set
    private var currentFormat: SubtitleFormat = SubtitleFormats.srt
    private val history = HistoryStack()

    /** 当前列表可见位置（由 UI 滚动回调更新），退出/切文件时写入 Prefs */
    private var lastRowIndex = 0
    private var lastRowOffset = 0
    private var restoreSeq = 0L

    private val _restore = MutableStateFlow<RestoreRequest?>(null)
    val restore: StateFlow<RestoreRequest?> = _restore.asStateFlow()

    /** UI 侧的“把这一行滚到可见”请求（控制条 / 编辑弹层翻页触发） */
    private var revealSeq = 0L
    private val _reveal = MutableStateFlow<RevealRequest?>(null)
    val reveal: StateFlow<RevealRequest?> = _reveal.asStateFlow()

    var playerBridge: PlayerBridge? = null

    private val _doc = MutableStateFlow(DocState().withSettings())
    val doc: StateFlow<DocState> = _doc.asStateFlow()

    private val _play = MutableStateFlow(PlaybackState())
    val play: StateFlow<PlaybackState> = _play.asStateFlow()

    /** 文档版本号：编辑操作后 +1，驱动列表重组 */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /**
     * 提示消息通道。
     *
     * 之前用的是无缓冲 SharedFlow + tryEmit：**没有订阅者或订阅者正忙时 tryEmit 会直接丢弃**。
     * 界面上的 Snackbar 显示期间收集协程是挂起的，所以「打开失败」这类关键提示经常发不出去，
     * 用户看到的就是“点了没反应”。现在给 16 条缓冲，消息排队显示，不会丢。
     */
    private val _snack = MutableSharedFlow<SnackBar>(
        extraBufferCapacity = 16,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val snack: SharedFlow<SnackBar> = _snack.asSharedFlow()

    private var snackbarId = 0L

    val paragraphs: List<Paragraph> get() = subtitle.paragraphs

    // ---------------- 文件 ----------------

    // ---------------- 点历史记录打开 ----------------

    /**
     * 点首页“最近打开 / 继续上次”。
     *
     * 修的是“点了没反应”：以前地址一失效（重装过、系统没给可长期保存的授权、文件被移动）
     * 就直接抛 SecurityException，界面只剩一条容易被吞掉的提示，看起来像没点上。
     * 现在先探一次这个地址还能不能读；不能就读**同一个文件**——把它挂到已授权
     * （收藏的常用文件夹）目录下重新拼地址，成功就把历史记录换成新地址，下次点即直达；
     * 再不行就给一条照着做就能补救的说明。
     */
    fun openRecent(item: RecentItem) {
        val stored = Prefs.parseUri(item.uriString)
        val usable = if (repo.canAccess(stored)) stored else repo.recoverUri(stored)
        if (usable == null) {
            msg(
                "这条记录打不开了：文件可能被改名、移动，或这台机器上的访问授权已失效。" +
                    "用首页「常用文件夹」进到目录里选它，之后每次都能一步直达。"
            )
            return
        }
        if (usable.toString() != item.uriString) {
            prefs.replaceRecentUri(item.uriString, usable.toString())
            msg("已重新连上这个文件（换了访问地址），下次直接点开就行")
        }
        if (item.isSubtitle) openSubtitle(usable) else openVideo(usable)
    }

    /** 单独删掉一条历史记录（打不开的旧记录逐条清，不用全清） */
    fun removeRecent(item: RecentItem) {
        prefs.removeRecent(item.uriString)
        msg("已从最近打开里移除：${item.name}")
    }

    fun clearRecentFiles() {
        prefs.clearRecent()
        msg("已清除最近打开记录")
    }

    // ---------------- 收藏的常用文件夹（快速访问） ----------------

    /**
     * 收藏列表（首页“常用文件夹”区）。
     *
     * 这条路替代了“记住上次浏览的文件夹”：起始位置只是给系统选择器的**建议**，
     * 小米 / 澎湃这类实测会直接忽略，我们既控制不了也验证不了。收藏不一样——
     * 我们拿的是目录的长期授权，**自己列目录、自己打开文件**，一点就直达，
     * 任何机器上行为都一样。
     */
    fun favoriteFolders(): List<FavoriteFolder> = prefs.favoriteFolders()

    /** 收藏一个文件夹：先记下位置，再把读权限长期存住（重启、重装后仍然能用） */
    fun addFavoriteFolder(treeUri: Uri) {
        val docId = repo.treeDocumentId(treeUri)
        if (docId == null) {
            msg("这个目录没法收藏：系统没告诉我们它在哪里")
            return
        }
        repo.persistTreePermission(treeUri)
        val label = repo.treeDisplayName(treeUri, docId) ?: FavoriteMemory.nameOfDocId(docId)
        prefs.addFavoriteFolder(
            FavoriteFolder(treeUri.toString(), docId, label, System.currentTimeMillis())
        )
        msg("已加入常用文件夹：" + FavoriteMemory.folderPathLabel(docId, treeUri.authority.orEmpty()))
        // 收藏本身就是一份目录授权，顺手补一次同目录自动配对
        val sub = sourceUri
        if (sub != null && videoUri == null) autoOpenCompanionMedia(sub)
        val media = videoUri
        if (media != null && sourceUri == null) autoOpenCompanionSubtitle(media)
    }

    /** 取消收藏：没有别的收藏指向同一个目录时才收回授权（否则自动配对会跟着失效） */
    fun removeFavoriteFolder(folder: FavoriteFolder) {
        val rest = prefs.removeFavoriteFolder(folder.treeUri)
        if (!FavoriteMemory.stillUsed(rest, folder.treeUri)) {
            repo.releaseTreePermission(Prefs.parseUri(folder.treeUri))
        }
        msg("已移出常用文件夹：${folder.name}")
    }

    fun clearFavoriteFolders() {
        val trees = favoriteFolders().map { it.treeUri }.distinct()
        prefs.clearFavoriteFolders()
        trees.forEach { repo.releaseTreePermission(Prefs.parseUri(it)) }
        msg("已清除全部常用文件夹（同时收回这些目录的访问授权）")
    }

    /** 浏览收藏目录里的内容用的快照（界面直接画它） */
    data class FolderBrowse(
        val folder: FavoriteFolder,
        val docId: String,
        val crumb: String,
        val entries: List<SubtitleFileRepo.FolderEntry>,
        val error: String?
    )

    /** 列一个收藏目录（或其子目录）；失败时带回可读原因，不让界面空白 */
    fun browseFolder(folder: FavoriteFolder, docId: String = folder.docId): FolderBrowse {
        val tree = Prefs.parseUri(folder.treeUri)
        val result = repo.listFolder(tree, docId)
        return FolderBrowse(
            folder = folder,
            docId = docId,
            crumb = FavoriteMemory.folderPathLabel(docId, tree.authority.orEmpty()),
            entries = result.getOrDefault(emptyList()),
            error = result.exceptionOrNull()?.let { browseFailureText(it) }
        )
    }

    /** 在收藏目录里点开一个条目：字幕走字幕流程，媒体走媒体流程 */
    fun openFromFavorite(folder: FavoriteFolder, entry: SubtitleFileRepo.FolderEntry) {
        val uri = repo.uriInTree(Prefs.parseUri(folder.treeUri), entry.docId)
        if (uri == null) {
            msg("打不开：这个位置拼不出有效的文件地址")
            return
        }
        if (entry.isSubtitle) openSubtitle(uri) else openVideo(uri)
    }

    private fun browseFailureText(t: Throwable): String = when (t) {
        is SecurityException -> "这个目录的访问授权已经失效，请重新添加常用文件夹"
        else -> "读不了这个目录：${t.message ?: "未知错误"}（可能已被删除或改名）"
    }

    /** 诊断用：设备与系统自带文件选择器（出问题时截图这一行就能判断环节） */
    fun pickerDiagnosis(): String {
        val ctx = getApplication<Application>()
        val intent = Saf.openDocumentIntent(Saf.subtitleMimes)
        val ri = runCatching {
            ctx.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull()
        val picker = ri?.activityInfo?.packageName ?: "未找到"
        val device = listOfNotNull(Build.BRAND.takeIf { !it.isNullOrBlank() }, Build.MODEL.takeIf { !it.isNullOrBlank() })
            .joinToString(" ")
        return "$device · Android ${Build.VERSION.RELEASE} · 选择器 $picker"
    }

    fun openSubtitle(uri: Uri, fromUser: Boolean = true) {
        // 切换文件前先把当前文件的阅读位置落盘
        persistReadingPosition()
        repo.readSubtitle(uri).onSuccess { opened ->
            subtitle = opened.subtitle
            sourceUri = uri
            currentFormat = opened.format
            history.clear()
            prefs.addRecent(uri, opened.displayName, true)
            lastRowIndex = 0
            lastRowOffset = 0
            _doc.value = _doc.value.copy(
                hasSubtitle = true,
                fileName = opened.displayName,
                formatName = opened.format.name,
                cueCount = subtitle.count,
                dirty = false,
                canUndo = false,
                canRedo = false
            )
            _play.value = _play.value.copy(selectedCueIndex = -1, currentCueIndex = -1)

            // 阅读位置记忆：定位到上次退出时所在的那一行
            val saved = prefs.readingPosition(uri.toString())
            val resumeIndex = if (saved != null && prefs.rememberPosition)
                ReadingMemory.resolve(saved, subtitle.paragraphs) else -1
            val resume = resumeIndex >= 0 && (resumeIndex > 0 || saved!!.scrollOffset > 0)
            if (resume) {
                _play.value = _play.value.copy(selectedCueIndex = resumeIndex)
                _restore.value = RestoreRequest(++restoreSeq, resumeIndex, saved!!.scrollOffset)
            } else {
                _restore.value = null
            }
            bump()
            val suffix = if (resume) " · ${saved!!.describe()}" else ""
            msg("已加载 ${opened.displayName}（${subtitle.count} 条，${opened.charsetName}）$suffix")

            // 同目录同名视频/音频：顺手一起打开（已经加载了媒体就不动）
            if (videoUri == null) autoOpenCompanionMedia(uri)
        }.onFailure {
            msg(openFailureText(it))
        }
    }

    fun openVideo(uri: Uri, fromUser: Boolean = true) {
        videoUri = uri
        prefs.addRecent(uri, repo.displayName(uri), false)
        _doc.value = _doc.value.copy(videoName = repo.displayName(uri))
        _play.value = PlaybackState()
        msg("已加载媒体：${repo.displayName(uri)}")

        // 同目录同名字幕：没有加载字幕时顺手一起打开
        if (sourceUri == null) autoOpenCompanionSubtitle(uri)
    }

    /** 换字幕/换视频都走同一个入口：编辑页菜单里“更换”即用这个 */
    fun replaceSubtitle(uri: Uri) = openSubtitle(uri)

    fun replaceMedia(uri: Uri) = openVideo(uri)

    /** 放弃当前媒体，只留字幕（编辑页“关闭视频”） */
    fun closeMedia() {
        videoUri = null
        _doc.value = _doc.value.copy(videoName = "")
        _play.value = PlaybackState()
        msg("已关闭视频/音频，字幕仍保留")
    }

    private fun autoOpenCompanionMedia(subtitleUri: Uri) {
        val s = repo.findCompanionMedia(subtitleUri, videoUri)
        if (s != null) {
            openVideo(s.uri, fromUser = false)
            msg("已自动配对加载同目录媒体：${s.name}")
        } else if (repo.authorizedTrees().isEmpty()) {
            msg("提示：把视频所在文件夹加进首页「常用文件夹」，打开字幕会自动加载同名视频/音频")
        }
    }

    private fun autoOpenCompanionSubtitle(mediaUri: Uri) {
        val s = repo.findCompanionSubtitle(mediaUri, sourceUri)
        if (s != null) {
            openSubtitle(s.uri, fromUser = false)
            msg("已自动配对加载同目录字幕：${s.name}")
        } else if (repo.authorizedTrees().isEmpty()) {
            msg("提示：把字幕所在文件夹加进首页「常用文件夹」，打开视频会自动加载同名字幕")
        }
    }

    fun closeFile() {
        persistReadingPosition()
        subtitle = Subtitle()
        sourceUri = null
        videoUri = null
        history.clear()
        lastRowIndex = 0
        lastRowOffset = 0
        _restore.value = null
        _reveal.value = null
        _doc.value = DocState().withSettings()
        _play.value = PlaybackState()
        bump()
    }

    // ---------------- 阅读位置记忆 ----------------

    /** UI 滚动时上报（按行粒度，调用开销很小） */
    fun noteReadingPosition(index: Int, offset: Int) {
        lastRowIndex = index
        lastRowOffset = offset.coerceAtLeast(0)
        if (index > 0) persistReadingPosition()
    }

    /** 把当前可见行写入 Prefs，键为字幕文件 Uri */
    fun persistReadingPosition() {
        val uri = sourceUri ?: return
        if (!prefs.rememberPosition) return
        // 已经在开头就不算“读到哪里”，顺手清掉旧记忆
        if (lastRowIndex == 0 && lastRowOffset == 0) {
            prefs.clearReadingPosition(uri.toString())
            return
        }
        val p = subtitle.paragraphs.getOrNull(lastRowIndex) ?: return
        prefs.saveReadingPosition(
            uri.toString(),
            ReadingPosition(
                cueIndex = lastRowIndex,
                scrollOffset = lastRowOffset,
                anchorStartMs = p.startTime.totalMilliseconds,
                totalCues = subtitle.count,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    /** UI 完成一次跳转后调用，避免重复滚动 */
    fun consumeRestore(id: Long) {
        if (_restore.value?.id == id) _restore.value = null
    }

    /** 设置里关掉记忆时，顺手清掉已存的记忆 */
    fun setRememberPosition(enabled: Boolean) {
        prefs.rememberPosition = enabled
        if (!enabled) {
            prefs.clearReadingPositions()
            _restore.value = null
        }
        refreshSettings()
    }

    /** 手动清除当前文件的阅读位置（“从头开始看”） */
    fun forgetReadingPosition() {
        val uri = sourceUri ?: return
        prefs.clearReadingPosition(uri.toString())
        lastRowIndex = 0
        lastRowOffset = 0
        msg("已清除该文件的阅读位置记忆")
    }

    /** 设置面板：清除全部文件的阅读位置记忆 */
    fun clearAllReadingPositions() {
        prefs.clearReadingPositions()
        _restore.value = null
        lastRowIndex = 0
        lastRowOffset = 0
        msg("已清除全部阅读位置记忆")
    }

    fun sourceUriString(): String? = sourceUri?.toString()

    fun saveCurrent() {
        val uri = sourceUri ?: run { msg("新文件请使用“另存为”"); return }
        repo.writeSubtitle(uri, subtitle, currentFormat)
            .onSuccess {
                _doc.value = _doc.value.copy(dirty = false)
                msg("已保存：${repo.displayName(uri)}")
            }
            .onFailure { msg("保存失败：${it.message}") }
    }

    /** 另存为：UI 通过 SAF CreateDocument 拿到新 Uri 后调用 */
    fun saveAs(uri: Uri, formatName: String) {
        val format = SubtitleFormats.byName(formatName)
        repo.writeSubtitleNew(uri, subtitle, format)
            .onSuccess {
                currentFormat = format
                sourceUri = uri
                // 另存后的新地址也进历史，下次从首页就能直接打开（授权在写入时已存成可长期保存）
                prefs.addRecent(uri, repo.displayName(uri), true)
                _doc.value = _doc.value.copy(
                    hasSubtitle = true,
                    fileName = repo.displayName(uri),
                    formatName = format.name,
                    dirty = false
                )
                msg("已另存为：${repo.displayName(uri)}（${format.name}）")
            }
            .onFailure { msg("保存失败：${it.message}") }
    }

    // ---------------- 播放同步 ----------------

    /** UI 播放器轮询回调 */
    fun onPlayerPosition(ms: Long, durMs: Long, isPlaying: Boolean) {
        val cur = _play.value
        if (ms != cur.positionMs || isPlaying != cur.isPlaying || durMs != cur.durationMs) {
            _play.value = cur.copy(positionMs = ms, isPlaying = isPlaying, durationMs = durMs)
        }
        val cue = subtitle.indexOfTimeMs(ms)
        if (cue != cur.currentCueIndex) {
            _play.value = _play.value.copy(currentCueIndex = cue)
        }
    }

    fun seekToMs(ms: Long) {
        val hasVideo = playerBridge?.hasVideo == true
        if (hasVideo) playerBridge?.seekTo(ms)
        val cur = _play.value.copy(positionMs = ms)
        // 没有视频时没有播放轮询，这里直接按时间推算当前行，保证高亮/跟随滚动都成立
        _play.value = if (hasVideo) cur else cur.copy(currentCueIndex = subtitle.indexOfTimeMs(ms))
    }

    fun seekBy(deltaMs: Long) {
        seekToMs((_play.value.positionMs + deltaMs).coerceAtLeast(0))
    }

    /** 控制条“上一条/下一条”：定位视频，同时让列表把这一行滚到可见 */
    fun goCue(index: Int) {
        val p = subtitle.paragraphs.getOrNull(index) ?: return
        _play.value = _play.value.copy(selectedCueIndex = index)
        seekToMs(p.startTime.totalMilliseconds)
        requestReveal(index)
    }

    /** 请求列表把某一行滚到可见（已可见则 UI 会跳过，不会抖动） */
    fun requestReveal(index: Int) {
        if (index !in subtitle.paragraphs.indices) return
        _reveal.value = RevealRequest(++revealSeq, index)
    }

    /** UI 完成一次“滚到可见”后调用，避免重复滚动 */
    fun consumeReveal(id: Long) {
        if (_reveal.value?.id == id) _reveal.value = null
    }

    fun onCueClicked(index: Int) {
        _play.value = _play.value.copy(selectedCueIndex = index)
        if (playerBridge?.hasVideo == true) {
            playerBridge?.seekTo(subtitle.paragraphs[index].startTime.totalMilliseconds)
        }
    }

    fun selectCue(index: Int) {
        _play.value = _play.value.copy(selectedCueIndex = index)
    }

    // ---------------- 编辑命令（全部先压快照） ----------------

    private fun beforeChange() {
        history.snapshotBeforeChange(subtitle)
    }

    private fun afterChange() {
        _doc.value = _doc.value.copy(
            dirty = true, cueCount = subtitle.count,
            canUndo = history.canUndo, canRedo = history.canRedo
        )
        bump()
    }

    private fun bump() {
        _version.value++
    }

    fun insertAfter(index: Int): Int {
        beforeChange()
        val newIndex = EditOps.insertEmptyAfter(subtitle, index, prefs.fps)
        afterChange()
        _play.value = _play.value.copy(selectedCueIndex = newIndex)
        return newIndex
    }

    fun appendCue(): Int = insertAfter(subtitle.count - 1)

    /** 在当前播放/定位时间点新建一条 2 秒字幕（手机端快捷录入） */
    fun newCueAtPosition(posMs: Long): Int {
        beforeChange()
        val p = Paragraph(
            0,
            com.subtitleedit.mobile.core.TimeCode.fromTotalMillis(posMs.coerceAtLeast(0)),
            com.subtitleedit.mobile.core.TimeCode.fromTotalMillis(posMs.coerceAtLeast(0) + 2_000),
            ""
        )
        subtitle.paragraphs.add(p)
        subtitle.sortAndFix()
        val idx = subtitle.paragraphs.indexOf(p)
        afterChange()
        _play.value = _play.value.copy(selectedCueIndex = idx)
        return idx
    }

    fun deleteCue(index: Int) {
        beforeChange()
        EditOps.delete(subtitle, index)
        afterChange()
        val sel = _play.value.selectedCueIndex.coerceAtMost(subtitle.count - 1)
        _play.value = _play.value.copy(selectedCueIndex = sel)
    }

    fun duplicateCue(index: Int): Int {
        beforeChange()
        val newIndex = EditOps.duplicate(subtitle, index)
        afterChange()
        _play.value = _play.value.copy(selectedCueIndex = newIndex)
        return newIndex
    }

    fun mergeWithNext(index: Int): Boolean {
        if (index < 0 || index + 1 >= subtitle.count) return false
        beforeChange()
        EditOps.mergeWithNext(subtitle, index)
        afterChange()
        return true
    }

    /** 编辑弹层“应用”：文本 + 开始/结束时间一次性提交 */
    fun applyCueEdit(index: Int, text: String, startMs: Long, endMs: Long) {
        val p = subtitle.paragraphs.getOrNull(index) ?: return
        if (p.text == text && p.startTime.totalMilliseconds == startMs && p.endTime.totalMilliseconds == endMs) return
        beforeChange()
        p.text = text
        p.startTime = com.subtitleedit.mobile.core.TimeCode.fromTotalMillis(startMs)
        p.endTime = com.subtitleedit.mobile.core.TimeCode.fromTotalMillis(endMs)
        afterChange()
    }

    /** 拆分：caret 为编辑框光标位置 */
    fun splitAtCaret(index: Int, caret: Int): Int {
        beforeChange()
        val newIndex = EditOps.splitAtCaret(subtitle, index, caret)
        if (newIndex < 0) {
            history.rollback()?.let { subtitle = it }
            return -1
        }
        afterChange()
        _play.value = _play.value.copy(selectedCueIndex = newIndex)
        return newIndex
    }

    fun shiftAllTimes(deltaMs: Long) {
        if (deltaMs == 0L) return
        beforeChange()
        EditOps.shiftAll(subtitle, deltaMs)
        afterChange()
        msg("已平移全部字幕 ${deltaMs}ms")
    }

    fun shiftFromSelected(deltaMs: Long) {
        if (deltaMs == 0L) return
        val idx = _play.value.selectedCueIndex
        if (idx < 0) { msg("请先选中一行"); return }
        beforeChange()
        EditOps.shiftTimesFrom(subtitle, idx, deltaMs)
        afterChange()
        msg("已从第 ${idx + 1} 行起平移 ${deltaMs}ms")
    }

    fun adjustDuration(index: Int, deltaMs: Long) {
        beforeChange()
        EditOps.adjustDuration(subtitle, index, deltaMs)
        afterChange()
    }

    fun casingAll(mode: TextFormatting.CasingMode) {
        beforeChange()
        EditOps.applyCasingAll(subtitle, mode)
        afterChange()
    }

    fun fixCommonErrors() {
        beforeChange()
        subtitle.fixCommonErrors()
        afterChange()
        msg("已修复常见错误（时长/重叠/排序）")
    }

    fun replaceAll(query: String, replacement: String, matchCase: Boolean): Int {
        if (query.isEmpty()) return 0
        beforeChange()
        val n = EditOps.replaceAll(subtitle, query, replacement, matchCase)
        if (n == 0) {
            history.rollback()?.let { subtitle = it }
            return 0
        }
        afterChange()
        return n
    }

    fun findNext(query: String, fromIndex: Int): Int = EditOps.findNext(subtitle, query, fromIndex)

    fun replaceOneAt(index: Int, query: String, replacement: String, matchCase: Boolean) {
        beforeChange()
        val n = EditOps.replaceOne(subtitle, index, query, replacement, matchCase)
        if (n == 0) {
            history.rollback()
            return
        }
        afterChange()
    }

    // ---------------- 撤销 / 重做 ----------------

    fun undo() {
        val prev = history.undo(subtitle) ?: return
        subtitle = prev
        sourceUri?.let { } // uri 不变
        afterChange()
        msg("已撤销")
    }

    fun redo() {
        val next = history.redo(subtitle) ?: return
        subtitle = next
        afterChange()
        msg("已重做")
    }

    // ---------------- 设置 ----------------

    /** 把 Prefs 中的显示设置一次性投射到 DocState */
    private fun DocState.withSettings(): DocState = copy(
        listFontSp = prefs.listFontSp,
        overlayFontSp = prefs.overlayFontSp,
        autoScroll = prefs.autoScroll,
        fps = prefs.fps,
        themeMode = prefs.themeMode,
        columns = prefs.columns(),
        overlayVisible = prefs.overlayVisible,
        controlsVisible = prefs.controlsVisible,
        expandLongCues = prefs.expandLongCues
    )

    fun refreshSettings() {
        _doc.value = _doc.value.withSettings()
        bump()
    }

    /** 列表列显隐（序号 / 开始 / 结束 / 时长）：立即持久化并刷新界面 */
    fun setColumns(columns: ListColumns) {
        if (columns == prefs.columns()) return
        prefs.setColumns(columns)
        refreshSettings()
    }

    fun setOverlayVisible(visible: Boolean) {
        if (prefs.overlayVisible == visible) return
        prefs.overlayVisible = visible
        refreshSettings()
    }

    /** 视频下方字幕控制区的显示 / 隐藏（持久化，重启后保持） */
    fun setControlsVisible(visible: Boolean) {
        if (prefs.controlsVisible == visible) return
        prefs.controlsVisible = visible
        refreshSettings()
    }

    /** 超长字幕是否自动增高显示全文 */
    fun setExpandLongCues(expand: Boolean) {
        if (prefs.expandLongCues == expand) return
        prefs.expandLongCues = expand
        refreshSettings()
    }

    // ---------------- 其它 ----------------

    override fun onCleared() {
        persistReadingPosition()
        super.onCleared()
    }

    /** UI 主动提示（如查找替换结果） */
    fun notify(text: String) = msg(text)

    /** 打开失败的友好文案：区分“权限失效/文件不存在/格式解析失败” */
    private fun openFailureText(t: Throwable): String = when (t) {
        is SecurityException -> "没有该文件的访问权限（可能已移除或重装过），请通过“打开字幕文件”重新选择"
        is java.io.FileNotFoundException -> "文件不存在或已被移动、改名"
        else -> "无法解析该字幕文件: ${t.message}"
    }

    private fun msg(text: String) {
        _snack.tryEmit(SnackBar(++snackbarId, text))
    }
}
