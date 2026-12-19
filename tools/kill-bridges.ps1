#requires -Version 5.1
<#
  Kills leftover MusicLink SMTC bridge processes (they normally exit with the game, but a crashed
  or force-killed client leaves them behind). Safe to run at any time.
#>
$needle = 'smtc-' + 'bridge.ps1'
$targets = Get-CimInstance Win32_Process -Filter "Name='powershell.exe'" |
    Where-Object { $_.ProcessId -ne $PID -and $_.CommandLine -like "*-File*" -and $_.CommandLine -like "*$needle*" }
foreach ($target in $targets) {
    try {
        Stop-Process -Id $target.ProcessId -Force -ErrorAction Stop
        Write-Output "killed bridge $($target.ProcessId)"
    } catch {
        Write-Output "could not kill $($target.ProcessId): $($_.Exception.Message)"
    }
}
if (-not $targets) { Write-Output 'no leftover bridges' }
