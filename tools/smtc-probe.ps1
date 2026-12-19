#requires -Version 5.1
<#
  Quick probe for the Windows Global System Media Transport Controls (SMTC) API.
  Prints one JSON document describing every media session Windows currently knows about.
#>
$ErrorActionPreference = 'Stop'
$out = if ($args.Count -ge 1) { $args[0] } else { Join-Path $env:TEMP 'smtc-probe.json' }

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
$requested = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()
$manager = Await $requested ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])

$list = New-Object System.Collections.ArrayList

foreach ($session in $manager.GetSessions()) {
    try {
        $props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
        $info = $session.GetPlaybackInfo()
        $timeline = $session.GetTimelineProperties()
        $entry = [ordered]@{
            app      = [string]$session.SourceAppUserModelId
            title    = [string]$props.Title
            artist   = [string]$props.Artist
            album    = [string]$props.AlbumTitle
            status   = [string]$info.PlaybackStatus
            position = [math]::Round($timeline.Position.TotalSeconds, 2)
            duration = [math]::Round($timeline.EndTime.TotalSeconds, 2)
            track    = [int]$props.TrackNumber
        }
        [void]$list.Add($entry)
    } catch {
        [void]$list.Add([ordered]@{ app = [string]$session.SourceAppUserModelId; error = [string]$_.Exception.Message })
    }
}

$doc = [ordered]@{ ok = $true; count = $list.Count; sessions = $list }
$json = $doc | ConvertTo-Json -Depth 6 -Compress
[System.IO.File]::WriteAllText($out, $json, (New-Object System.Text.UTF8Encoding($false)))
Write-Output $out
