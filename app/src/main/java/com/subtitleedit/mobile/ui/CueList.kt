package com.subtitleedit.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ViewColumn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.CueDisplay
import com.subtitleedit.mobile.core.CueMetrics
import com.subtitleedit.mobile.core.ListColumns
import com.subtitleedit.mobile.core.Paragraph
import com.subtitleedit.mobile.core.TextFormatting
import com.subtitleedit.mobile.core.TokenKind
import com.subtitleedit.mobile.vm.PlaybackState

/**
 * 字幕列表 —— 对应 Subtitle Edit 主网格 (SubtitleListView)：
 * 序号 / 开始 / 结束 / 时长 / 文本；列可按设置显隐。
 * 当前播放行高亮；点击定位视频；长按进入编辑（行尾不再放编辑图标，扩大文本点击区）。
 *
 * 行高策略：文本行随内容自动增高，绝不裁掉字幕文字；
 * 即使关闭了“超长字幕自动增高”，正在播放/选中的那一行也始终完整显示；
 * 单行字幕（只有一个换行段）只要折叠高度放不下就自动增高到全文可见；
 * 其余被折叠的多行字幕提供“展开全文”开关。
 */
@Composable
fun CueList(
    paragraphs: List<Paragraph>,
    play: PlaybackState,
    listFontSp: Float,
    columns: ListColumns,
    expandText: Boolean,
    listState: LazyListState,
    onCueClick: (Int) -> Unit,
    onCueEdit: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // 折叠模式下被用户手动展开的行（按序号记录）
    val manualOpen = remember { mutableStateListOf<Int>() }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(paragraphs.size) { i ->
            val p = paragraphs[i]
            CueRow(
                p = p,
                fontSizeSp = listFontSp,
                columns = columns,
                expandAll = expandText,
                manualOpen = manualOpen.contains(i),
                onToggleOpen = { if (manualOpen.contains(i)) manualOpen.remove(i) else manualOpen.add(i) },
                isCurrent = i == play.currentCueIndex,
                isSelected = i == play.selectedCueIndex,
                onClick = { onCueClick(i) },
                onLongClick = { onCueEdit(i) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
        }
    }
}

/**
 * 列表上方工具条：显示当前启用的列，并提供一键显隐菜单（序号 / 开始 / 结束 / 时长）。
 * 手机上比“打开设置对话框”少两步，改完立刻生效。
 */
@Composable
fun CueListToolbar(
    columns: ListColumns,
    expandText: Boolean,
    onColumnsChange: (ListColumns) -> Unit,
    onExpandChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.list_text),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                " · " + visibleColumnsLabel(columns),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Outlined.ViewColumn,
                        stringResource(R.string.list_columns),
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    CheckLine(stringResource(R.string.col_index), columns.showIndex) {
                        onColumnsChange(columns.copy(showIndex = it))
                    }
                    CheckLine(stringResource(R.string.col_start), columns.showStart) {
                        onColumnsChange(columns.copy(showStart = it))
                    }
                    CheckLine(stringResource(R.string.col_end), columns.showEnd) {
                        onColumnsChange(columns.copy(showEnd = it))
                    }
                    CheckLine(stringResource(R.string.col_duration), columns.showDuration) {
                        onColumnsChange(columns.copy(showDuration = it))
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    CheckLine(stringResource(R.string.list_expand_long_cues), expandText) {
                        onExpandChange(it)
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
        onClick = { onChange(!checked) }
    )
}

@Composable
private fun visibleColumnsLabel(columns: ListColumns): String {
    val idx = stringResource(R.string.col_index)
    val st = stringResource(R.string.col_start)
    val en = stringResource(R.string.col_end)
    val du = stringResource(R.string.col_duration)
    return buildString {
        if (columns.showIndex) append(idx)
        if (columns.showStart) {
            if (isNotEmpty()) append(" · ")
            append(st)
        }
        if (columns.showEnd) {
            if (isNotEmpty()) append(" · ")
            append(en)
        }
        if (columns.showDuration) {
            if (isNotEmpty()) append(" · ")
            append(du)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CueRow(
    p: Paragraph,
    fontSizeSp: Float,
    columns: ListColumns,
    expandAll: Boolean,
    manualOpen: Boolean,
    onToggleOpen: () -> Unit,
    isCurrent: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    // 正在播放/选中的行始终展开；否则跟随全局开关或用户手动展开
    val expanded = expandAll || isCurrent || isSelected || manualOpen
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        color = when {
            isCurrent -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            Modifier.padding(
                start = if (columns.showIndex) 10.dp else 12.dp,
                end = 12.dp,
                top = 8.dp,
                bottom = 8.dp
            ),
            verticalAlignment = Alignment.Top
        ) {
            // 行号列（可隐藏）
            if (columns.showIndex) {
                Text(
                    CueDisplay.indexText(p, columns),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(38.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val rowWidthDp = maxWidth.value
                    val srcLines = CueMetrics.sourceLineCount(p.text)
                    // 单行字幕绝不裁字：折叠高度放不下就自动把这一行增高到完整显示
                    val growSingle = CueMetrics.shouldAutoGrowSingleLine(
                        p.text, rowWidthDp, fontSizeSp, CueMetrics.COLLAPSED_LINES
                    )
                    val showFull = expanded || growSingle
                    // 文本行：展开时不设行数上限，行高随内容增高直到整条字幕可见（保留原始换行）；
                    // 折叠时最多两行 + 省略号，并在下方给出“展开全文”开关。
                    Text(
                        if (showFull) TextFormatting.displayLines(p.text).joinToString("\n").ifEmpty { "—" }
                        else TextFormatting.oneLinePreview(p.text).ifEmpty { "—" },
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * CueMetrics.LINE_HEIGHT_FACTOR).sp,
                        maxLines = if (showFull) Int.MAX_VALUE else CueMetrics.COLLAPSED_LINES,
                        overflow = if (showFull) TextOverflow.Visible else TextOverflow.Ellipsis,
                        color = if (isCurrent) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                    if (!expanded || manualOpen) {
                        val wouldClip = srcLines > CueMetrics.COLLAPSED_LINES ||
                            CueMetrics.isClipped(p.text, rowWidthDp, fontSizeSp, CueMetrics.COLLAPSED_LINES)
                        if (manualOpen) {
                            ExpandLink(stringResource(R.string.list_expand_less), onToggleOpen)
                        } else if (wouldClip && !growSingle) {
                            ExpandLink(stringResource(R.string.list_expand_more), onToggleOpen)
                        }
                    }
                }
                val tokens = CueDisplay.timeTokens(p, columns)
                if (tokens.isNotEmpty()) {
                    Spacer(Modifier.size(3.dp))
                    // FlowRow：窄屏下时间/时长自动换行，不会被裁剪
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        tokens.forEach { t ->
                            when (t.kind) {
                                TokenKind.ARROW, TokenKind.SEP -> Text(
                                    t.text,
                                    fontSize = (fontSizeSp - 3f).coerceAtLeast(9f).sp,
                                    color = MaterialTheme.colorScheme.outline
                                )
                                TokenKind.DURATION -> Text(
                                    t.text,
                                    fontSize = (fontSizeSp - 3f).coerceAtLeast(9f).sp,
                                    color = if (p.durationTotalMilliseconds <= 0)
                                        MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.outline
                                )
                                else -> Text(
                                    t.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = (fontSizeSp - 2.5f).coerceAtLeast(10f).sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 折叠行的“展开全文 / 收起”开关：点击不会触发整行的“定位视频” */
@Composable
private fun ExpandLink(label: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        modifier = Modifier.height(24.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
