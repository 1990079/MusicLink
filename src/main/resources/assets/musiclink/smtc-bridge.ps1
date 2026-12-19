#requires -Version 5.1
<#
    MusicLink SMTC bridge.

    Keeps a short-lived PowerShell process alive that:
      * reads every Windows media session (title / artist / album / status / position),
      * writes the result atomically to  <StateDir>\state.json ,
      * executes command files dropped into  <StateDir>\cmd\*.json .

    Command JSON: { "op": "toggle|play|pause|next|prev|seek|volume", "app": "QQMusic.exe", "pos": 42.5, "delta": 1 }
    The file is deleted after it has been processed.

    Two things are intentional here:
      * no console output is used for data (Chinese titles would run through the OEM code page),
      * the process keeps running instead of being restarted per command (process start-up is slow).
#>

param(
    [Parameter(Mandatory = $true)][string]$StateDir,
    [int]$Interval = 300,
    [int]$ParentPid = 0
)

$ErrorActionPreference = 'Stop'
$Interval = [Math]::Max(120, [Math]::Min(2000, $Interval))

$statePath = Join-Path $StateDir 'state.json'
$tmpPath   = Join-Path $StateDir 'state.tmp'
$cmdDir    = Join-Path $StateDir 'cmd'
$stopPath  = Join-Path $StateDir 'stop'
$coverImagePath = Join-Path $StateDir 'cover.img'
$coverImageTmp  = Join-Path $StateDir 'cover.img.tmp'
$coverKeyPath   = Join-Path $StateDir 'cover.key'
$targetPath     = Join-Path $StateDir 'target'
$pidPath   = Join-Path $StateDir 'bridge.pid'

$utf8 = New-Object System.Text.UTF8Encoding($false)

New-Item -ItemType Directory -Force -Path $StateDir, $cmdDir | Out-Null
[System.IO.File]::WriteAllText($pidPath, [string]$PID, $utf8)

Add-Type -AssemblyName System.Runtime.WindowsRuntime | Out-Null
$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
})[0]

function Await($operation, [Type]$resultType, [int]$timeoutMs = -1) {
    $asTask = $asTaskGeneric.MakeGenericMethod($resultType)
    $task = $asTask.Invoke($null, @($operation))
    # -1 waits forever; a positive value lets the poll loop give up on a player that stopped
    # answering instead of freezing the snapshot for every other session.
    if (-not $task.Wait($timeoutMs)) {
        throw ("media session did not answer within " + $timeoutMs + " ms")
    }
    $task.Result
}

[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType = WindowsRuntime] | Out-Null
[Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType = WindowsRuntime] | Out-Null

$asStreamForRead = $null
foreach ($candidate in [System.IO.WindowsRuntimeStreamExtensions].GetMethods()) {
    if ($candidate.Name -eq 'AsStreamForRead' -and $candidate.GetParameters().Count -eq 1 -and
        $candidate.GetParameters()[0].ParameterType.Name -eq 'IInputStream') {
        $asStreamForRead = $candidate
        break
    }
}

# --- master volume -----------------------------------------------------------
# The volume media keys move the endpoint in 2% steps, which is too coarse for
# "one click = one percent", so the bridge talks to Core Audio directly.

$script:volumeReady = $false

function Initialize-Volume {
    if ($script:volumeReady) { return }
    # Interface layout follows mmdeviceapi.h exactly: the CLR walks the vtable in
    # declaration order, so a missing slot silently calls the wrong function.
    Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;

namespace MusicLink
{
    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")]
    public class MMDeviceEnumeratorComObject { }

    [Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IMMDeviceEnumerator
    {
        int EnumAudioEndpoints(int dataFlow, int stateMask, out IntPtr devices);
        int GetDefaultAudioEndpoint(int dataFlow, int role, out IntPtr device);
        int GetDevice([MarshalAs(UnmanagedType.LPWStr)] string id, out IntPtr device);
    }

    [Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IMMDevice
    {
        int Activate(ref Guid iid, int clsCtx, IntPtr activationParams, out IntPtr instance);
    }

    [Guid("5CDF2C82-841E-4546-9722-0CF74078229A"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface IAudioEndpointVolume
    {
        int RegisterControlChangeNotify(IntPtr notify);
        int UnregisterControlChangeNotify(IntPtr notify);
        int GetChannelCount(out int count);
        int SetMasterVolumeLevel(float levelDb, IntPtr context);
        int SetMasterVolumeLevelScalar(float level, IntPtr context);
        int GetMasterVolumeLevel(out float levelDb);
        int GetMasterVolumeLevelScalar(out float level);
    }

    public static class Volume
    {
        private static IAudioEndpointVolume Open()
        {
            var enumerator = (IMMDeviceEnumerator)(new MMDeviceEnumeratorComObject());
            IntPtr devicePointer;
            int hr = enumerator.GetDefaultAudioEndpoint(0, 1, out devicePointer);
            if (hr != 0 || devicePointer == IntPtr.Zero)
            {
                throw new InvalidOperationException("no default audio endpoint (hr=0x" + hr.ToString("X8") + ")");
            }
            var device = (IMMDevice)Marshal.GetObjectForIUnknown(devicePointer);
            Guid iid = typeof(IAudioEndpointVolume).GUID;
            IntPtr volumePointer;
            // CLSCTX_ALL = 23
            hr = device.Activate(ref iid, 23, IntPtr.Zero, out volumePointer);
            if (hr != 0 || volumePointer == IntPtr.Zero)
            {
                throw new InvalidOperationException("IAudioEndpointVolume unavailable (hr=0x" + hr.ToString("X8") + ")");
            }
            return (IAudioEndpointVolume)Marshal.GetObjectForIUnknown(volumePointer);
        }

        /// <summary>Current master volume in percent, or -1 when it cannot be read.</summary>
        public static int Get()
        {
            try
            {
                float level;
                if (Open().GetMasterVolumeLevelScalar(out level) != 0)
                {
                    return -1;
                }
                return (int)Math.Round(level * 100.0);
            }
            catch (Exception)
            {
                return -1;
            }
        }

        /// <summary>
        /// Adds <paramref name="delta"/> percent and returns the level read back.
        ///
        /// <para>Windows regularly reports E_ABORT (0x800703E3) for this call even though it
        /// applied the new level, so the HRESULT is ignored and the result verified by reading
        /// the endpoint again.</para>
        /// </summary>
        public static int Step(int delta)
        {
            int current = Get();
            if (current < 0)
            {
                throw new InvalidOperationException("master volume is not readable");
            }
            int target = Math.Max(0, Math.Min(100, current + delta));
            for (int attempt = 0; attempt < 2; attempt++)
            {
                try
                {
                    Open().SetMasterVolumeLevelScalar(target / 100f, IntPtr.Zero);
                }
                catch (Exception)
                {
                    // E_ABORT: the level is usually applied anyway, the read-back decides.
                }
                int after = Get();
                if (after < 0 || after == target)
                {
                    return after < 0 ? target : after;
                }
            }
            return Get();
        }
    }
}
'@
    $script:volumeReady = $true
}

# Core Audio is read once at startup and then kept in this cache: activating the endpoint on every
# poll costs milliseconds and is pointless when only this script changes the level.
$script:volumeLevel = -1

function Set-MasterVolume([int]$delta) {
    Initialize-Volume
    $script:volumeLevel = [MusicLink.Volume]::Step($delta)
    return $script:volumeLevel
}

function Get-MasterVolume {
    return $script:volumeLevel
}

function Get-SessionManager {
    $operation = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()
    return Await $operation ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
}

function Write-Atomic([string]$path, [string]$text) {
    [System.IO.File]::WriteAllText($tmpPath, $text, $utf8)
    if ([System.IO.File]::Exists($path)) {
        # File.Replace is atomic on NTFS; .NET Framework on this box rejects a null backup name,
        # so hand it a throw-away backup file next to the state file.
        [System.IO.File]::Replace($tmpPath, $path, ($path + '.bak'))
    } else {
        [System.IO.File]::Move($tmpPath, $path)
    }
}

function Write-State([bool]$ok, [string]$errorText, $sessions) {
    $document = [ordered]@{
        ok       = $ok
        ts       = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
        error    = $errorText
        volume   = Get-MasterVolume
        sessions = @($sessions)
    }
    $json = $document | ConvertTo-Json -Depth 6 -Compress
    Write-Atomic $statePath $json
}

function Get-Sessions {
    return @($script:manager.GetSessions())
}

function Get-TargetSession([string]$app) {
    $all = Get-Sessions
    if ($all.Count -eq 0) { return $null }
    if ($app) {
        # The same app can expose several sessions (browser windows): take a playing one first.
        $quiet = $null
        foreach ($candidate in $all) {
            if ([string]$candidate.SourceAppUserModelId -ieq $app) {
                try {
                    if ([string]$candidate.GetPlaybackInfo().PlaybackStatus -eq 'Playing') { return $candidate }
                } catch { }
                if ($null -eq $quiet) { $quiet = $candidate }
            }
        }
        if ($null -ne $quiet) { return $quiet }
    }
    foreach ($candidate in $all) {
        try {
            if ([string]$candidate.GetPlaybackInfo().PlaybackStatus -eq 'Playing') { return $candidate }
        } catch { }
    }
    foreach ($candidate in $all) {
        try {
            if ([string]$candidate.GetPlaybackInfo().PlaybackStatus -eq 'Paused') { return $candidate }
        } catch { }
    }
    return $all[0]
}

function Write-BinaryAtomic([string]$path, [string]$tmp, [byte[]]$bytes) {
    [System.IO.File]::WriteAllBytes($tmp, $bytes)
    if ([System.IO.File]::Exists($path)) {
        Remove-Item -LiteralPath $path -Force
    }
    [System.IO.File]::Move($tmp, $path)
}

function Update-Cover($session, $properties) {
    if ($null -eq $session -or $null -eq $properties) { return }
    try {
        $identity = (@([string]$session.SourceAppUserModelId, [string]$properties.Title,
                       [string]$properties.Artist, [string]$properties.AlbumTitle) -join '|')
        if ($identity -eq $script:coverKey) { return }
        $script:coverKey = $identity

        $thumbnail = $properties.Thumbnail
        if ($null -eq $thumbnail) {
            # no art for this track: drop the marker so the mod falls back to an online cover
            Remove-Item -LiteralPath $coverKeyPath -Force -ErrorAction SilentlyContinue
            Write-Output ("cover none for " + $identity)
            return
        }

        $stream = Await ($thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
        $net = $asStreamForRead.Invoke($null, @($stream))
        $memory = New-Object System.IO.MemoryStream
        $net.CopyTo($memory)
        $bytes = $memory.ToArray()
        $memory.Close()
        $net.Close()

        if ($bytes.Length -gt 0) {
            Write-BinaryAtomic $coverImagePath $coverImageTmp $bytes
            Write-Atomic $coverKeyPath $identity
            Write-Output ("cover {0} bytes for {1}" -f $bytes.Length, $identity)
        }
    } catch {
        Write-Output ("cover failed: " + $_.Exception.Message)
    }
}

function Invoke-CommandFile([System.IO.FileInfo]$file) {
    $raw = [System.IO.File]::ReadAllText($file.FullName, $utf8)
    if ([string]::IsNullOrWhiteSpace($raw)) { return }
    $command = $raw | ConvertFrom-Json
    $op = [string]$command.op
    $app = ''
    if ($null -ne $command.app) { $app = [string]$command.app }

    # Volume is an endpoint property, not a media-session one: handle it before
    # looking for a session so it also works when nothing is playing.
    if ($op -eq 'volume-up' -or $op -eq 'volume-down' -or $op -eq 'volume') {
        $delta = 0
        if ($op -eq 'volume-up') { $delta = 1 }
        elseif ($op -eq 'volume-down') { $delta = -1 }
        elseif ($null -ne $command.delta) { $delta = [int]$command.delta }
        if ($delta -eq 0) {
            Write-Output ("cmd {0} -> nothing to do" -f $op)
            return
        }
        try {
            $percent = Set-MasterVolume $delta
            Write-Output ("cmd {0} -> volume {1}%" -f $op, $percent)
        } catch {
            Write-Output ("cmd {0} -> volume failed: {1}" -f $op, $_.Exception.Message)
        }
        return
    }

    $session = Get-TargetSession $app
    if ($null -eq $session) {
        Write-Output ("cmd {0} -> no media session" -f $op)
        return
    }

    $ok = $false
    switch ($op) {
        'toggle' { $ok = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
        'play'   { $ok = Await ($session.TryPlayAsync()) ([bool]) }
        'pause'  { $ok = Await ($session.TryPauseAsync()) ([bool]) }
        'next'   { $ok = Await ($session.TrySkipNextAsync()) ([bool]) }
        'prev'   { $ok = Await ($session.TrySkipPreviousAsync()) ([bool]) }
        'seek'   {
            $seconds = [double]$command.pos
            $ticks = [long]($seconds * 10000000.0)
            $ok = Await ($session.TryChangePlaybackPositionAsync($ticks)) ([bool])
        }
        default { Write-Output ("cmd {0} -> unknown" -f $op) }
    }
    Write-Output ("cmd {0} app={1} ok={2}" -f $op, $session.SourceAppUserModelId, $ok)
}

$script:manager = $null
$script:coverKey = ''
$consecutiveErrors = 0

# Prime the volume cache once, so the state file reports a real level from the very first poll.
try {
    Initialize-Volume
    $script:volumeLevel = [MusicLink.Volume]::Get()
} catch {
    Write-Output ("volume probe failed: " + $_.Exception.Message)
}

while (-not (Test-Path -LiteralPath $stopPath)) {
    if ($ParentPid -gt 0 -and -not (Get-Process -Id $ParentPid -ErrorAction SilentlyContinue)) {
        # the game went away (crash / force kill): do not leave an orphan bridge behind
        Write-Output "parent process $ParentPid is gone, exiting"
        break
    }
    try {
        if ($null -eq $script:manager) {
            $script:manager = Get-SessionManager
        }

        $files = @(Get-ChildItem -LiteralPath $cmdDir -Filter '*.json' -File -ErrorAction SilentlyContinue | Sort-Object Name)
        foreach ($file in $files) {
            try {
                Invoke-CommandFile $file
            } catch {
                Write-Output ("command failed: " + $_.Exception.Message)
            } finally {
                Remove-Item -LiteralPath $file.FullName -Force -ErrorAction SilentlyContinue
            }
        }

        # Which player the game currently shows (empty = automatic). Used for the cover art.
        $targetApp = ''
        if ([System.IO.File]::Exists($targetPath)) {
            try {
                $targetApp = [System.IO.File]::ReadAllText($targetPath, $utf8).Trim()
            } catch { }
        }

        $list = New-Object System.Collections.ArrayList
        $primary = $null
        $primaryProperties = $null
        $fallback = $null
        $fallbackProperties = $null
        $pinned = $null
        $pinnedProperties = $null
        $pinnedPlaying = $false
        foreach ($session in (Get-Sessions)) {
            try {
                $properties = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties]) 1500
                $info = $session.GetPlaybackInfo()
                $timeline = $session.GetTimelineProperties()
                [void]$list.Add([ordered]@{
                    app    = [string]$session.SourceAppUserModelId
                    title  = [string]$properties.Title
                    artist = [string]$properties.Artist
                    album  = [string]$properties.AlbumTitle
                    status = [string]$info.PlaybackStatus
                    pos    = [Math]::Round($timeline.Position.TotalSeconds, 2)
                    dur    = [Math]::Round($timeline.EndTime.TotalSeconds, 2)
                })
                if ($null -eq $fallback) {
                    $fallback = $session
                    $fallbackProperties = $properties
                }
                if ($null -eq $primary -and [string]$info.PlaybackStatus -eq 'Playing') {
                    $primary = $session
                    $primaryProperties = $properties
                }
                if ($targetApp -and [string]$session.SourceAppUserModelId -ieq $targetApp) {
                    # same rule as the mod: a playing session of the chosen player wins over a quiet one
                    $isPlaying = [string]$info.PlaybackStatus -eq 'Playing'
                    if ($null -eq $pinned -or ($isPlaying -and -not $pinnedPlaying)) {
                        $pinned = $session
                        $pinnedProperties = $properties
                        $pinnedPlaying = $isPlaying
                    }
                }
            } catch {
                # a session can disappear between GetSessions() and the property read
            }
        }
        if ($null -eq $primary) {
            $primary = $fallback
            $primaryProperties = $fallbackProperties
        }
        # The cover must belong to the session the panel is showing: the pinned player when it has
        # a session, otherwise whatever the automatic pick chose.
        if ($null -ne $pinned) {
            Update-Cover $pinned $pinnedProperties
        } else {
            Update-Cover $primary $primaryProperties
        }
        Write-State $true '' $list
        $consecutiveErrors = 0
    } catch {
        $consecutiveErrors++
        Write-Output ("bridge error: " + $_.Exception.Message)
        try { Write-State $false ([string]$_.Exception.Message) @() } catch { }
        if ($consecutiveErrors -ge 20) { break }
        $script:manager = $null
    }

    Start-Sleep -Milliseconds $Interval
}
