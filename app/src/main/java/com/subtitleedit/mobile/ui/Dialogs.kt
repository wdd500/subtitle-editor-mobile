package com.subtitleedit.mobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.subtitleedit.mobile.BuildConfig
import com.subtitleedit.mobile.R
import com.subtitleedit.mobile.core.FavoriteMemory
import com.subtitleedit.mobile.core.SubtitleFormats
import com.subtitleedit.mobile.core.TextFormatting
import com.subtitleedit.mobile.data.Saf
import com.subtitleedit.mobile.vm.EditorViewModel

/**
 * 字号调整行：数字输入 + 「－ / ＋」按 1 步进 + 滑条，并实时预览该字号下的字幕文本。
 *
 * 滑条拖动时用的是本行内的局部状态（不是 SharedPreferences），
 * 所以轨道 / 滑块位置跟着手指实时变化，字号也同步生效。
 */
@Composable
private fun FontSizeRow(
    label: String,
    valueSp: Float,
    range: ClosedFloatingPointRange<Float> = 8f..48f,
    sample: String,
    onChange: (Float) -> Unit
) {
    // 局部状态：拖动/输入都先落在这里，保证即时可见
    var sp by remember { mutableFloatStateOf(valueSp) }
    var typed by remember { mutableStateOf(sp.toInt().toString()) }
    LaunchedEffect(valueSp) {
        // 外部（＋/－ 之外）改动时同步，避免输入框与实际值不一致
        if (kotlin.math.abs(valueSp - sp) > 0.01f) {
            sp = valueSp
            typed = valueSp.toInt().toString()
        }
    }
    fun apply(v: Float) {
        val c = v.coerceIn(range)
        sp = c
        typed = c.toInt().toString()
        onChange(c)
    }
    // 数值框 + 「－/＋」按钮的高度对齐下方「主题」筛选芯片（Material3 FilterChip 高度 32dp），
    // 外形也沿用芯片的胶囊描边，三块控件同高同圆角
    val ctlHeight = FilterChipDefaults.Height
    val ctlShape = CircleShape
    val ctlBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 三块控件（－ / 数字 / ＋）统一高度，视觉对齐
            OutlinedButton(
                onClick = { apply(sp - 1f) },
                modifier = Modifier.width(48.dp).height(ctlHeight),
                shape = ctlShape,
                border = ctlBorder,
                contentPadding = PaddingValues(0.dp)
            ) { Text("－", style = MaterialTheme.typography.labelLarge) }
            StepperNumberBox(
                value = typed,
                onValueChange = { v ->
                    typed = v.filter { it.isDigit() }.take(2)
                    typed.toIntOrNull()?.let { apply(it.toFloat()) }
                },
                modifier = Modifier.width(76.dp).height(ctlHeight),
                shape = ctlShape,
                border = ctlBorder
            )
            OutlinedButton(
                onClick = { apply(sp + 1f) },
                modifier = Modifier.width(48.dp).height(ctlHeight),
                shape = ctlShape,
                border = ctlBorder,
                contentPadding = PaddingValues(0.dp)
            ) { Text("＋", style = MaterialTheme.typography.labelLarge) }
            Text(
                "sp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        Slider(
            value = sp,
            onValueChange = { apply(it) },
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
        // 实时预览：字号一改就看到字幕长什么样
        Text(
            sample,
            fontSize = sp.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

/**
 * 步进器用的数值框：高度由调用方给定（这里与 FilterChip 同高）。
 *
 * OutlinedTextField 自带 56dp 最小高度，压不到芯片那种 32dp，
 * 所以改成「描边胶囊 + 居中文本」的自绘输入框，视觉与主题芯片一致。
 */
@Composable
private fun StepperNumberBox(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    shape: Shape,
    border: BorderStroke
) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface, shape)
            .border(border, shape),
        contentAlignment = Alignment.Center
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { inner() }
            }
        )
    }
}

/**
 * 关于对话框：版本号 + 版本规则 + 编写方式（AI 分析 SubTitleEdit 后全程编写）
 * + 代码许可（采用上游代码 → 原项目许可；其他代码 → MIT）+ 第三方库许可。
 */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(
                        R.string.about_version,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE
                    ),
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.about_version_policy),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.about_ai), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.about_licenses), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.about_license_upstream), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.about_license_self), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.about_license_deps), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.about_close)) }
        }
    )
}

/** 平移时间对话框 —— 对应 SE 的 Synchronization → Adjust time 窗口 */
@Composable
fun ShiftTimesDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    var scopeAll by remember { mutableStateOf(true) }
    var forward by remember { mutableStateOf(true) }
    var hours by remember { mutableStateOf("0") }
    var minutes by remember { mutableStateOf("0") }
    var seconds by remember { mutableStateOf("5") }
    var millis by remember { mutableStateOf("0") }

    fun part(s: String): Long = s.trim().toLongOrNull()?.coerceIn(0, 9999) ?: 0L
    val delta = (part(hours) * 3_600_000 + part(minutes) * 60_000 +
            part(seconds) * 1_000 + part(millis)).let { if (forward) -it else it }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shift_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = scopeAll, onClick = { scopeAll = true })
                    Text(stringResource(R.string.shift_all))
                    Spacer(Modifier.width(12.dp))
                    RadioButton(selected = !scopeAll, onClick = { scopeAll = false })
                    Text(stringResource(R.string.shift_from_selected))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = forward, onClick = { forward = true },
                        label = { Text(stringResource(R.string.shift_forward)) })
                    FilterChip(selected = !forward, onClick = { forward = false },
                        label = { Text(stringResource(R.string.shift_backward)) })
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.shift_amount), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(stringResource(R.string.shift_hours), hours) { hours = it }
                    NumField(stringResource(R.string.shift_minutes), minutes) { minutes = it }
                    NumField(stringResource(R.string.shift_seconds), seconds) { seconds = it }
                    NumField(stringResource(R.string.shift_millis), millis) { millis = it }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { seconds = "1" }) { Text("1s") }
                    OutlinedButton(onClick = { seconds = "5" }) { Text("5s") }
                    OutlinedButton(onClick = { minutes = "1"; seconds = "0" }) { Text("1min") }
                    OutlinedButton(onClick = { minutes = "10"; seconds = "0" }) { Text("10min") }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    (if (delta < 0) "-" else "+") + fmtMs(kotlin.math.abs(delta)),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                if (scopeAll) vm.shiftAllTimes(delta) else vm.shiftFromSelected(delta)
                onDismiss()
            }) { Text(stringResource(R.string.shift_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() }) },
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.width(72.dp)
    )
}

/** 查找与替换对话框 */
@Composable
fun SearchReplaceDialog(vm: EditorViewModel, onGoto: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }

    fun doFindNext() {
        if (query.isEmpty()) return
        val from = vm.play.value.selectedCueIndex
        var idx = vm.findNext(query, from + 1)
        if (idx < 0) idx = vm.findNext(query, 0)
        if (idx >= 0) {
            vm.selectCue(idx)
            onGoto(idx)
        } else {
            vm.notify(context.getString(R.string.sr_not_found))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_search_replace)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    label = { Text(stringResource(R.string.sr_search)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = replacement, onValueChange = { replacement = it },
                    label = { Text(stringResource(R.string.sr_replace)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = matchCase, onCheckedChange = { matchCase = it })
                    Text("区分大小写")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { doFindNext() }) { Text(stringResource(R.string.sr_find_next)) }
                    OutlinedButton(onClick = {
                        val sel = vm.play.value.selectedCueIndex
                        if (sel >= 0) {
                            vm.replaceOneAt(sel, query, replacement, matchCase)
                            doFindNext()
                        }
                    }) { Text(stringResource(R.string.sr_replace_one)) }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val n = vm.replaceAll(query, replacement, matchCase)
                vm.notify(
                    if (n == 0) context.getString(R.string.sr_not_found)
                    else context.getString(R.string.sr_replaced_count).format(n)
                )
            }) { Text(stringResource(R.string.sr_replace_all)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}

/** 另存为：先选格式与文件名，再走 SAF 创建文件 */
@Composable
fun SaveAsDialog(
    vm: EditorViewModel,
    onConfirm: (suggestedName: String, formatName: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember {
        mutableStateOf(vm.doc.value.fileName.substringBeforeLast('.', "").ifEmpty { "subtitle" })
    }
    var formatName by remember { mutableStateOf(vm.doc.value.formatName) }
    if (SubtitleFormats.all.none { it.name == formatName }) formatName = SubtitleFormats.srt.name

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_as_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.save_as_format), style = MaterialTheme.typography.labelMedium)
                SubtitleFormats.all.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = formatName == f.name, onClick = { formatName = f.name })
                        Text("${f.name} (.${f.extensions.first()})")
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(stringResource(R.string.save_as_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val ext = SubtitleFormats.byName(formatName).extensions.first()
                onConfirm("$name.$ext", formatName)
            }) { Text(stringResource(R.string.save_as_go)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } }
    )
}

/** 设置对话框：字号 / 主题 / 自动滚动 / 帧率 / 保持时长 */
@Composable
fun SettingsDialog(vm: EditorViewModel, onAbout: () -> Unit, onDismiss: () -> Unit) {
    val prefs = vm.prefs
    var theme by remember { mutableStateOf(prefs.themeMode) }
    var columns by remember { mutableStateOf(prefs.columns()) }
    var overlay by remember { mutableStateOf(prefs.overlayVisible) }
    var controls by remember { mutableStateOf(prefs.controlsVisible) }
    var expand by remember { mutableStateOf(prefs.expandLongCues) }
    var rememberOn by remember { mutableStateOf(prefs.rememberPosition) }
    var posTick by remember { mutableStateOf(0) }
    val remembered = remember(posTick) { prefs.readingPositionCount() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FontSizeRow(
                    label = stringResource(R.string.settings_list_font),
                    valueSp = prefs.listFontSp,
                    range = 11f..26f,
                    sample = stringResource(R.string.settings_font_sample_list),
                    onChange = { prefs.listFontSp = it; vm.refreshSettings() }
                )
                Spacer(Modifier.height(10.dp))
                FontSizeRow(
                    label = stringResource(R.string.settings_overlay_font),
                    valueSp = prefs.overlayFontSp,
                    range = 12f..40f,
                    sample = stringResource(R.string.settings_font_sample_overlay),
                    onChange = { prefs.overlayFontSp = it; vm.refreshSettings() }
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = theme == 0, onClick = { theme = 0; prefs.themeMode = 0; vm.refreshSettings() },
                        label = { Text(stringResource(R.string.theme_system)) })
                    FilterChip(selected = theme == 1, onClick = { theme = 1; prefs.themeMode = 1; vm.refreshSettings() },
                        label = { Text(stringResource(R.string.theme_light)) })
                    FilterChip(selected = theme == 2, onClick = { theme = 2; prefs.themeMode = 2; vm.refreshSettings() },
                        label = { Text(stringResource(R.string.theme_dark)) })
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_auto_scroll), modifier = Modifier.weight(1f))
                    Switch(checked = prefs.autoScroll, onCheckedChange = {
                        prefs.autoScroll = it; vm.refreshSettings()
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_keep_time), modifier = Modifier.weight(1f))
                    Switch(checked = prefs.keepTime, onCheckedChange = {
                        prefs.keepTime = it; vm.refreshSettings()
                    })
                }
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.settings_columns), style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.col_index), modifier = Modifier.weight(1f))
                    Switch(checked = columns.showIndex, onCheckedChange = {
                        columns = columns.copy(showIndex = it); vm.setColumns(columns)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.col_start), modifier = Modifier.weight(1f))
                    Switch(checked = columns.showStart, onCheckedChange = {
                        columns = columns.copy(showStart = it); vm.setColumns(columns)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.col_end), modifier = Modifier.weight(1f))
                    Switch(checked = columns.showEnd, onCheckedChange = {
                        columns = columns.copy(showEnd = it); vm.setColumns(columns)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.col_duration), modifier = Modifier.weight(1f))
                    Switch(checked = columns.showDuration, onCheckedChange = {
                        columns = columns.copy(showDuration = it); vm.setColumns(columns)
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_overlay_show), modifier = Modifier.weight(1f))
                    Switch(checked = overlay, onCheckedChange = {
                        overlay = it; vm.setOverlayVisible(it)
                    })
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_controls_show), modifier = Modifier.weight(1f))
                    Switch(checked = controls, onCheckedChange = {
                        controls = it; vm.setControlsVisible(it)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_expand_long_cues), modifier = Modifier.weight(1f))
                    Switch(checked = expand, onCheckedChange = {
                        expand = it; vm.setExpandLongCues(it)
                    })
                }
                Text(
                    stringResource(R.string.list_row_height_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_remember_position), modifier = Modifier.weight(1f))
                    Switch(checked = prefs.rememberPosition, onCheckedChange = {
                        rememberOn = it; vm.setRememberPosition(it)
                    })
                }
                if (rememberOn) {
                    OutlinedButton(
                        onClick = { vm.clearAllReadingPositions(); posTick++ },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.settings_clear_positions))
                    }
                    Text(
                        stringResource(R.string.settings_clear_positions_hint, remembered),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                // 常用文件夹：替代“记住最后浏览的文件夹”。
                // 起始位置只是给系统选择器的建议，各家 ROM 实测会忽略；
                // 收藏的目录带着长期授权，应用自己列内容、自己开文件，任何机器上行为一致。
                Text(stringResource(R.string.settings_favorites_title), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(4.dp))
                var favTick by remember { mutableStateOf(0) }
                val favorites = remember(favTick) { vm.favoriteFolders() }
                Text(
                    if (favorites.isEmpty()) stringResource(R.string.settings_favorites_none)
                    else stringResource(R.string.settings_favorites_count, favorites.size),
                    style = MaterialTheme.typography.bodySmall
                )
                favorites.forEach { f ->
                    Text(
                        f.name + "  ·  " + FavoriteMemory.folderPathLabel(f.docId),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    stringResource(R.string.settings_favorites_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
                )
                if (favorites.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { vm.clearFavoriteFolders(); favTick++ },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.settings_favorites_clear))
                    }
                }
                Spacer(Modifier.height(10.dp))
                var fpsText by remember { mutableStateOf(prefs.fps.toString()) }
                OutlinedTextField(
                    value = fpsText,
                    onValueChange = { v ->
                        fpsText = v
                        v.toDoubleOrNull()?.takeIf { it in 1.0..240.0 }?.let {
                            prefs.fps = it; vm.refreshSettings()
                        }
                    },
                    label = { Text(stringResource(R.string.settings_fps)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onAbout, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.menu_about))
                }
                Text(
                    stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } }
    )
}
