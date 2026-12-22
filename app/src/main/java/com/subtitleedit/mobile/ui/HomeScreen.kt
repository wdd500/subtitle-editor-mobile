package com.subtitleedit.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.FavoriteFolder
import com.subtitleedit.mobile.data.OpenDocumentContract
import com.subtitleedit.mobile.data.OpenTreeContract
import com.subtitleedit.mobile.data.Prefs
import com.subtitleedit.mobile.data.Saf
import com.subtitleedit.mobile.vm.EditorViewModel

/**
 * 首页：打开字幕/视频文件，展示最近打开（对应 SE 的“文件 → 打开 + 最近文件”）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: EditorViewModel, onOpenEditor: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    var recentTick by remember { mutableStateOf(0) }
    var favTick by remember { mutableStateOf(0) }
    // 正在浏览的常用文件夹（null = 没打开浏览弹层）
    var browsing by remember { mutableStateOf<FavoriteFolder?>(null) }
    // 首页也提供设置/关于入口（与编辑器菜单里的是同一套对话框）
    var dialog by remember { mutableStateOf<String?>(null) }
    val recents = remember(recentTick) { prefs.recentFiles() }
    val favorites = remember(favTick) { vm.favoriteFolders() }
    // 最近打开里“有阅读位置记忆”的字幕文件：取最近一次记录的那条，一键继续上次浏览
    val resumable = recents.filter { it.isSubtitle && it.position != null }
        .maxByOrNull { it.position!!.updatedAt }

    val pickSubtitle = rememberLauncherForActivityResult(OpenDocumentContract()) { uri ->
        if (uri != null) {
            vm.openSubtitle(uri)
            recentTick++
            if (vm.doc.value.hasSubtitle) onOpenEditor()
        }
    }
    val pickVideo = rememberLauncherForActivityResult(OpenDocumentContract()) { uri ->
        if (uri != null) {
            vm.openVideo(uri)
            recentTick++
            if (vm.doc.value.hasSubtitle) onOpenEditor()
        }
    }
    // 添加常用文件夹：系统只提供“选一个目录”，之后列目录、开文件都由我们自己来
    val pickFolder = rememberLauncherForActivityResult(OpenTreeContract()) { uri ->
        if (uri != null) {
            vm.addFavoriteFolder(uri)
            favTick++
            recentTick++   // 目录授权到手后可能顺手补上了自动配对
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = { dialog = "settings" }) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.menu_settings))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Icon(
                Icons.Outlined.Subtitles,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                stringResource(R.string.home_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(28.dp))
            // 继续上次：直接打开最近浏览过、且记得阅读位置的字幕文件
            resumable?.let { item ->
                Button(
                    onClick = {
                        vm.openRecent(item)
                        recentTick++
                        if (vm.doc.value.hasSubtitle) onOpenEditor()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Outlined.Bookmark, null)
                    Spacer(Modifier.size(8.dp))
                    Column(Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.home_resume), style = MaterialTheme.typography.titleSmall)
                        Text(
                            item.name + " · " + (item.position?.describe() ?: ""),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Button(
                onClick = { pickSubtitle.launch(Saf.subtitleMimes) },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Outlined.Subtitles, null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.open_subtitle))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { pickVideo.launch(Saf.mediaMimes) },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Filled.Movie, null)
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.open_video))
            }
            Spacer(Modifier.height(24.dp))

            // 常用文件夹：点了就我们自己列目录、自己打开文件，不经过系统选择器，
            // 所以任何机型（包括会忽略“起始位置”的小米/澎湃）都一步直达
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.favorites_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { pickFolder.launch(Unit) }) {
                    Icon(Icons.Filled.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.favorites_add), style = MaterialTheme.typography.labelMedium)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (favorites.isEmpty()) {
                Text(
                    stringResource(R.string.favorites_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    favorites.forEach { f ->
                        Card(
                            onClick = { browsing = f },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.FolderOpen,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.size(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        com.subtitleedit.mobile.core.FavoriteMemory
                                            .folderPathLabel(f.docId),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = {
                                    vm.removeFavoriteFolder(f)
                                    favTick++
                                }) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        stringResource(R.string.favorites_remove),
                                        Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            // 设置 / 关于：首页直接入口，不必先进编辑器
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { dialog = "settings" },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Settings, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.menu_settings))
                }
                OutlinedButton(
                    onClick = { dialog = "about" },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.menu_about))
                }
            }
            Spacer(Modifier.height(32.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.recent_files),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                if (recents.isNotEmpty()) {
                    OutlinedButton(onClick = { vm.clearRecentFiles(); recentTick++ }) {
                        Icon(Icons.Outlined.DeleteSweep, null, Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.clear_recent), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (recents.isEmpty()) {
                Text(
                    stringResource(R.string.no_recent_files),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recents.forEach { item ->
                        Card(
                            onClick = {
                                // 走 openRecent：地址失效时先按文件名在已授权目录里找回，
                                // 而不是直接抛 SecurityException——那正是“点了不会打开字幕”的原因
                                vm.openRecent(item)
                                recentTick++
                                if (vm.doc.value.hasSubtitle) onOpenEditor()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (item.isSubtitle) Icons.Outlined.Subtitles else Icons.Filled.Movie,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.size(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        item.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    // 有记忆时直接告诉用户“点开会停在哪里”
                                    if (item.position != null) {
                                        Text(
                                            item.position.describe(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    if (item.isSubtitle) stringResource(R.string.badge_subtitle)
                                    else stringResource(R.string.badge_video),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }

    when (dialog) {
        "settings" -> SettingsDialog(vm, onAbout = { dialog = "about" }) { dialog = null }
        "about" -> AboutDialog { dialog = null }
    }

    // 点常用文件夹 → 我们自己列目录、自己开文件（不经过系统选择器）
    browsing?.let { f ->
        FolderBrowseDialog(
            vm = vm,
            folder = f,
            onOpened = {
                browsing = null
                recentTick++
                onOpenEditor()
            },
            onDismiss = {
                browsing = null
                recentTick++
            }
        )
    }
}
