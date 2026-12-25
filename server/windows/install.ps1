# Installs or updates photo-sync. Run it in PowerShell as administrator, from
# the folder that also holds photo-sync.exe. It:
#   1. copies photo-sync.exe to C:\Program Files\photo-sync
#   2. lets Tailscale addresses, and nothing else, reach port 8787
#   3. adds photo-sync to the Start menu, and to the apps that start at sign-in
#Requires -RunAsAdministrator
$ErrorActionPreference = 'Stop'

$source = Join-Path $PSScriptRoot 'photo-sync.exe'
$dir = Join-Path $env:ProgramFiles 'photo-sync'
$exe = Join-Path $dir 'photo-sync.exe'
$tailscale = '100.64.0.0/10'

if (-not (Test-Path $source)) { throw "photo-sync.exe is not next to this script." }

# Stop a running copy, so its file can be replaced.
Get-Process -Name 'photo-sync' -ErrorAction SilentlyContinue | Stop-Process -Force -PassThru | Wait-Process -Timeout 10

# Remove what the first version, which installed itself per user, left behind.
$oldKey = 'HKCU:\Software\Microsoft\Windows\CurrentVersion'
Remove-ItemProperty -Path "$oldKey\Run" -Name 'photo-sync' -ErrorAction SilentlyContinue
Remove-Item -Path "$oldKey\Uninstall\photo-sync" -ErrorAction SilentlyContinue
$oldDir = Join-Path $env:LOCALAPPDATA 'Programs\photo-sync'
if (Test-Path $oldDir) { Remove-Item -Path $oldDir -Recurse }

New-Item -ItemType Directory -Path $dir -Force | Out-Null
Copy-Item -Path $source -Destination $exe -Force

Get-NetFirewallRule -DisplayName 'photo-sync' -ErrorAction SilentlyContinue | Remove-NetFirewallRule
New-NetFirewallRule -DisplayName 'photo-sync' -Direction Inbound -Action Allow -Program $exe `
    -Protocol TCP -LocalPort 8787 -LocalAddress $tailscale -RemoteAddress $tailscale | Out-Null

$shell = New-Object -ComObject WScript.Shell
foreach ($folder in 'CommonPrograms', 'CommonStartup') {
    $shortcut = $shell.CreateShortcut((Join-Path ([Environment]::GetFolderPath($folder)) 'photo-sync.lnk'))
    $shortcut.TargetPath = $exe
    $shortcut.Save()
}

# Not started from here: it would run as administrator, which it never needs.
Write-Host 'Installed. Now open photo-sync from the Start menu.'
