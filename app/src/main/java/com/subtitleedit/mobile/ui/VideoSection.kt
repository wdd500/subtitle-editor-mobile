package com.subtitleedit.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.AssFormat
import com.subtitleedit.mobile.core.CueDisplay
import com.subtitleedit.mobile.core.CueMetrics
import com.subtitleedit.mobile.core.TextFormatting
import com.subtitleedit.mobile.vm.DocState
import com.subtitleedit.mobile.vm.EditorViewModel
import com.subtitleedit.mobile.vm.PlaybackState
import com.subtitleedit.mobile.vm.PlayerBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.max

/**
 * 视频播放区 + 播放控制条 + 字幕叠加显示。
 * 无视频时显示“虚拟时间轴”，仍可定位/查看当前字幕。
 */
@Composable
fun VideoSection(
    vm: EditorViewModel,
    play: PlaybackState,
    doc: DocState,
    showPlayer: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val videoUri = vm.videoUri
    var player by remember { mutableStateOf<ExoPlayer?>(null) }

    DisposableEffect(videoUri) {
        if (videoUri == null) {
            vm.playerBridge = null
            onDispose { }
        } else {
            val p = ExoPlayer.Builder(context).build()
            p.setMediaItem(MediaItem.fromUri(videoUri))
            p.prepare()
            vm.playerBridge = object : PlayerBridge {
                override val hasVideo: Boolean get() = true
                override fun seekTo(ms: Long) = p.seekTo(ms)
                override fun currentTimeMs(): Long = p.currentPosition
                override fun playPauseToggle() { p.playWhenReady = !p.playWhenReady }
            }
            player = p
            onDispose {
                vm.playerBridge = null
                p.release()
                player = null
            }
        }
    }

    // 轮询播放位置，驱动字幕高亮与叠加显示
    LaunchedEffect(player) {
        while (isActive) {
            player?.let {
                vm.onPlayerPosition(it.currentPosition, max(0L, it.duration), it.isPlaying)
            }
            delay(150)
        }
    }

    Column(modifier) {
        if (player != null && showPlayer) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            ) {
                val current = player
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = true
                            controllerAutoShow = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                    },
                    update = { view -> view.player = current },
                    modifier = Modifier.matchParentSize()
                )
                if (doc.overlayVisible) SubtitleOverlay(vm, play, doc)
            }
        } else if (doc.controlsVisible) {
            // 没有视频（或视频已隐藏）时，这里显示“当前字幕”文本卡片：
            // 卡片高度随文本增高，单行长字幕也完整可读。
            CurrentCueCard(vm, play, doc)
        }

        if (doc.controlsVisible) {
            // 虚拟时间轴（无视频也可定位查看；有视频时用于快速跳转）
            val endMs = max(
                play.durationMs,
                if (vm.paragraphs.isEmpty()) 10_000L
                else vm.paragraphs.maxOf { it.endTime.totalMilliseconds } + 5_000
            ).coerceAtLeast(1_000L)
            Slider(
                value = play.positionMs.toFloat().coerceIn(0f, endMs.toFloat()),
                onValueChange = { vm.seekToMs(it.toLong()) },
                valueRange = 0f..endMs.toFloat()
            )
            TransportRow(vm, play, onHideControls = { vm.setControlsVisible(false) })
        } else {
            // 控制区收起后仍留一条细栏：显示当前时间，一键恢复
            CollapsedControlsBar(
                positionMs = play.positionMs,
                onShow = { vm.setControlsVisible(true) }
            )
        }
    }
}

/**
 * 无视频 / 视频已隐藏时的“当前字幕”卡片。
 * 卡片高度随文本自动增高：单行超长字幕换行后整条可见，不会被裁。
 */
@Composable
private fun CurrentCueCard(vm: EditorViewModel, play: PlaybackState, doc: DocState) {
    val p = vm.paragraphs.getOrNull(play.currentCueIndex)
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            if (p == null) {
                Text(
                    stringResource(R.string.no_video_hint),
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                val shown = TextFormatting.displayLines(p.text).joinToString("\n")
                if (shown.isNotEmpty()) {
                    Text(
                        shown,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = doc.overlayFontSp.sp,
                            lineHeight = (doc.overlayFontSp * CueMetrics.LINE_HEIGHT_FACTOR).sp
                        ),
                        maxLines = Int.MAX_VALUE,
                        overflow = TextOverflow.Visible
                    )
                    Spacer(Modifier.size(4.dp))
                }
                Text(
                    stringResource(R.string.current_cue_label, p.number) +
                        " · " + CueDisplay.timeLine(p, doc.columns),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** 控制区隐藏时的细栏：占用极少高度，同时保证能一键恢复 */
@Composable
private fun CollapsedControlsBar(positionMs: Long, onShow: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.Tune,
                null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.size(8.dp))
            Text(
                stringResource(R.string.controls_hidden_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Text(
                fmtMs(positionMs),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onShow) {
                Text(stringResource(R.string.show_controls), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SubtitleOverlay(vm: EditorViewModel, play: PlaybackState, doc: DocState) {
    val idx = play.currentCueIndex
    if (idx !in vm.paragraphs.indices) return
    val raw = vm.paragraphs[idx].text
    val lines = TextFormatting.displayLines(raw)
    if (lines.isEmpty()) return
    val shown = lines.joinToString("\n")

    val an = AssFormat.alignmentOf(raw)
    val isTop = an in 7..9
    val hAlign = when (an % 3) {
        1 -> Alignment.Start
        3 -> Alignment.End
        else -> Alignment.CenterHorizontally
    }
    val boxAlign = when {
        isTop -> Alignment.TopCenter
        an in 4..6 -> Alignment.Center
        else -> Alignment.BottomCenter
    }
    // 叠加区铺满整个画面：单行超长字幕需要多高就占多高，
    // 只有在“连最小字号都放不下”时才略微缩小字号，绝不裁掉文字。
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = boxAlign) {
        val availW = (maxWidth - 24.dp).coerceAtLeast(40.dp)
        val availH = (maxHeight - 16.dp).coerceAtLeast(24.dp)
        val fontSp = CueMetrics.fitOverlayFontSp(doc.overlayFontSp, availW.value, availH.value, shown)
        Text(
            text = shown,
            color = Color.White,
            fontSize = fontSp.sp,
            lineHeight = (fontSp * CueMetrics.LINE_HEIGHT_FACTOR).sp,
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Visible,
            fontWeight = FontWeight.Medium,
            textAlign = when (hAlign) {
                Alignment.Start -> androidx.compose.ui.text.style.TextAlign.Start
                Alignment.End -> androidx.compose.ui.text.style.TextAlign.End
                else -> androidx.compose.ui.text.style.TextAlign.Center
            },
            style = TextStyle(
                shadow = Shadow(color = Color.Black, blurRadius = 6f, offset = androidx.compose.ui.geometry.Offset(0f, 2f))
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun TransportRow(
    vm: EditorViewModel,
    play: PlaybackState,
    onHideControls: () -> Unit
) {
    val hasVideo = vm.playerBridge?.hasVideo == true
    val last = vm.paragraphs.size - 1
    val cursor = if (play.currentCueIndex >= 0) play.currentCueIndex else play.selectedCueIndex
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        IconButton(onClick = { if (cursor > 0) vm.goCue(cursor - 1) }, enabled = cursor > 0) {
            Icon(Icons.Filled.SkipPrevious, stringResource(R.string.prev_cue))
        }
        IconButton(onClick = { vm.seekBy(-5_000) }) {
            Icon(Icons.Filled.Replay5, stringResource(R.string.back_5s))
        }
        FilledTonalIconButton(
            onClick = { vm.playerBridge?.playPauseToggle() },
            enabled = hasVideo,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                if (play.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                stringResource(R.string.play_pause)
            )
        }
        IconButton(onClick = { vm.seekBy(5_000) }) {
            Icon(Icons.Filled.Forward5, stringResource(R.string.forward_5s))
        }
        // 下一条：定位视频 + 让列表把这一行滚到可见（见 EditorViewModel.goCue）
        IconButton(onClick = { if (cursor < last) vm.goCue(max(0, cursor + 1)) }, enabled = cursor < last) {
            Icon(Icons.Filled.SkipNext, stringResource(R.string.next_cue))
        }
        Spacer(Modifier.size(6.dp))
        Text(
            "${fmtMs(play.positionMs)} / ${fmtMs(if (play.durationMs > 0) play.durationMs else vm.paragraphs.maxOfOrNull { it.endTime.totalMilliseconds } ?: 0)}",
            style = MaterialTheme.typography.labelLarge
        )
        IconButton(onClick = onHideControls, modifier = Modifier.size(38.dp)) {
            Icon(
                Icons.Outlined.ExpandMore,
                stringResource(R.string.hide_controls),
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 毫秒 → H:MM:SS 或 M:SS */
fun fmtMs(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}
