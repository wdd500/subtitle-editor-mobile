param([string]$Path = 'D:\Code\subtitle\shots\h.xml', [string]$Adb = 'C:\Users\AI\AppData\Local\Android\Sdk\platform-tools\adb.exe', [switch]$Dump)
if ($Dump) { & $Adb shell uiautomator dump /sdcard/h.xml | Out-Null; & $Adb pull /sdcard/h.xml $Path | Out-Null }
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$t = Get-Content $Path -Raw -Encoding UTF8
$pat = '<node[^>]*?text="([^"]{1,40})"[^>]*?bounds="(\[[0-9,]+\]\[[0-9,]+\])"'
foreach ($m in [regex]::Matches($t, $pat)) {
    $txt = $m.Groups[1].Value
    if ($txt.Trim()) { Write-Output ("{0} | {1}" -f $txt, $m.Groups[2].Value) }
}
