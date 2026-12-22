package com.subtitleedit.mobile.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.TextFormatting
import com.subtitleedit.mobile.core.TimeCode
import com.subtitleedit.mobile.vm.EditorViewModel
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 字幕编辑底部弹层 —— 对应 Subtitle Edit 下方的“字幕源”编辑区：
 * 文本框 + B/I/U、开始/结束/时长编辑（±1s、±帧）、起点/终点=播放位置、
 * 删除/复制/合并/拆分、上下行导航。
 *
 * 约定：结构性操作（合并/拆分/复制）先提交当前草稿再执行；
 * 关闭弹层时自动提交草稿（等价于 SE 的“回车提交一行”）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CueEditorSheet(
    vm: EditorViewModel,
    index: Int,
    onIndexChange: (Int) -> Unit,
    onClose: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val paraCount = vm.paragraphs.size
    val frameMs = (1000.0 / vm.prefs.fps).roundToInt().coerceAtLeast(1).toLong()

    var text by remember { mutableStateOf(TextFieldValue("")) }
    var startMs by remember { mutableLongStateOf(0L) }
    var endMs by remember { mutableLongStateOf(0L) }
    var startText by remember { mutableStateOf("") }
    var endText by remember { mutableStateOf("") }

    fun loadDraft(i: Int) {
        val p = vm.paragraphs.getOrNull(i) ?: return
        text = TextFieldValue(p.text)
        startMs = p.startTime.totalMilliseconds
        endMs = p.endTime.totalMilliseconds
        startText = TimeCode.fromTotalMillis(startMs).toString()
        endText = TimeCode.fromTotalMillis(endMs).toString()
    }
    // 每次切换到新的一行都重新加载草稿
    remember(index) { loadDraft(index); index }

    fun setStart(ms: Long) {
        if (ms == startMs) return
        val dur = endMs - startMs
        startMs = ms
        if (vm.prefs.keepTime) endMs = ms + dur
        if (endMs <= startMs) endMs = startMs + 1
        startText = TimeCode.fromTotalMillis(startMs).toString()
        endText = TimeCode.fromTotalMillis(endMs).toString()
    }

    fun setEnd(ms: Long) {
        val v = max(ms, startMs + 1)
        if (v == endMs) return
        endMs = v
        endText = TimeCode.fromTotalMillis(endMs).toString()
    }

    fun commitDraft() = vm.applyCueEdit(index, text.text, startMs, endMs)

    fun wrap(tag: String) {
        val sel = text.selection
        val s = minOf(sel.start, sel.end)
        val e = maxOf(sel.start, sel.end)
        if (s == e) {
            // 无选区：在光标处插入成对标签，光标落在中间
            val t = text.text
            val nt = t.substring(0, s) + "<$tag></$tag>" + t.substring(s)
            text = TextFieldValue(nt, TextRange(s + tag.length + 2))
        } else {
            val nt = TextFormatting.wrapSelection(text.text, s, e, tag)
            text = TextFieldValue(nt, TextRange(e + (tag.length + 2) * 2))
        }
    }

    val hasVideo = vm.playerBridge?.hasVideo == true

    ModalBottomSheet(onDismissRequest = { commitDraft(); onClose() }, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            // 标题 + 上下行导航
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    enabled = index > 0,
                    onClick = { commitDraft(); onIndexChange(index - 1) }
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cue_prev)) }
                Text(
                    stringResource(R.string.edit_cue_title, index + 1),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
                IconButton(
                    enabled = index < paraCount - 1,
                    onClick = { commitDraft(); onIndexChange(index + 1) }
                ) { Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.cue_next)) }
            }

            // 字幕文本：行数不设上限，行高随内容自动增高，
            // 保证“单行长字幕”在编辑时也能一眼看全（弹层整体可上下滚动）。
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.field_text)) },
                minLines = 3,
                maxLines = Int.MAX_VALUE,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { wrap("b") }, modifier = Modifier.height(36.dp)) { Text("B") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { wrap("i") }, modifier = Modifier.height(36.dp)) { Text("I") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { wrap("u") }, modifier = Modifier.height(36.dp)) { Text("U") }
                Spacer(Modifier.weight(1f))
                val stripped = TextFormatting.stripMarkup(text.text)
                Text(
                    stringResource(
                        R.string.stat_chars,
                        stripped.replace("\n", "").length,
                        stripped.split('\n').count { it.isNotBlank() }.coerceAtLeast(1)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))

            // 开始 / 结束时间
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = startText,
                    onValueChange = { v ->
                        startText = v
                        TimeCode.parseSrtLine(v.trim())?.let { setStart(it.totalMilliseconds) }
                    },
                    label = { Text(stringResource(R.string.field_start)) },
                    isError = TimeCode.parseSrtLine(startText.trim()) == null,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.width(90.dp)) {
                    Text(stringResource(R.string.field_duration), style = MaterialTheme.typography.labelSmall)
                    Text(
                        "%.2fs".format((endMs - startMs) / 1000.0),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (endMs > startMs) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(
                    value = endText,
                    onValueChange = { v ->
                        endText = v
                        TimeCode.parseSrtLine(v.trim())?.let { setEnd(it.totalMilliseconds) }
                    },
                    label = { Text(stringResource(R.string.field_end)) },
                    isError = TimeCode.parseSrtLine(endText.trim()) == null,
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // 步进微调
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(R.string.frame_ms), style = MaterialTheme.typography.labelSmall)
                StepButton("−1s") { setStart(startMs - 1_000) }
                StepButton("−1f") { setStart(startMs - frameMs) }
                StepButton("+1f") { setStart(startMs + frameMs) }
                StepButton("+1s") { setStart(startMs + 1_000) }
                Box(Modifier.width(1.dp).height(24.dp))
                StepButton("−1s") { setEnd(endMs - 1_000) }
                StepButton("−1f") { setEnd(endMs - frameMs) }
                StepButton("+1f") { setEnd(endMs + frameMs) }
                StepButton("+1s") { setEnd(endMs + 1_000) }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                StepButton("时长−0.1s") { setEnd(endMs - 100) }
                StepButton("时长+0.1s") { setEnd(endMs + 100) }
                FilledTonalButton(
                    enabled = hasVideo,
                    onClick = { vm.playerBridge?.let { setStart(it.currentTimeMs()) } }
                ) { Text(stringResource(R.string.btn_set_start_here)) }
                FilledTonalButton(
                    enabled = hasVideo,
                    onClick = { vm.playerBridge?.let { setEnd(it.currentTimeMs()) } }
                ) { Text(stringResource(R.string.btn_set_end_here)) }
            }
            Spacer(Modifier.height(10.dp))

            // 结构操作
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(onClick = {
                    commitDraft()
                    onIndexChange(vm.duplicateCue(index))
                }) {
                    Icon(Icons.Filled.ContentCopy, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.btn_duplicate))
                }
                OutlinedButton(
                    enabled = index > 0,
                    onClick = {
                        commitDraft()
                        if (vm.mergeWithNext(index - 1)) onIndexChange(index - 1)
                    }
                ) {
                    Icon(Icons.Filled.MergeType, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.btn_merge_prev))
                }
                OutlinedButton(
                    enabled = index < paraCount - 1,
                    onClick = {
                        commitDraft()
                        vm.mergeWithNext(index)
                    }
                ) {
                    Icon(Icons.Filled.MergeType, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.btn_merge_next))
                }
                OutlinedButton(onClick = {
                    commitDraft()
                    val ni = vm.splitAtCaret(index, minOf(text.selection.start, text.text.length))
                    if (ni > 0) onIndexChange(ni) else vm.notify("光标需在文本中间才能拆分")
                }) {
                    Icon(Icons.Filled.CallSplit, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.btn_split))
                }
                OutlinedButton(
                    onClick = {
                        vm.deleteCue(index)
                        onClose()
                    }
                ) {
                    Icon(Icons.Filled.Delete, null, Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.btn_delete))
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { commitDraft(); onClose() },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text(stringResource(R.string.btn_apply)) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.height(34.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
