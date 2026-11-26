# PocketDesk-Tray: startet PocketDesk am PC, sobald das Handy per USB angeschlossen ist (scrcpy --new-display).
# Symbol im Infobereich mit Menue: PocketDesk starten/beenden, Aufloesung, Vollbild, Automatik, Mit Windows starten.
# Start ohne Konsolenfenster: Start-PocketDesk-Tray.vbs. Einstellungen: %APPDATA%\PocketDesk\tray.json.
# Windows PowerShell 5.1, nur .NET/WinForms, keine Fremdmodule.

Add-Type -AssemblyName System.Windows.Forms
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = "Continue"

# ---- Nur eine Instanz
$mutex = New-Object System.Threading.Mutex($false, "Global\PocketDesk-Tray")
if (-not $mutex.WaitOne(0)) { exit }

$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$cfgDir = Join-Path $env:APPDATA "PocketDesk"
$cfgFile = Join-Path $cfgDir "tray.json"
New-Item -ItemType Directory -Force $cfgDir | Out-Null

# ---- Werkzeuge finden (System-adb zuerst; scrcpy bekommt dasselbe adb, sonst toeten sich zwei Server gegenseitig)
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
$scrcpy = (Get-Command scrcpy -ErrorAction SilentlyContinue).Source
if (-not $scrcpy) {
    $scrcpy = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Genymobile.scrcpy*\scrcpy-win64-*\scrcpy.exe" -ErrorAction SilentlyContinue |
        Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
}
if (-not $adb -and $scrcpy) { $adb = Join-Path (Split-Path $scrcpy) "adb.exe" }
if (-not $adb -or -not $scrcpy -or -not (Test-Path $scrcpy)) {
    [System.Windows.Forms.MessageBox]::Show("adb oder scrcpy nicht gefunden.`nscrcpy installieren: winget install Genymobile.scrcpy", "PocketDesk") | Out-Null
    exit
}
$env:ADB = $adb

# ---- Einstellungen
$cfg = @{ res = "1920x1080"; fullscreen = $true; auto = $true }
if (Test-Path $cfgFile) {
    try {
        $j = Get-Content $cfgFile -Raw | ConvertFrom-Json
        foreach ($k in @("res", "fullscreen", "auto")) { if ($null -ne $j.$k) { $cfg[$k] = $j.$k } }
    } catch {}
}
function Save-Cfg { $cfg | ConvertTo-Json | Set-Content -Encoding UTF8 $cfgFile }

# DPI passend zur Aufloesung: 130 dpi bei 1080p (wie TV/Browser), proportional dazu.
function Get-Dpi([string]$res) { [int][Math]::Round(130 * [int]($res.Split("x")[1]) / 1080) }

function Get-MonitorRes {
    $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
    "$($b.Width)x$($b.Height)"
}

# ---- Zustand
$script:proc = $null          # laufender scrcpy-Prozess
$script:serial = $null        # verbundenes Handy (USB)
$script:userStopped = $false  # nach "PocketDesk beenden" nicht sofort automatisch neu starten (bis zum naechsten Einstecken)

function Find-Phone {
    # USB-Geraete (Serien ohne ":"), auf denen die PocketDesk-App installiert ist.
    $lines = & $adb devices 2>$null | Select-Object -Skip 1
    foreach ($l in $lines) {
        $p = $l -split "\s+"
        if ($p.Count -ge 2 -and $p[1] -eq "device" -and $p[0] -notmatch ":") {
            $pkg = & $adb -s $p[0] shell pm path io.github.pocketdesk 2>$null
            if ($pkg -match "package:") { return $p[0] }
        }
    }
    return $null
}

function Test-Running { $null -ne $script:proc -and -not $script:proc.HasExited }

function Start-Dex {
    if (Test-Running) { return }
    if (-not $script:serial) { Show-Tip "Kein Handy per USB gefunden." ; return }
    $res = if ($cfg.res -eq "monitor") { Get-MonitorRes } else { $cfg.res }
    $dpi = Get-Dpi $res
    $sargs = @("-s", $script:serial, "--new-display=$res/$dpi", "--keyboard=uhid", "--mouse=uhid", "--video-codec=h265",
        "--no-vd-system-decorations", "--window-title=PocketDesk",
        # Wie beim TV: Encoder auf niedrige Latenz (Median 62 -> 34 ms belegt), Ton nur am PC (Handy stumm).
        "--video-codec-options=priority:int=0,latency:int=1,vendor.qti-ext-enc-low-latency.enable:int=1", "--audio-source=playback")
    if ($cfg.fullscreen) { $sargs += "--fullscreen" }
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $scrcpy
    $psi.Arguments = ($sargs -join " ")
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    $psi.EnvironmentVariables["ADB"] = $adb
    $script:proc = [System.Diagnostics.Process]::Start($psi)
    $script:userStopped = $false
    Show-Tip "PocketDesk gestartet ($res, $dpi dpi). Vollbild verlassen: Alt+F oder Fenster schließen."
    Update-Menu
}

function Stop-Dex {
    if (Test-Running) { try { $script:proc.Kill() } catch {} }
    $script:proc = $null
    $script:userStopped = $true
    Update-Menu
}

# ---- Tray-Symbol und Menue
$icon = New-Object System.Windows.Forms.NotifyIcon
$icoPath = Join-Path $here "pocketdesk.ico"
$icon.Icon = if (Test-Path $icoPath) { New-Object System.Drawing.Icon($icoPath) } else { [System.Drawing.SystemIcons]::Application }
$icon.Text = "PocketDesk"
$icon.Visible = $true

function Show-Tip([string]$t) { $icon.BalloonTipTitle = "PocketDesk"; $icon.BalloonTipText = $t; $icon.ShowBalloonTip(3000) }

$menu = New-Object System.Windows.Forms.ContextMenuStrip
$miStatus = $menu.Items.Add("Status")
$miStatus.Enabled = $false
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))
$miStart = $menu.Items.Add("PocketDesk starten")
$miStart.add_Click({ $script:serial = Find-Phone; Start-Dex })
$miStop = $menu.Items.Add("PocketDesk beenden")
$miStop.add_Click({ Stop-Dex })
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))

$miRes = New-Object System.Windows.Forms.ToolStripMenuItem("Auflösung")
[void]$menu.Items.Add($miRes)
foreach ($r in @("1920x1080", "2560x1440", "3840x2160", "monitor")) {
    $label = if ($r -eq "monitor") { "Wie Monitor ($(Get-MonitorRes))" } else { $r }
    $it = New-Object System.Windows.Forms.ToolStripMenuItem($label)
    $it.Tag = $r
    $it.add_Click({ param($s) $cfg.res = $s.Tag; Save-Cfg; Update-Menu; if (Test-Running) { Show-Tip "Gilt ab dem nächsten Start von PocketDesk." } })
    [void]$miRes.DropDownItems.Add($it)
}
$miFull = New-Object System.Windows.Forms.ToolStripMenuItem("Vollbild")
$miFull.add_Click({ $cfg.fullscreen = -not $cfg.fullscreen; Save-Cfg; Update-Menu })
[void]$menu.Items.Add($miFull)
$miAuto = New-Object System.Windows.Forms.ToolStripMenuItem("Automatisch starten, wenn das Handy angesteckt wird")
$miAuto.add_Click({ $cfg.auto = -not $cfg.auto; Save-Cfg; Update-Menu })
[void]$menu.Items.Add($miAuto)

# Autostart mit Windows: Verknuepfung im Autostart-Ordner auf die VBS (startet ohne Konsolenfenster).
$startupLnk = Join-Path ([Environment]::GetFolderPath("Startup")) "PocketDesk-Tray.lnk"
$miBoot = New-Object System.Windows.Forms.ToolStripMenuItem("Mit Windows starten")
$miBoot.add_Click({
    if (Test-Path $startupLnk) { Remove-Item $startupLnk -Force }
    else {
        $sh = New-Object -ComObject WScript.Shell
        $l = $sh.CreateShortcut($startupLnk)
        $l.TargetPath = "wscript.exe"
        $l.Arguments = "`"$(Join-Path $here 'Start-PocketDesk-Tray.vbs')`""
        $l.IconLocation = $icoPath
        $l.Save()
    }
    Update-Menu
})
[void]$menu.Items.Add($miBoot)
[void]$menu.Items.Add((New-Object System.Windows.Forms.ToolStripSeparator))
$miQuit = $menu.Items.Add("Tray beenden")
$miQuit.add_Click({ $timer.Stop(); $icon.Visible = $false; $icon.Dispose(); [System.Windows.Forms.Application]::Exit() })
$icon.ContextMenuStrip = $menu
# Doppelklick: PocketDesk starten bzw. Fenster nach vorn holen ist Sache von scrcpy; hier nur starten.
$icon.add_DoubleClick({ $script:serial = Find-Phone; Start-Dex })

function Update-Menu {
    $run = Test-Running
    $miStatus.Text = if ($run) { "PocketDesk läuft ($script:serial)" } elseif ($script:serial) { "Handy verbunden ($script:serial)" } else { "Kein Handy per USB" }
    $icon.Text = "PocketDesk – " + $miStatus.Text
    $miStart.Enabled = -not $run -and $null -ne $script:serial
    $miStop.Enabled = $run
    foreach ($it in $miRes.DropDownItems) { $it.Checked = ($it.Tag -eq $cfg.res) }
    $miFull.Checked = [bool]$cfg.fullscreen
    $miAuto.Checked = [bool]$cfg.auto
    $miBoot.Checked = Test-Path $startupLnk
}

# ---- Abfrage alle 3 s: Handy angesteckt/abgezogen, scrcpy beendet
$timer = New-Object System.Windows.Forms.Timer
$timer.Interval = 3000
$timer.add_Tick({
    $now = Find-Phone
    if ($now -ne $script:serial) {
        if ($now) { $script:userStopped = $false; Show-Tip "Handy verbunden ($now)." }
        $script:serial = $now
    }
    # Fenster geschlossen oder scrcpy beendet: nicht sofort neu starten, erst beim naechsten Einstecken (oder per Menue).
    if ($script:proc -and $script:proc.HasExited) { $script:proc = $null; $script:userStopped = $true }
    if ($cfg.auto -and $script:serial -and -not (Test-Running) -and -not $script:userStopped) { Start-Dex }
    Update-Menu
})

$script:serial = Find-Phone
Update-Menu
$timer.Start()
[System.Windows.Forms.Application]::Run()
$mutex.ReleaseMutex()
