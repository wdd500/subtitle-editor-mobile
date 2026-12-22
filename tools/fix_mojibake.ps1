$ErrorActionPreference = 'Stop'
$GT   = [string][char]0x203A   # ›  (breadcrumb separator)
$MDOT = [string][char]0x00B7   # ·  (middle dot)
$MIN  = [string][char]0xFF0D   # － fullwidth minus
$PLUS = [string][char]0xFF0B   # ＋ fullwidth plus

function Fix-File($path, $map) {
    $lines = [System.Collections.Generic.List[string]]([System.IO.File]::ReadAllLines($path))
    foreach ($n in ($map.Keys | Sort-Object -Descending)) {
        $idx = $n - 1
        $lines.RemoveAt($idx)
        $lines.InsertRange($idx, [string[]]$map[$n])
    }
    [System.IO.File]::WriteAllText($path, ($lines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding($false)))
    $left = @([System.IO.File]::ReadAllLines($path) | Where-Object { $_ -match "\uFFFD" })
    Write-Host "$path remaining damaged lines: $($left.Count)"
    foreach ($l in $left) { Write-Host ("  LEFT: " + $l) }
}

# ---------------- SubtitleFileRepo.kt ----------------
$repo = @{}
$repo[14]  = @(' * 通过 SAF (content:// Uri) 读写字幕文件；自动识别编码。 */')
$repo[36]  = @('    /** 读取并解析字幕；失败时返回异常 */')
$repo[39]  = @('            ?: error("无法打开输入流")')
$repo[54]  = @('        } ?: error("无法打开输出流")')
$repo[69]  = @(
    '     * 把这次打开/另存的权限存成长期有效，重启和重装后“最近打开”仍然能用。',
    '     * 先按读+写要（就地保存需要写权限），若 provider 不给写就退回只读。',
    '     */'
)
$repo[78]  = @('    // ---------------- 同目录同名配对（字幕 ↔ 视频/音频）----------------')
$repo[80]  = @('    /** 同目录里发现的一个候选文件 */')
$repo[84]  = @(
    '     * 列出该文件所在目录里的其他文件（SAF 文档 URI 才支持）。',
    '     * 只用于“打开字幕顺手找同名视频 / 打开视频顺手找同名字幕”，失败时返回空列表。',
    '     */'
)
$repo[133] = @(
    '     * 在同目录里找与 [uri] 配对的媒体文件；[exclude] 用于避免重复打开正在用的那个。',
    '     */'
)
$repo[137] = @('    /** 在同目录里找与媒体 [uri] 配对的字幕文件 */')
$repo[142] = @(
    '     * SAF 只把“用户选中的那一个文件”授权给我们，所以列目录通常不行。',
    '     * 这里按名字直接试探同目录里的候选文件，两条路径都试：',
    '     *  1) 同一 provider 的兄弟文档 URI（文件来自某个已授权的树时可用）；',
    '     *  2) 用户已经授权过的文件夹（“授权所在文件夹”）下的同名文件。',
    '     */'
)
$repo[151] = @(
    '        // 先试列出同目录（有些 provider 允许）',
    '        val sibs = siblings(uri)'
)
$repo[165] = @(
    '                // 大小写 / 修饰名都可能不同，最后再按规则确认一次',
    '                val ok = if (media) CompanionMedia.baseMatches(base, CompanionMedia.baseName(n))'
)
$repo[173] = @('    /** 同一个目录里叫 [fileName] 的文件可能长在哪几种 URI 上 */')
$repo[184] = @(
    '            // 收藏的目录常常是上层目录（例如收藏了 Pictures，文件在 Pictures/7 - UVs 里）：',
    '            // 先按文件真正所在的目录拼（能配对到深层文件夹），再退一层试直接放在授权目录根下的同名文件',
    '            if (parentId.isNotEmpty() && (parentId == treeId || parentId.startsWith("$treeId/"))) {'
)
$repo[220] = @('    /** 授权目录里的一个条目（子目录或文件） */')
$repo[233] = @("    /** 某个目录 id 在授权目录里的显示路径（面包屑用），如 ``$GT`` 例：Pictures $GT 7 - UVs */")
$repo[236] = @("            ?.split('/')?.filter { it.isNotEmpty() }?.joinToString(`" $GT `") ?: `"`"")
$repo[239] = @(
    '     * 列出已授权目录里 [parentDocId] 下的内容（子目录在前，同类按名字排）。',
    '     * 失败时返回异常：授权被收回、目录被删除、provider 不支持都能走到这里。',
    '     */'
)
$repo[282] = @('    /** 已授权目录里某个文档 id 对应的地址（可直接 openInputStream） */')
$repo[287] = @('    /** 授权目录本身指向的文档 id */')
$repo[305] = @(
    '     * 最近记录里的文件读不动时（授权过期、重装过、系统没给可保存的授权），',
    '     * 从已经授权过的目录（收藏的常用文件夹）里把**同一个文件**找回来：',
    '     * 先试路径最深的那个授权目录，成功返回可直接打开的地址。',
    '     */'
)
$repo[321] = @(
    '     * 把一条打不开的旧地址换成一个仍然可用的地址，两条路都试：',
    '     *  1) 它本来就是文档地址 → 挂到已授权（收藏）的目录下面重新拼一遍；'
)
$repo[322] = @(
    '     *  2) 老版本从文件管理器拿到的是 `file:///storage/emulated/0/…` → 先换成文档 id，再走第 1 条。',
    '     * 全都失败返回 null，界面据此给出“请用常用文件夹重新进入”的可操作提示。'
)
$repo[340] = @('     * 按文档 id 找一个能打开的地址：只试**路径盖得住它的已授权目录**')
$repo[341] = @(
    '     * （收藏的常用文件夹），不碰没有权限的 provider。',
    '     */'
)

Fix-File 'app\src\main\java\com\subtitleedit\mobile\data\SubtitleFileRepo.kt' $repo

# ---------------- Dialogs.kt ----------------
$dlg = @{}
$dlg[58] = @(
    " * 字号调整行：数字输入 + 「$MIN / $PLUS」按 1 步进 + 滑条，并实时预览该字号下的字幕文本。",
    ' *'
)
$dlg[60] = @(
    ' * 所以轨道 / 滑块位置跟着手指实时变化，字号也同步生效。',
    ' */'
)
$dlg[69] = @(
    '    // 局部状态：拖动/输入都先落在这里，保证即时可见',
    '    var sp by remember { mutableFloatStateOf(valueSp) }'
)
$dlg[72] = @(
    "        // 外部（$PLUS/$MIN 之外）改动时同步，避免输入框与实际值不一致",
    '        if (kotlin.math.abs(valueSp - sp) > 0.01f) {'
)
$dlg[94] = @(
    "            // 三块控件（$MIN / 数字 / $PLUS）统一高度，视觉对齐",
    '            OutlinedButton('
)
$dlg[100] = @("            ) { Text(`"$MIN`"), style = MaterialTheme.typography.labelLarge) }")
$dlg[117] = @("            ) { Text(`"$PLUS`"), style = MaterialTheme.typography.labelLarge) }")
$dlg[142] = @(
    ' * 步进器用的数值框：高度由调用方给定（这里与 FilterChip 同高）。',
    ' *'
)
$dlg[143] = @(
    ' * OutlinedTextField 自带 56dp 最小高度，压不到芯片那种 32dp，',
    ' * 所以改成「描边胶囊 + 居中文本」的自绘输入框，视觉与主题芯片一致。',
    ' */'
)
$dlg[175] = @(' * 关于对话框：版本号 + 版本规则 + 编写方式（AI 分析 SubTitleEdit 后全程编写）')
$dlg[176] = @(
    ' * + 代码许可（采用上游代码 → 原项目许可；其他代码 → MIT）+ 第三方库许可。',
    ' */'
)
$dlg[216] = @(
    '/** 平移时间对话框 —— 对应 SE 的 Synchronization → Adjust time 窗口 */',
    '@Composable'
)
$dlg[265] = @('                    (if (delta < 0) "-" else "+") + fmtMs(kotlin.math.abs(delta)),')
$dlg[332] = @('                    Text("区分大小写")')
$dlg[532] = @('                // 常用文件夹：替代“记住最后浏览的文件夹”。')
$dlg[533] = @('                // 起始位置只是给系统选择器的建议，各家 ROM 实测会忽略；')
$dlg[534] = @('                // 收藏的目录带着长期授权，应用自己列内容、自己开文件，任何机器上行为一致。')
$dlg[546] = @("                        f.name + `"  $MDOT  `" + FavoriteMemory.folderPathLabel(f.docId),")

Fix-File 'app\src\main\java\com\subtitleedit\mobile\ui\Dialogs.kt' $dlg
