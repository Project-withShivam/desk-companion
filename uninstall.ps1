# Removes Puffy from this PC. It asks before each step.
$ErrorActionPreference = 'Stop'
function Ask($q) { return (Read-Host "$q (y/n)") -match '^\s*y' }

Write-Host "Puffy uninstall" -ForegroundColor Magenta
Write-Host "If you installed the Claude Code hooks, open Puffy and press 'Remove hooks' FIRST."
if (-not (Ask "Continue?")) { return }

$dirs = 'Puffy', 'ORBIT' | ForEach-Object { Join-Path $env:LOCALAPPDATA "Programs\$_" } | Where-Object { Test-Path (Join-Path $_ 'Orbit.exe') }
Get-Process Orbit -ErrorAction SilentlyContinue | Where-Object { $dirs -contains (Split-Path $_.Path) } | Stop-Process
Start-Sleep -Seconds 1
foreach ($d in $dirs) { Remove-Item $d -Recurse -Force; Write-Host "Removed $d" }
Remove-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Run' -Name ORBIT -ErrorAction SilentlyContinue
Remove-Item (Join-Path ([Environment]::GetFolderPath('Programs')) 'Puffy.lnk') -ErrorAction SilentlyContinue

if (Ask "Remove Puffy's firewall rules? (needs administrator)") {
    $cmd = "Get-NetFirewallRule -DisplayName 'Puffy connection','Puffy discovery' -ErrorAction SilentlyContinue | Remove-NetFirewallRule"
    try { Start-Process powershell.exe -Verb RunAs -Wait -WindowStyle Hidden -ArgumentList "-NoProfile -Command $cmd" } catch { Write-Host "Not removed." }
}
$data = Join-Path $env:APPDATA 'ORBIT'
if ((Test-Path $data) -and (Ask "Also delete paired phones, deck keys and settings?")) { Remove-Item $data -Recurse -Force }
Write-Host "Done. On the phone, uninstall the Puffy app." -ForegroundColor Green
