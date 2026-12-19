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
[Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime] | Out-Null

$manager = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
$session = $null
foreach ($s in @($manager.GetSessions())) {
    if ([string]$s.GetPlaybackInfo().PlaybackStatus -eq 'Playing') { $session = $s; break }
}
if (-not $session) { $session = @($manager.GetSessions())[0] }
$props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
Write-Host ("title: " + $props.Title + " / " + $props.Artist)
$thumb = $props.Thumbnail
if (-not $thumb) { Write-Host "no thumbnail"; exit 1 }

$stream = Await ($thumb.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
Write-Host ("stream type: " + $stream.GetType().FullName + " size=" + $stream.Size)

$in = $stream
try { $in = [Windows.Storage.Streams.IInputStream]$stream; Write-Host "cast to IInputStream ok" } catch { Write-Host ("cast failed: " + $_.Exception.Message) }

$method = $null
foreach ($m in [System.IO.WindowsRuntimeStreamExtensions].GetMethods()) {
    if ($m.Name -eq 'AsStreamForRead' -and $m.GetParameters().Count -eq 1 -and $m.GetParameters()[0].ParameterType.Name -eq 'IInputStream') { $method = $m; break }
}
Write-Host ("found helper: " + ($null -ne $method))
$net = $method.Invoke($null, @($in))
Write-Host ("net stream: " + $net.GetType().FullName + " len=" + $net.Length)
$out = Join-Path $PWD 'docs\cover-probe.png'
$bytes = New-Object byte[] $net.Length
$read = $net.Read($bytes, 0, $bytes.Length)
[System.IO.File]::WriteAllBytes($out, $bytes)
$net.Close()
Write-Host ("saved " + $out + " bytes=" + (Get-Item $out).Length)
