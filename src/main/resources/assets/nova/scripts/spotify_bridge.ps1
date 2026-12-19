param(
    [string]$Action = "serve",
    [long]$PositionMs = 0
)

$ErrorActionPreference = "Stop"
try { [Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false) } catch {}
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime]

$asTaskGeneric = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
})[0]

function Await($WinRtTask, $ResultType) {
    $asTask = $asTaskGeneric.MakeGenericMethod($ResultType)
    $netTask = $asTask.Invoke($null, @($WinRtTask))
    $netTask.Wait(-1) | Out-Null
    $netTask.Result
}

function Get-Manager {
    return Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
}

function Get-SpotifySession($mgr) {
    foreach ($candidate in @($mgr.GetSessions())) {
        if ($candidate.SourceAppUserModelId -match 'Spotify') {
            return $candidate
        }
    }
    return $null
}

function Handle-Command([string]$cmd) {
    try {
        if ($null -eq $cmd) { return $null }
        $text = $cmd.Trim()
        if ($text.Length -eq 0) { return $null }
        $parts = $text -split '\s+', 2
        $verb = $parts[0].ToLowerInvariant()
        if ($verb -eq 'quit') { return '__QUIT__' }

        $mgr = Get-Manager
        $session = Get-SpotifySession $mgr

        if ($verb -eq 'connect') {
            $launching = $false
            if ($null -eq $session) {
                try { Start-Process 'spotify:' } catch {}
                Start-Sleep -Milliseconds 700
                $launching = $true
            }
            return (@{ ok = $true; hasSession = ($null -ne $session); launching = $launching } | ConvertTo-Json -Compress -Depth 4)
        }

        if ($null -eq $session) {
            return (@{ ok = $true; hasSession = $false } | ConvertTo-Json -Compress -Depth 4)
        }

        if ($verb -ne 'state') {
            $result = $false
            switch ($verb) {
                'toggle' { $result = Await ($session.TryTogglePlayPauseAsync()) ([bool]) }
                'play'   { $result = Await ($session.TryPlayAsync()) ([bool]) }
                'pause'  { $result = Await ($session.TryPauseAsync()) ([bool]) }
                'next'   { $result = Await ($session.TrySkipNextAsync()) ([bool]) }
                'prev'   { $result = Await ($session.TrySkipPreviousAsync()) ([bool]) }
                'seek'   {
                    $ms = [int64]0
                    if ($parts.Count -gt 1) {
                        $parsed = [int64]0
                        if ([int64]::TryParse($parts[1], [ref]$parsed)) { $ms = $parsed }
                    }
                    $result = Await ($session.TryChangePlaybackPositionAsync([int64]$ms)) ([bool])
                }
            }
            return (@{ ok = [bool]$result; hasSession = $true; action = $verb } | ConvertTo-Json -Compress -Depth 4)
        }

        $props = Await ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
        $info = $session.GetPlaybackInfo()
        $tl = $session.GetTimelineProperties()
        $posMs = [int64]$tl.Position.TotalMilliseconds
        $durMs = [int64]$tl.EndTime.TotalMilliseconds
        if ($durMs -lt $posMs) { $durMs = $posMs }

        return (@{
            ok = $true
            hasSession = $true
            app = $session.SourceAppUserModelId
            status = $info.PlaybackStatus.ToString()
            title = [string]$props.Title
            artist = [string]$props.Artist
            album = [string]$props.AlbumTitle
            positionMs = $posMs
            durationMs = $durMs
        } | ConvertTo-Json -Compress -Depth 4)
    } catch {
        return (@{ ok = $false; hasSession = $false; error = $_.Exception.Message } | ConvertTo-Json -Compress -Depth 4)
    }
}

if ($Action -eq 'serve') {
    [Console]::Out.WriteLine('{"ok":true,"ready":true}')
    [Console]::Out.Flush()
    while ($true) {
        $line = [Console]::In.ReadLine()
        if ($null -eq $line) { break }
        $resp = Handle-Command $line
        if ($resp -eq '__QUIT__') { break }
        if ($null -ne $resp) {
            [Console]::Out.WriteLine($resp)
            [Console]::Out.Flush()
        }
    }
} else {
    $cmd = $Action
    if ($Action -eq 'seek') { $cmd = "seek $PositionMs" }
    $resp = Handle-Command $cmd
    if ($null -ne $resp -and $resp -ne '__QUIT__') {
        [Console]::Out.WriteLine($resp)
        [Console]::Out.Flush()
    }
}
