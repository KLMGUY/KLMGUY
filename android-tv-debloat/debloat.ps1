# Android TV box debloater for Windows (no root). Usage (PowerShell):
#   .\debloat.ps1 <box-ip>            remove apps listed in bloat-list.txt
#   .\debloat.ps1 <box-ip> restore    put back everything this script removed
param([Parameter(Mandatory=$true)][string]$Ip, [string]$Mode = "debloat")
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { Write-Host "adb not found. Install Android Platform Tools and add it to PATH."; exit 1 }

$dev = "$($Ip):5555"
adb connect $dev | Out-Null
Write-Host "Connecting to $Ip ... accept the 'Allow USB debugging' prompt on the TV if shown."
adb -s $dev wait-for-device

if ($Mode -eq "restore") {
  if (-not (Test-Path removed.txt)) { Write-Host "Nothing to restore."; exit 0 }
  Get-Content removed.txt | Where-Object { $_ } | ForEach-Object {
    Write-Host "Restoring $_"; adb -s $dev shell cmd package install-existing $_
  }
  Write-Host "Done. Reboot the box: adb -s $dev reboot"; exit 0
}

$installed = (adb -s $dev shell pm list packages) -replace '^package:', '' | ForEach-Object { $_.Trim() }
$installed | Sort-Object | Set-Content ("packages-backup-{0}.txt" -f (Get-Date -Format yyyyMMdd-HHmmss))

$targets = Get-Content bloat-list.txt | ForEach-Object { ($_ -split '#')[0].Trim() } |
  Where-Object { $_ -and ($installed -contains $_) }

if (-not $targets) { Write-Host "No listed bloat found on this box."; exit 0 }
Write-Host "`nFound $($targets.Count) removable packages:"; $targets | ForEach-Object { Write-Host "  $_" }
if ((Read-Host "`nRemove these? [y/N]") -notmatch '^[Yy]$') { Write-Host "Cancelled."; exit 0 }

foreach ($p in $targets) {
  $out = (adb -s $dev shell pm uninstall -k --user 0 $p 2>&1 | Out-String).Trim()
  if ($out -like "Success*") { Write-Host "Removed  $p"; Add-Content removed.txt $p }
  else { Write-Host "Skipped  $p ($out)" }
}
Write-Host "`nDone. Reboot the box: adb -s $dev reboot"
Write-Host "Undo anytime with: .\debloat.ps1 $Ip restore"
