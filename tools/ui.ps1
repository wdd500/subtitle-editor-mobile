# Minimal UI automation helper: dump control tree / tap by text / screenshot.
# Usage:
#   & tools\ui.ps1 list                    # list visible nodes (text, desc, bounds)
#   & tools\ui.ps1 list -Filter "regex"    # filter by text + content-desc
#   & tools\ui.ps1 tap -Match "regex"      # tap center of first matching node
#   & tools\ui.ps1 tapxy -X 100 -Y 200
#   & tools\ui.ps1 swipeup -X 700 -Y 1500
#   & tools\ui.ps1 shot -Name page         # screenshot to shots\page.png
#   & tools\ui.ps1 key -Name back          # back / home / enter / menu
param(
    [Parameter(Position = 0)][string]$Command = "list",
    [string]$Filter = ".",
    [string]$Match = "",
    [int]$X = 0,
    [int]$Y = 0,
    [string]$Name = "page",
    [string]$Key = "back"
)

$Adb = "C:\Users\AI\AppData\Local\Android\Sdk\platform-tools\adb.exe"
$Serial = "emulator-5554"
$Work = "D:\Code\subtitle\shots"
$XmlLocal = Join-Path $Work "ui.xml"

function A {
    param([string[]]$Parts)
    $out = & $Adb -s $Serial @Parts 2>&1
    return ($out | Out-String)
}

function Dump-Ui {
    for ($i = 0; $i -lt 6; $i++) {
        A @("shell", "uiautomator", "dump", "/sdcard/ui16.xml") | Out-Null
        Remove-Item $XmlLocal -Force -ErrorAction SilentlyContinue
        A @("pull", "/sdcard/ui16.xml", $XmlLocal) | Out-Null
        if (Test-Path $XmlLocal) {
            $raw = [System.IO.File]::ReadAllText($XmlLocal, [System.Text.Encoding]::UTF8)
            $start = $raw.IndexOf("<?xml")
            if ($start -lt 0) { $start = $raw.IndexOf("<hierarchy") }
            if ($start -ge 0) {
                try { return [xml]$raw.Substring($start) } catch { }
            }
        }
        Start-Sleep -Milliseconds 700
    }
    return $null
}

function Nodes($xml) {
    if ($null -eq $xml) { return @() }
    $list = @()
    foreach ($n in $xml.SelectNodes("//node")) {
        $t = $n.GetAttribute("text")
        $d = $n.GetAttribute("content-desc")
        $r = $n.GetAttribute("resource-id")
        if ([string]::IsNullOrWhiteSpace($t) -and [string]::IsNullOrWhiteSpace($d) -and [string]::IsNullOrWhiteSpace($r)) { continue }
        $b = $n.GetAttribute("bounds")
        $m = [regex]::Match($b, '\[(\d+),(\d+)\]\[(\d+),(\d+)\]')
        if (-not $m.Success) { continue }
        $x1 = [int]$m.Groups[1].Value; $y1 = [int]$m.Groups[2].Value
        $x2 = [int]$m.Groups[3].Value; $y2 = [int]$m.Groups[4].Value
        $list += [pscustomobject]@{
            text      = $t
            desc      = $d
            rid       = $r
            cls       = $n.GetAttribute("class")
            clickable = $n.GetAttribute("clickable")
            cx        = [int](($x1 + $x2) / 2)
            cy        = [int](($y1 + $y2) / 2)
            bounds    = $b
        }
    }
    return $list
}

switch ($Command) {
    "list" {
        $ns = Nodes (Dump-Ui)
        $ns | Where-Object { ($_.text + " " + $_.desc + " " + $_.rid) -match $Filter } |
            ForEach-Object { "{0,-46} | {1,-22} | {2,-26} | {3} | {4}" -f $_.text, $_.desc, $_.rid, $_.bounds, "($($_.cx),$($_.cy))" }
    }
    "tap" {
        $ns = Nodes (Dump-Ui)
        $hit = $ns | Where-Object { ($_.text + " " + $_.desc + " " + $_.rid) -match $Match } | Select-Object -First 1
        if ($null -eq $hit) { Write-Output "NO MATCH: $Match"; exit 2 }
        Write-Output ("TAP [" + $hit.text + $hit.desc + $hit.rid + "] @ " + $hit.cx + "," + $hit.cy)
        A @("shell", "input", "tap", "$($hit.cx)", "$($hit.cy)")
    }
    "tapxy" {
        Write-Output "TAP $X,$Y"
        A @("shell", "input", "tap", "$X", "$Y")
    }
    "swipeup" {
        A @("shell", "input", "swipe", "$X", "$Y", "$X", "$($Y - 600)", "300")
    }
    "shot" {
        $png = Join-Path $Work "$Name.png"
        A @("shell", "screencap", "-p", "/sdcard/shot16.png")
        Remove-Item $png -Force -ErrorAction SilentlyContinue
        A @("pull", "/sdcard/shot16.png", $png) | Out-Null
        if (Test-Path $png) { Write-Output "SHOT $png" } else { Write-Output "SHOT FAILED" }
    }
    "key" {
        $code = switch ($Key) { "back" { 4 } "home" { 3 } "enter" { 66 } "menu" { 82 } default { 4 } }
        A @("shell", "input", "keyevent", "$code")
    }
    "launch" {
        A @("shell", "am", "start", "-n", "com.subtitleedit.mobile/.MainActivity")
    }
}
