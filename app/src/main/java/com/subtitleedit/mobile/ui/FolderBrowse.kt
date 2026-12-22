package com.subtitleedit.mobile.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.FavoriteFolder
import com.subtitleedit.mobile.core.FavoriteMemory
import com.subtitleedit.mobile.vm.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 常用文件夹浏览：应用自己列目录内容、自己打开文件。
 *
 * 这是“记住上次浏览的文件夹”的替代方案。起始位置只是给系统文件选择器的建议，
 * 小米/澎湃这类 ROM 实测会忽略它，我们从外面没法纠正；而收藏的目录带着长期授权，
 * 列目录、拼子项地址、打开文件全在自己手里，所以一点就直达，机型之间行为一致。
 */
@Composable
fun FolderBrowseDialog(
    vm: EditorViewModel,
    folder: FavoriteFolder,
    onOpened: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var docId by remember(folder) { mutableStateOf(folder.docId) }
    var browse by remember(folder) {
        mutableStateOf<EditorViewModel.FolderBrowse?>(null)
    }
    var loading by remember(folder) { mutableStateOf(true) }

    // 目录读取是 IO，放后台线程；读失败也让界面显示原因，不留空白
    LaunchedEffect(folder, docId) {
        loading = true
        browse = withContext(Dispatchers.IO) { vm.browseFolder(folder, docId) }
        loading = false
    }

    val shown = browse
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.browse_title, folder.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    shown?.crumb ?: FavoriteMemory.folderPathLabel(docId),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (docId.trimEnd('/') != folder.docId.trimEnd('/')) {
                    TextButton(onClick = {
                        // 回到上一级：文档 id 去掉最后一段（provider 有时会把目录 id 写成带尾斜杠的形式）
                        val cur = docId.trimEnd('/')
                        val root = folder.docId.trimEnd('/')
                        docId = if (cur == root) root else cur.substringBeforeLast('/', root)
                    }) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.browse_up))
                    }
                }
                if (loading) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    }
                } else {
                    shown?.error?.let { err ->
                        Text(
                            err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    val entries = shown?.entries ?: emptyList()
                    val dirs = entries.filter { it.isDirectory }
                    val files = entries.filter { !it.isDirectory && (it.isSubtitle || isMediaName(it.name)) }
                    dirs.forEach { e ->
                        BrowseRow(
                            icon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                            title = e.name,
                            note = stringResource(R.string.browse_folder_count),
                            onClick = { docId = e.docId }
                        )
                    }
                    files.forEach { e ->
                        BrowseRow(
                            icon = {
                                Icon(
                                    if (e.isSubtitle) Icons.Outlined.Subtitles else Icons.Outlined.Movie,
                                    contentDescription = null
                                )
                            },
                            title = e.name,
                            note = FavoriteMemory.humanSize(e.sizeBytes),
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { vm.openFromFavorite(folder, e) }
                                    // 打开成功就进编辑器；只配了媒体则留在原处并关闭弹层
                                    if (vm.doc.value.hasSubtitle) onOpened() else onDismiss()
                                }
                            }
                        )
                    }
                    if (dirs.isEmpty() && files.isEmpty() && shown?.error == null) {
                        Text(
                            stringResource(R.string.browse_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 10.dp)
                        )
                    } else if (files.isNotEmpty()) {
                        Text(
                            stringResource(R.string.browse_files_hint, files.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                vm.removeFavoriteFolder(folder)
                onDismiss()
            }) {
                Icon(
                    Icons.Outlined.FolderOff,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.browse_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.browse_close)) }
        }
    )
}

/** 一行条目：图标 + 名字 + 右侧小字（大小 / “子目录”），点一下进入或打开 */
@Composable
private fun BrowseRow(
    icon: @Composable () -> Unit,
    title: String,
    note: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.size(10.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.size(8.dp))
        Text(
            note,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 收藏列表里只显示能打开的东西：字幕、视频/音频 */
private fun isMediaName(name: String): Boolean =
    listOf("mp4", "mkv", "mov", "avi", "webm", "flv", "wmv", "mpg", "mpeg", "m4v", "ts",
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "ac3", "ape", "wma")
        .any { name.lowercase().endsWith(".$it") }
