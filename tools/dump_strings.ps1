param(
    [string]$Current = 'D:\Code\subtitle\app\src\main\res\values\strings.xml',
    [string]$Merged = 'D:\Code\subtitle\app\build\intermediates\incremental\debug\mergeDebugResources\merged.dir\values\values.xml',
    [string]$Out = 'D:\Code\subtitle\tools\strings_dump.tsv'
)

function Get-Pairs([string]$path) {
    $raw = [IO.File]::ReadAllText($path, [Text.Encoding]::UTF8)
    $list = New-Object System.Collections.Generic.List[object]
    # 一条 string 标签：<string name="k" ...>value</string>
    foreach ($m in [regex]::Matches($raw, '(?s)<string name="([a-zA-Z0-9_]+)"[^>]*>(.*?)</string>')) {
        $list.Add([pscustomobject]@{ key = $m.Groups[1].Value; val = $m.Groups[2].Value })
    }
    return $list
}

$cur = Get-Pairs $Current
$map = @{}
foreach ($p in Get-Pairs $Merged) { $map[$p.key] = $p.val }

# 乱码判定：出现这些高频 mojibake 字符就算坏
$bad = [regex]'[鐨锛鈥銆甯鏇鏈鐢鎵鍔璁瑙鏂瀛瀵绔闇鑳鎶鑰鑳鎹鏄鎿鐨勫瓧鏂囬€]'
$lines = New-Object System.Collections.Generic.List[string]
foreach ($p in $cur) {
    $src = 'cur'
    $val = $p.val
    if ($bad.IsMatch($val)) {
        if ($map.ContainsKey($p.key)) { $val = $map[$p.key]; $src = 'merged' }
        else { $src = 'BAD-NORECOVERY' }
    }
    $lines.Add(($p.key + "`t" + $src + "`t" + ($val -replace "`r?`n", '\n')))
}
[IO.File]::WriteAllLines($Out, $lines, [Text.Encoding]::UTF8)
Write-Output ("keys=" + $cur.Count + "  written=" + $lines.Count)
