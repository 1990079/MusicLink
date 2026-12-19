#requires -Version 5.1
<#
  Sends one SMTC transport command to a media session and prints the result.
  Usage: smtc-cmd.ps1 <action> [appId]
  action: toggle | play | pause | next | prev | seek:<seconds>
#>
$ErrorActionPreference = 'Stop'
$action = $args[0]
$appId = if ($args.Count -ge 2) { $args[1] } else { '' }

Add-Type -AssemblyName System.Runtime.WindowsRuntime | Out-Null
$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
})[0]
function Await($operation, [Type]$resultType) {
    $asTask = $asTaskGeneric.MakeGenericMethod($resultType)
    $task = $asTask.Invoke($null, @($operation))
    $task.Wait(-1) | Out-Null
    $task.Result
}

[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime] | Out-Null
$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])

$sessions = @($manager.GetSessions())
if ($sessions.Count -eq 0) { Write-Output 'no-session'; exit 2 }
$session = $sessions[0]
if ($appId) {
    $match = $sessions | Where-Object { $_.SourceAppUserModelId -eq $appId } | Select-Object -First 1
    if ($match) { $session = $match }
}

$result = $false
switch -Regex ($action) {
    '^toggle$' { $result = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
    '^play$'   { $result = Await ($session.TryPlayAsync()) ([bool]) }
    '^pause$'  { $result = Await ($session.TryPauseAsync()) ([bool]) }
    '^next$'   { $result = Await ($session.TrySkipNextAsync()) ([bool]) }
    '^prev$'   { $result = Await ($session.TrySkipPreviousAsync()) ([bool]) }
    '^seek:(.+)$' {
        $seconds = [double]$Matches[1]
        $ticks = [long]($seconds * 10000000)
        $result = Await ($session.TryChangePlaybackPositionAsync($ticks)) ([bool])
    }
    default { throw "unknown action: $action" }
}
Write-Output ("{0} -> {1} (app={2})" -f $action, $result, $session.SourceAppUserModelId)
