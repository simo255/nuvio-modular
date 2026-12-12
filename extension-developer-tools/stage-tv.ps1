param(
    [Parameter(Mandatory)][string]$Serial,
    [Parameter(Mandatory)][ValidateSet('calendar','hello-nuvio','home-customizer','iptv','music-radio','stream-manager')][string]$Package,
    [ValidateRange(1,65535)][int]$Port = 5037
)
$ErrorActionPreference = 'Stop'
$adb = if ($env:ANDROID_HOME -and (Test-Path "$env:ANDROID_HOME\platform-tools\adb.exe")) {
    "$env:ANDROID_HOME\platform-tools\adb.exe"
} else {
    (Get-Command adb.exe).Source
}
$payload = Get-Content -Raw -LiteralPath (Join-Path $PSScriptRoot "$Package.nuvio.json")
if ($payload.Length -gt 262144 -or !$payload.Trim()) { throw 'Invalid package size' }
$target = @('-P', $Port, '-s', $Serial, 'shell', '-T', 'run-as', 'com.nuviodebug.com')
& $adb @target mkdir -p cache
if ($LASTEXITCODE) { throw 'Check the selected TV and debuggable APK.' }
$payload | & $adb @target tee cache/extension.nuvio.json | Out-Null
if ($LASTEXITCODE) { throw 'Could not stage package.' }
Write-Output 'Select Extensions > Review package from ADB on the TV.'
