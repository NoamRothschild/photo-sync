# Removes photo-sync. Run it in PowerShell as administrator.
# Stored photos, in the photo-sync folder of your user folder, are kept.
#Requires -RunAsAdministrator
$ErrorActionPreference = 'Stop'

Get-Process -Name 'photo-sync' -ErrorAction SilentlyContinue | Stop-Process -Force -PassThru | Wait-Process -Timeout 10
Get-NetFirewallRule -DisplayName 'photo-sync' -ErrorAction SilentlyContinue | Remove-NetFirewallRule
foreach ($folder in 'CommonPrograms', 'CommonStartup') {
    $shortcut = Join-Path ([Environment]::GetFolderPath($folder)) 'photo-sync.lnk'
    if (Test-Path $shortcut) { Remove-Item -Path $shortcut }
}
$dir = Join-Path $env:ProgramFiles 'photo-sync'
if (Test-Path $dir) { Remove-Item -Path $dir -Recurse }
Write-Host 'photo-sync was removed. Your stored photos were kept.'
