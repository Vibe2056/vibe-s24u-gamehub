<#
.SYNOPSIS
    Installs VIBE S24U GameHub APK (or auto-extracts the GitHub Actions artifact .zip)
    onto a connected Samsung Galaxy S24 Ultra and applies non-root RAM/One UI tweaks.

.EXAMPLE
    .\deploy-s24u.ps1 -TrimBackground
    .\deploy-s24u.ps1 -TrimBackground -ApkPath C:\Users\DELL\Downloads\VIBE-S24U-GameHub-Cmod-v13.1-arm64-apk.zip
    .\deploy-s24u.ps1 -TrimBackground -ApkPath C:\Users\DELL\Downloads\VIBE-S24U-GameHub-Cmod-v13.1-arm64.apk
#>

[CmdletBinding()]
param(
    [string]$ApkPath = "",
    [string]$Serial = "",
    [switch]$TrimBackground
)

$ErrorActionPreference = "Stop"

function Resolve-AdbPath {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $sdkAdb = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) { return $sdkAdb }
    throw "adb.exe not found. Run 'android sdk install platform-tools' first."
}

if (-not $ApkPath) {
    $candidate = Get-ChildItem -Path "C:\Users\DELL\Downloads" -ErrorAction SilentlyContinue |
        Where-Object { -not $_.PSIsContainer -and ($_.Name -like "*S24U-GameHub*.apk" -or $_.Name -like "*S24U-GameHub*apk*.zip") } |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1

    if ($candidate) {
        $ApkPath = $candidate.FullName
    } else {
        throw "No built APK or GitHub Actions artifact .zip found in C:\Users\DELL\Downloads yet.`nBuild it first via GitHub Actions (.github/workflows/build-s24u-apk.yml), download the artifact into C:\Users\DELL\Downloads, then re-run this script."
    }
}

if (-not (Test-Path $ApkPath)) {
    throw "APK/ZIP file not found: $ApkPath"
}

$tempExtractDir = $null
if ($ApkPath.ToLower().EndsWith(".zip")) {
    $tempExtractDir = Join-Path $env:TEMP ("vibe_s24u_apk_" + [guid]::NewGuid().ToString("N"))
    Write-Host "Extracting GitHub Actions artifact zip: $ApkPath" -ForegroundColor Cyan
    Expand-Archive -Path $ApkPath -DestinationPath $tempExtractDir -Force
    $innerApk = Get-ChildItem -Path $tempExtractDir -Filter "*.apk" -Recurse | Select-Object -First 1
    if (-not $innerApk) {
        Remove-Item $tempExtractDir -Recurse -Force -ErrorAction SilentlyContinue
        throw "No .apk file found inside zip: $ApkPath"
    }
    $ApkPath = $innerApk.FullName
}

try {
    $adb = Resolve-AdbPath
    $adbArgs = @()
    if ($Serial) { $adbArgs += @("-s", $Serial) }

    Write-Host "Installing APK onto S24 Ultra: $ApkPath" -ForegroundColor Cyan
    & $adb @adbArgs install -r -g $ApkPath
    if ($LASTEXITCODE -ne 0) {
        throw "ADB install failed with exit code $LASTEXITCODE"
    }

    Write-Host "APK installed successfully! Running VIBE S24 Ultra optimizer..." -ForegroundColor Green
    $optScript = Join-Path $PSScriptRoot "s24u-optimize.ps1"
    $optParams = @{ PackageName = "com.winlator.cmod" }
    if ($Serial) { $optParams["Serial"] = $Serial }
    if ($TrimBackground) { $optParams["TrimBackground"] = $true }
    & $optScript @optParams
} finally {
    if ($tempExtractDir -and (Test-Path $tempExtractDir)) {
        Remove-Item $tempExtractDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
