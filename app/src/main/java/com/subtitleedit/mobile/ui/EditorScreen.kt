package com.subtitleedit.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.TextFormatting
import com.subtitleedit.mobile.data.CreateDocumentContract
import com.subtitleedit.mobile.data.OpenDocumentContract
import com.subtitleedit.mobile.data.OpenTreeContract
import com.subtitleedit.mobile.data.Saf
import com.subtitleedit.mobile.vm.EditorViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 编辑器主界面 —— 对应 Subtitle Edit 主窗体的移动端重排：
 * 宽屏（横屏/平板）左右分栏：左视频+控制、右字幕列表；
 * 窄屏（竖屏手机）上下排列。编辑/对话框以底部弹层与对话框呈现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: EditorViewModel, onExit: () -> Unit) {
    val doc by vm.doc.collectAsState()
    val play by vm.play.collectAsState()
    val version by vm.version.collectAsState()
    val restore by vm.restore.collectAsState()
    val revealReq by vm.reveal.collectAsState()
    val scope = rememberCoroutineScope()
    // 打开文件时直接以“上次阅读位置”作为列表初始位置，避免先画顶部再跳转的闪动
    val bootRestore = remember { vm.restore.value }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = bootRestore?.index ?: 0,
        initialFirstVisibleItemScrollOffset = bootRestore?.offset ?: 0
    )

    var editIndex by rememberSaveable { mutableStateOf(-1) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var showPlayer by rememberSaveable { mutableStateOf(true) }
    var menuOpen by remember { mutableStateOf(false) }
    var closeConfirm by remember { mutableStateOf(false) }
    var pendingFormat by remember { mutableStateOf<String?>(null) }

    // 文件选择器：只负责“选一个文件”，起始位置不再干预（各家 ROM 的选择器会忽略它）。
    // 想快速进常用目录走首页的「常用文件夹」，那套由应用自己列目录、自己打开文件。
    val openSubLauncher = rememberLauncherForActivityResult(OpenDocumentContract()) { uri ->
        if (uri != null) vm.openSubtitle(uri)
    }
    val openVideoLauncher = rememberLauncherForActivityResult(OpenDocumentContract()) { uri ->
        if (uri != null) vm.openVideo(uri)
    }
    val createDocLauncher = rememberLauncherForActivityResult(CreateDocumentContract()) { uri ->
        val fmt = pendingFormat
        if (uri != null && fmt != null) vm.saveAs(uri, fmt)
        pendingFormat = null
    }
    val treeLauncher = rememberLauncherForActivityResult(OpenTreeContract()) { tree ->
        if (tree != null) vm.addFavoriteFolder(tree)
    }

    fun requestClose() {
        if (doc.dirty) closeConfirm = true else vm.closeFile()
    }
    BackHandler(enabled = editIndex < 0 && dialog == null && !closeConfirm) { requestClose() }

    LaunchedEffect(doc.hasSubtitle) { if (!doc.hasSubtitle) onExit() }
    LaunchedEffect(editIndex, version) {
        if (editIndex >= 0 && editIndex >= vm.paragraphs.size) editIndex = -1
    }
    // 播放跟随：当前字幕行不在视口里时才滚动（已经可见就不动，避免抖动）
    LaunchedEffect(play.currentCueIndex, doc.autoScroll, editIndex) {
        if (doc.autoScroll && editIndex < 0 && play.currentCueIndex >= 0) {
            revealCueRow(listState, play.currentCueIndex)
        }
    }
    // 控制条“上一条/下一条”、查找跳转等：让目标行滚到可见
    LaunchedEffect(revealReq) {
        val r = revealReq ?: return@LaunchedEffect
        revealCueRow(listState, r.index)
        vm.consumeReveal(r.id)
    }
    // 编辑弹层里翻页（上一行/下一行）时，背后的列表同步跟随
    LaunchedEffect(editIndex) {
        if (editIndex >= 0) revealCueRow(listState, editIndex)
    }
    // 阅读位置记忆：打开文件后跳转到上次退出时所在行（首次进入已在初始位置，不会重复滚动）
    LaunchedEffect(restore) {
        val r = restore ?: return@LaunchedEffect
        if (listState.firstVisibleItemIndex != r.index ||
            listState.firstVisibleItemScrollOffset != r.offset
        ) {
            listState.scrollToItem(r.index, r.offset)
        }
        vm.consumeRestore(r.id)
    }
    // 列表滚动即记录（行粒度），退出/切文件时落盘
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.distinctUntilChanged().collect { (index, offset) ->
            vm.noteReadingPosition(index, offset)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { requestClose() }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.menu_close))
                    }
                },
                title = {
                    Column {
                        Text(
                            doc.fileName + if (doc.dirty) " ✱" else "",
                            maxLines = 1,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            buildString {
                                append(doc.formatName)
                                append(" · ")
                                append(stringResource(R.string.cue_count, doc.cueCount))
                                if (doc.videoName.isNotEmpty()) { append(" · "); append(doc.videoName) }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { vm.undo() }, enabled = doc.canUndo) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.menu_undo))
                    }
                    IconButton(onClick = { vm.redo() }, enabled = doc.canRedo) {
                        Icon(Icons.AutoMirrored.Outlined.Redo, stringResource(R.string.menu_redo))
                    }
                    IconButton(onClick = { vm.saveCurrent() }) {
                        Icon(Icons.Filled.Save, stringResource(R.string.menu_save))
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, null)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            MenuLine(R.string.open_subtitle) {
                                menuOpen = false
                                openSubLauncher.launch(Saf.subtitleMimes)
                            }
                            MenuLine(R.string.menu_replace_subtitle) {
                                menuOpen = false
                                openSubLauncher.launch(Saf.subtitleMimes)
                            }
                            MenuLine(R.string.menu_open_video) {
                                menuOpen = false
                                openVideoLauncher.launch(Saf.mediaMimes)
                            }
                            MenuLine(R.string.menu_replace_media) {
                                menuOpen = false
                                openVideoLauncher.launch(Saf.mediaMimes)
                            }
                            if (doc.videoName.isNotEmpty()) {
                                MenuLine(R.string.menu_close_media) {
                                    menuOpen = false
                                    vm.closeMedia()
                                }
                            }
                            MenuLine(R.string.menu_add_favorite_folder) {
                                menuOpen = false
                                treeLauncher.launch(Unit)
                            }
                            MenuLine(R.string.menu_show_hide_video) { showPlayer = !showPlayer; menuOpen = false }
                            MenuLine(R.string.menu_show_hide_controls) {
                                menuOpen = false
                                vm.setControlsVisible(!doc.controlsVisible)
                            }
                            MenuLine(R.string.settings_overlay_show) {
                                menuOpen = false
                                vm.setOverlayVisible(!doc.overlayVisible)
                            }
                            MenuLine(R.string.menu_rewind_to_start) {
                                menuOpen = false
                                vm.forgetReadingPosition()
                                scope.launch { listState.scrollToItem(0) }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            MenuLine(R.string.menu_save_as) { menuOpen = false; dialog = "saveas" }
                            MenuLine(R.string.menu_shift_times) { menuOpen = false; dialog = "shift" }
                            MenuLine(R.string.menu_search_replace) { menuOpen = false; dialog = "search" }
                            MenuLine(R.string.menu_casing_upper) {
                                menuOpen = false; vm.casingAll(TextFormatting.CasingMode.UPPERCASE)
                            }
                            MenuLine(R.string.menu_casing_lower) {
                                menuOpen = false; vm.casingAll(TextFormatting.CasingMode.LOWERCASE)
                            }
                            MenuLine(R.string.menu_casing_sentence) {
                                menuOpen = false; vm.casingAll(TextFormatting.CasingMode.SENTENCE)
                            }
                            MenuLine(R.string.menu_fix_errors) { menuOpen = false; vm.fixCommonErrors() }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            MenuLine(R.string.menu_settings) { menuOpen = false; dialog = "settings" }
                            MenuLine(R.string.menu_about) { menuOpen = false; dialog = "about" }
                            MenuLine(R.string.menu_close) { menuOpen = false; requestClose() }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            SmallFloatingActionButton(
                onClick = { editIndex = vm.newCueAtPosition(play.positionMs) },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Filled.Add, stringResource(R.string.fab_new_cue), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    ) { padding ->
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val wide = maxWidth > 720.dp
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    VideoSection(
                        vm, play, doc, showPlayer,
                        Modifier.weight(1f).fillMaxHeight().padding(4.dp)
                    )
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    CueArea(
                        vm, play, doc, version, listState,
                        onEdit = { editIndex = it },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    VideoSection(
                        vm, play, doc, showPlayer,
                        Modifier.fillMaxWidth().padding(bottom = 4.dp)
                    )
                    CueArea(
                        vm, play, doc, version, listState,
                        onEdit = { editIndex = it },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (editIndex >= 0 && editIndex < vm.paragraphs.size) {
        CueEditorSheet(
            vm = vm,
            index = editIndex,
            onIndexChange = { editIndex = it },
            onClose = { editIndex = -1 }
        )
    }

    when (dialog) {
        "shift" -> ShiftTimesDialog(vm) { dialog = null }
        "search" -> SearchReplaceDialog(
            vm,
            onGoto = { idx -> scope.launch { revealCueRow(listState, idx) } },
            onDismiss = { dialog = null }
        )
        "saveas" -> SaveAsDialog(
            vm,
            onConfirm = { name, fmt ->
                pendingFormat = fmt
                dialog = null
                createDocLauncher.launch(name)
            },
            onDismiss = { dialog = null }
        )
        "settings" -> SettingsDialog(vm, onAbout = { dialog = "about" }) { dialog = null }
        "about" -> AboutDialog { dialog = null }
    }

    if (closeConfirm) {
        AlertDialog(
            onDismissRequest = { closeConfirm = false },
            title = { Text(stringResource(R.string.close_dirty_title)) },
            text = { Text(stringResource(R.string.close_dirty_msg)) },
            confirmButton = {
                Button(onClick = { vm.saveCurrent(); vm.closeFile(); closeConfirm = false }) {
                    Text(stringResource(R.string.close_save_and_close))
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { closeConfirm = false }) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    TextButton(onClick = { vm.closeFile(); closeConfirm = false }) {
                        Text(stringResource(R.string.close_discard))
                    }
                }
            }
        )
    }
}

/** 列表区（列显隐工具条 + 空态提示） */
@Composable
private fun CueArea(
    vm: EditorViewModel,
    play: com.subtitleedit.mobile.vm.PlaybackState,
    doc: com.subtitleedit.mobile.vm.DocState,
    version: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onEdit: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val paras = vm.paragraphs
    Column(modifier) {
        CueListToolbar(
            columns = doc.columns,
            expandText = doc.expandLongCues,
            onColumnsChange = { vm.setColumns(it) },
            onExpandChange = { vm.setExpandLongCues(it) }
        )
        if (paras.isEmpty()) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.empty_list),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            }
        } else {
            CueList(
                paragraphs = paras,
                play = play,
                listFontSp = doc.listFontSp,
                columns = doc.columns,
                expandText = doc.expandLongCues,
                listState = listState,
                onCueClick = { vm.onCueClicked(it) },
                onCueEdit = onEdit,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MenuLine(resId: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(resId)) },
        onClick = onClick
    )
}
