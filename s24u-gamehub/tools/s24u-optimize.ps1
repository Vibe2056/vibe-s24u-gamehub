<#
.SYNOPSIS
    Non-root Samsung Galaxy S24 Ultra optimizer & live RAM profiler for S24U GameHub (Winlator Cmod Bionic).

.DESCRIPTION
    Applies safe, reversible ADB tweaks on a non-rooted Galaxy S24 Ultra (Snapdragon 8 Gen 3, 12 GB RAM):
      1. Disables Android's Phantom Process Killer (prevents One UI from killing Wine/FEXCore child threads).
      2. Whitelists the app from Doze/App Standby and enables Android Game Mode (performance).
      3. Optionally trims cached background processes (-TrimBackground) to reclaim 1-2 GB RAM before heavy AAA games.
      4. Provides a live memory & thermal monitor (-Monitor) and clean stock restore (-Revert).

.EXAMPLE
    .\s24u-optimize.ps1
    .\s24u-optimize.ps1 -TrimBackground
    .\s24u-optimize.ps1 -Monitor
    .\s24u-optimize.ps1 -Revert
#>

[CmdletBinding()]
param(
    [string]$PackageName = "com.winlator.cmod",
    [string]$Serial = "",
    [switch]$TrimBackground,
    [switch]$Monitor,
    [switch]$Revert
)

$ErrorActionPreference = "Stop"

function Resolve-AdbPath {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }

    $candidates = @(
        (Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"),
        (Join-Path $env:USERPROFILE "AppData\Local\Android\Sdk\platform-tools\adb.exe"),
        "C:\platform-tools\adb.exe"
    )
    foreach ($path in $candidates) {
        if (Test-Path $path) { return $path }
    }
    throw "adb.exe not found. Install Android SDK platform-tools (e.g. via 'android sdk install platform-tools') or add adb to PATH."
}

$adb = Resolve-AdbPath
$adbBaseArgs = @()
if ($Serial) { $adbBaseArgs += @("-s", $Serial) }

function Invoke-Adb {
    param([string[]]$Arguments, [switch]$IgnoreError)
    $allArgs = $adbBaseArgs + $Arguments
    $output = & $adb @allArgs 2>&1
    if (-not $IgnoreError -and $LASTEXITCODE -ne 0) {
        throw "ADB failed ($($Arguments -join ' ')): $output"
    }
    return ($output -join "`n").Trim()
}

Write-Host "Using ADB: $adb" -ForegroundColor Cyan

# Verify device connection
$devicesRaw = Invoke-Adb @("devices")
$onlineDevices = ($devicesRaw -split "`n" | Select-Object -Skip 1 | Where-Object { $_ -match "\sdevice$" })
if (-not $onlineDevices) {
    Write-Host $devicesRaw
    throw "No authorized Android device found. Enable USB Debugging (or Wireless Debugging) on your S24 Ultra and accept the RSA prompt."
}

$model = Invoke-Adb @("shell", "getprop", "ro.product.model")
$soc = Invoke-Adb @("shell", "getprop", "ro.soc.model")
$androidVer = Invoke-Adb @("shell", "getprop", "ro.build.version.release")
$sdkInt = Invoke-Adb @("shell", "getprop", "ro.build.version.sdk")

Write-Host "Connected Device : $model (SoC: $soc | Android $androidVer / API $sdkInt)" -ForegroundColor Green

function Show-MemorySnapshot {
    $meminfo = Invoke-Adb @("shell", "cat", "/proc/meminfo")
    $map = @{}
    foreach ($line in ($meminfo -split "`n")) {
        if ($line -match "^(\w+):\s+(\d+)\s+kB") {
            $map[$matches[1]] = [math]::Round(([double]$matches[2]) / 1024, 1)
        }
    }
    $totalMB = $map["MemTotal"]
    $availMB = $map["MemAvailable"]
    $swapTotalMB = $map["SwapTotal"]
    $swapFreeMB = $map["SwapFree"]
    $swapUsedMB = if ($swapTotalMB -and $swapFreeMB) { [math]::Round($swapTotalMB - $swapFreeMB, 1) } else { 0 }

    Write-Host ("RAM Total: {0} MB | Available: {1} MB | zRAM/Swap: {2}/{3} MB used" -f $totalMB, $availMB, $swapUsedMB, $swapTotalMB) -ForegroundColor Yellow

    if ($swapTotalMB -gt 6144) {
        Write-Host "  [Tip] Large RAM Plus / zRAM detected (>6 GB). Heavy swap-to-UFS can cause frame stutters in AAA games." -ForegroundColor DarkYellow
        Write-Host "        On a 12 GB S24 Ultra, test RAM Plus at 2 GB or 4 GB (Settings -> Device Care -> Memory -> RAM Plus)." -ForegroundColor DarkYellow
    }
}

if ($Revert) {
    Write-Host "`nReverting S24 Ultra tweaks back to stock One UI defaults..." -ForegroundColor Cyan
    Invoke-Adb @("shell", "/system/bin/device_config", "set_sync_disabled_for_tests", "none") -IgnoreError | Out-Null
    Invoke-Adb @("shell", "/system/bin/device_config", "delete", "activity_manager", "max_phantom_processes") -IgnoreError | Out-Null
    Invoke-Adb @("shell", "settings", "put", "global", "settings_enable_monitor_phantom_procs", "true") -IgnoreError | Out-Null
    Invoke-Adb @("shell", "cmd", "game", "mode", "standard", $PackageName) -IgnoreError | Out-Null
    Invoke-Adb @("shell", "dumpsys", "deviceidle", "whitelist", "-$PackageName") -IgnoreError | Out-Null
    Write-Host "Done. Stock One UI defaults restored." -ForegroundColor Green
    exit 0
}

if ($Monitor) {
    Write-Host "`nStarting live S24 Ultra RAM & Thermal monitor for '$PackageName' (Ctrl+C to stop)..." -ForegroundColor Cyan
    while ($true) {
        $ts = Get-Date -Format "HH:mm:ss"
        $meminfo = Invoke-Adb @("shell", "cat", "/proc/meminfo") -IgnoreError
        $availMB = 0
        if ($meminfo -match "MemAvailable:\s+(\d+)\s+kB") {
            $availMB = [math]::Round(([double]$matches[1]) / 1024, 0)
        }

        $mainPid = Invoke-Adb @("shell", "pidof", $PackageName) -IgnoreError
        $gamePid = Invoke-Adb @("shell", "pidof", "${PackageName}:game") -IgnoreError

        $gamePssMB = 0
        if ($gamePid) {
            $dump = Invoke-Adb @("shell", "dumpsys", "meminfo", "${PackageName}:game") -IgnoreError
            if ($dump -match "TOTAL PSS:\s+(\d+)") {
                $gamePssMB = [math]::Round(([double]$matches[1]) / 1024, 0)
            }
        }

        $batt = Invoke-Adb @("shell", "dumpsys", "battery") -IgnoreError
        $tempC = "?"
        if ($batt -match "temperature:\s+(\d+)") {
            $tempC = [math]::Round(([double]$matches[1]) / 10.0, 1)
        }

        $mainState = if ($mainPid) { "ALIVE(pid=$mainPid)" } else { "STOPPED(0 MB)" }
        $gameState = if ($gamePid) { "RUNNING(pid=$gamePid, PSS=${gamePssMB}MB)" } else { "IDLE" }

        $color = if ($availMB -lt 1500) { "Red" } elseif ($availMB -lt 2500) { "Yellow" } else { "Green" }
        Write-Host ("[{0}] FreeRAM: {1} MB | Batt: {2} C | Launcher(:main): {3} | Runtime(:game): {4}" -f $ts, $availMB, $tempC, $mainState, $gameState) -ForegroundColor $color
        Start-Sleep -Seconds 2
    }
    exit 0
}

Write-Host "`n--- Before Optimization ---" -ForegroundColor Cyan
Show-MemorySnapshot

Write-Host "`n[1/4] Disabling Android Phantom Process Killer (prevents Wine/FEXCore SIGKILL)..." -ForegroundColor Cyan
Invoke-Adb @("shell", "/system/bin/device_config", "set_sync_disabled_for_tests", "persistent") -IgnoreError | Out-Null
Invoke-Adb @("shell", "/system/bin/device_config", "put", "activity_manager", "max_phantom_processes", "2147483647") -IgnoreError | Out-Null
Invoke-Adb @("shell", "settings", "put", "global", "settings_enable_monitor_phantom_procs", "false") -IgnoreError | Out-Null

Write-Host "[2/4] Whitelisting '$PackageName' from Doze & background throttling..." -ForegroundColor Cyan
$pkgInstalled = Invoke-Adb @("shell", "pm", "path", $PackageName) -IgnoreError
if ($pkgInstalled) {
    Invoke-Adb @("shell", "dumpsys", "deviceidle", "whitelist", "+$PackageName") -IgnoreError | Out-Null
    Invoke-Adb @("shell", "cmd", "appops", "set", $PackageName, "RUN_IN_BACKGROUND", "allow") -IgnoreError | Out-Null
    Invoke-Adb @("shell", "cmd", "appops", "set", $PackageName, "RUN_ANY_IN_BACKGROUND", "allow") -IgnoreError | Out-Null
    Write-Host "[3/4] Enabling Android Game Mode (performance) for '$PackageName'..." -ForegroundColor Cyan
    Invoke-Adb @("shell", "cmd", "game", "mode", "performance", $PackageName) -IgnoreError | Out-Null
} else {
    Write-Host "  Package '$PackageName' is not installed yet — skipping per-app whitelist (re-run after installing APK)." -ForegroundColor DarkYellow
}

if ($TrimBackground) {
    Write-Host "[4/4] Trimming safe cached background apps (am kill-all)..." -ForegroundColor Cyan
    Invoke-Adb @("shell", "am", "kill-all") -IgnoreError | Out-Null
    Start-Sleep -Seconds 1
} else {
    Write-Host "[4/4] Background trim skipped (pass -TrimBackground right before launching a heavy AAA game)." -ForegroundColor DarkGray
}

Write-Host "`n--- After Optimization ---" -ForegroundColor Cyan
Show-MemorySnapshot

Write-Host "`nManual One UI Tips (Non-Root S24 Ultra):" -ForegroundColor Green
Write-Host "  1. Samsung Game Booster -> Labs -> Enable 'Alternate game performance management' (reduces GOS throttling)."
Write-Host "  2. Device Care -> Battery -> Background usage limits -> Put unused apps in Deep Sleep."
Write-Host "  3. Use a MagSafe/clip phone cooler for sustained 40-60 FPS on DX11/DX12 AAA titles."
Write-Host "  4. Run '.\s24u-optimize.ps1 -Monitor' while gaming to inspect live Free RAM and verify :main = 0 MB."
