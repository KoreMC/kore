@echo off

title Kore update

cd /d "%~dp0"

rem Checks the Kore jar here against the latest release on GitHub, and downloads the newer one if you want it, checked
rem against GitHub's SHA-256 for it. The jar it replaces is kept as kore-<version>.jar.old, to go back to. The rest is
rem PowerShell, below, which every Windows has.
set "KORE_UPDATE_SCRIPT=%~f0"
powershell -NoProfile -ExecutionPolicy Bypass -Command "$parts = (Get-Content -LiteralPath $env:KORE_UPDATE_SCRIPT -Raw) -split '(?m)^#{3} PowerShell #{3}\r?$', 2; & ([scriptblock]::Create($parts[1]))"
set "status=%errorlevel%"
pause
exit /b %status%

### PowerShell ###
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

# 0.3.0-SNAPSHOT as something to compare: its numbers, and whether it's a release or comes before one.
function Read-Version([string] $text) {
    if ($text -notmatch '^(\d+)\.(\d+)\.(\d+)(-.+)?$') { return $null }
    [pscustomobject]@{ Text = $text; Numbers = [version]"$($Matches[1]).$($Matches[2]).$($Matches[3])"; Release = -not $Matches[4] }
}

# Whether $a is newer than $b: by their numbers, then a release over what came before it, like 0.3.0 over 0.3.0-SNAPSHOT.
function Test-Newer($a, $b) {
    if ($a.Numbers -ne $b.Numbers) { return $a.Numbers -gt $b.Numbers }
    return $a.Release -and -not $b.Release
}

$installed = @(Get-ChildItem -Filter 'kore-*.jar' | Where-Object { $_.Extension -eq '.jar' } |
    ForEach-Object { [pscustomobject]@{ File = $_; Version = Read-Version ($_.BaseName -replace '^kore-', '') } } |
    Where-Object Version)
if ($installed.Count -gt 1) {
    Write-Host "There are $($installed.Count) Kore jars here: $(($installed.File.Name) -join ', '). Keep only the one you run, then run this again."
    exit 1
}
$current = $installed | Select-Object -First 1

try {
    $release = Invoke-RestMethod -Uri 'https://api.github.com/repos/KoreMC/kore/releases/latest' -Headers @{ 'User-Agent' = 'kore-update' }
} catch {
    Write-Host "Couldn't reach GitHub to see the latest release: $($_.Exception.Message)"
    exit 1
}
$latest = Read-Version $release.tag_name
$asset = $release.assets | Where-Object name -eq "kore-$($release.tag_name).jar" | Select-Object -First 1
if (-not $latest -or -not $asset) {
    Write-Host "The latest release, $($release.tag_name), has no Kore jar to download. See $($release.html_url)"
    exit 1
}

if ($current) {
    Write-Host "Installed: Kore $($current.Version.Text)"
    Write-Host "Latest:    Kore $($latest.Text), released $(([datetime]$release.published_at).ToString('d MMMM yyyy'))"
    if (-not (Test-Newer $latest $current.Version)) {
        Write-Host ''
        Write-Host "You're up to date."
        exit 0
    }
} else {
    Write-Host "There's no Kore jar here. The latest is Kore $($latest.Text)."
}

# A running server holds its jar, so it can't be swapped: that's said now, before the download.
if ($current) {
    try {
        [IO.File]::Open($current.File.FullName, 'Open', 'ReadWrite', 'None').Dispose()
    } catch {
        Write-Host ''
        Write-Host "Kore $($latest.Text) is out, but $($current.File.Name) is in use: stop the server, then run this again."
        exit 1
    }
}

Write-Host ''
Write-Host "What's new: $($release.html_url)"
$answer = "$(Read-Host "Download Kore $($latest.Text)? [y/N]")".Trim()
if ($answer -notmatch '^(y|yes)$') {
    Write-Host 'Nothing was changed.'
    exit 0
}

$download = "$($asset.name).download"
# Whatever goes wrong from here, a half-done download isn't left behind.
trap {
    Remove-Item -LiteralPath $download -ErrorAction SilentlyContinue
    Write-Host "The update failed: $($_.Exception.Message). Nothing was changed."
    exit 1
}
Write-Host "Downloading $($asset.name), $([math]::Round($asset.size / 1MB, 1)) MB..."
try {
    Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $download -UseBasicParsing -Headers @{ 'User-Agent' = 'kore-update' }
} catch {
    Remove-Item -LiteralPath $download -ErrorAction SilentlyContinue
    Write-Host "The download failed: $($_.Exception.Message)"
    exit 1
}

# GitHub gives each release file's SHA-256: a jar that doesn't match it is thrown away.
if ($asset.digest -match '^sha256:([0-9a-f]{64})$') {
    $expected = $Matches[1]
    $stream = [IO.File]::OpenRead((Join-Path $PWD $download))
    try { $hash = -join ([Security.Cryptography.SHA256]::Create().ComputeHash($stream) | ForEach-Object { $_.ToString('x2') }) } finally { $stream.Dispose() }
    if ($hash -ne $expected) {
        Remove-Item -LiteralPath $download
        Write-Host "The download doesn't match GitHub's SHA-256 for it, so it was thrown away. Nothing was changed."
        exit 1
    }
    Write-Host "Checked against GitHub's SHA-256."
}

if ($current) {
    $old = "$($current.File.Name).old"
    try {
        Get-ChildItem -Filter 'kore-*.jar.old' | Remove-Item
        Rename-Item -LiteralPath $current.File.FullName -NewName $old
    } catch {
        Remove-Item -LiteralPath $download -ErrorAction SilentlyContinue
        Write-Host "Couldn't move $($current.File.Name) aside: stop the server, then run this again. Nothing was changed."
        exit 1
    }
}
Rename-Item -LiteralPath $download -NewName $asset.name

Write-Host ''
Write-Host "Updated to Kore $($latest.Text). start.bat runs it."
if ($current) { Write-Host "Kore $($current.Version.Text) is kept as ${old}: to go back, delete $($asset.name) and take .old off its name." }
exit 0
