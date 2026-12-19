param(
  [Parameter(Mandatory=$true)][string]$Action,
  [long]$Hwnd = 0,
  [int]$X = 0,
  [int]$Y = 0,
  [string]$Out = ""
)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing
Add-Type @"
using System;
using System.Text;
using System.Runtime.InteropServices;
public class NovaAuto {
  public delegate bool EnumProc(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr l);
  [DllImport("user32.dll")] public static extern bool EnumChildWindows(IntPtr p, EnumProc cb, IntPtr l);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetClassName(IntPtr h, StringBuilder sb, int n);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder sb, int n);
  [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr h);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr h, ref POINT p);
  [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint msg, IntPtr w, IntPtr l);
  [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr hdc, uint flags);
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
  [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X, Y; }

  public static long FindMain() {
    long found = 0;
    EnumWindows((h, l) => {
      var c = new StringBuilder(128); GetClassName(h, c, 128);
      if (c.ToString() != "MCLWindow") return true;
      uint pid; GetWindowThreadProcessId(h, out pid);
      string pname = "";
      try { pname = System.Diagnostics.Process.GetProcessById((int)pid).ProcessName; } catch { }
      if (!pname.Equals("Minecraft", StringComparison.OrdinalIgnoreCase) && !pname.Equals("MinecraftLauncher", StringComparison.OrdinalIgnoreCase)) return true;
      // prefer the visible (or minimized) main launcher window; skip hidden helper windows
      if (found == 0 || IsWindowVisible(h)) found = h.ToInt64();
      return true;
    }, IntPtr.Zero);
    return found;
  }

  public static long FindRender(long root) {
    long found = 0;
    EnumChildWindows(new IntPtr(root), (h, l) => {
      var c = new StringBuilder(128); GetClassName(h, c, 128);
      if (c.ToString() == "Chrome_RenderWidgetHostHWND") { found = h.ToInt64(); return false; }
      return true;
    }, IntPtr.Zero);
    return found;
  }
}
"@
[void][NovaAuto]::SetProcessDPIAware()

function Resolve-Hwnd([long]$h) {
  if ($h -ne 0) { return $h }
  return [NovaAuto]::FindMain()
}

switch ($Action) {
  "find" {
    Write-Output ("HWND=" + [NovaAuto]::FindMain())
  }
  "prepare" {
    $h = Resolve-Hwnd $Hwnd
    if ($h -eq 0) { Write-Output "PREPARE=none"; break }
    $ptr = [IntPtr]$h
    if ([NovaAuto]::IsIconic($ptr)) {
      # SW_SHOWNOACTIVATE: restore the launcher without stealing focus from the game
      [void][NovaAuto]::ShowWindow($ptr, 4)
      Start-Sleep -Milliseconds 450
    }
    $rw = [NovaAuto]::FindRender($h)
    if ($rw -eq 0) { Write-Output ("PREPARE=no-render HWND=" + $h); break }
    $cr = New-Object 'NovaAuto+RECT'
    [void][NovaAuto]::GetClientRect([IntPtr]$rw, [ref]$cr)
    Write-Output ("PREPARE=ok HWND=" + $h + " W=" + $cr.Right + " H=" + $cr.Bottom)
  }
  "shot" {
    $h = Resolve-Hwnd $Hwnd
    if ($h -eq 0) { Write-Output "SHOT=none"; break }
    $rw = [NovaAuto]::FindRender($h)
    if ($rw -eq 0) { Write-Output "SHOT=no-render"; break }
    $wr = New-Object 'NovaAuto+RECT'
    [void][NovaAuto]::GetWindowRect([IntPtr]$h, [ref]$wr)
    $pt = New-Object 'NovaAuto+POINT'
    $pt.X = 0; $pt.Y = 0
    [void][NovaAuto]::ClientToScreen([IntPtr]$rw, [ref]$pt)
    $ox = $pt.X - $wr.Left; $oy = $pt.Y - $wr.Top
    $w = $wr.Right - $wr.Left; $ht = $wr.Bottom - $wr.Top
    if ($w -le 0 -or $ht -le 0) { Write-Output "SHOT=none"; break }
    $bmp = New-Object System.Drawing.Bitmap $w, $ht
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $hdc = $g.GetHdc()
    $ok = [NovaAuto]::PrintWindow([IntPtr]$h, $hdc, 2)
    $g.ReleaseHdc($hdc)
    $g.Dispose()
    try { $bmp.Save($Out, [System.Drawing.Imaging.ImageFormat]::Png) } catch { }
    $bmp.Dispose()
    Write-Output ("SHOT=ok OFFSET=" + $ox + "," + $oy + " SIZE=" + $w + "x" + $ht + " ICONIC=" + [NovaAuto]::IsIconic([IntPtr]$h) + " OK=" + $ok)
  }
  "click" {
    $h = Resolve-Hwnd $Hwnd
    if ($h -eq 0) { Write-Output "CLICK=no-window"; break }
    $rw = [NovaAuto]::FindRender($h)
    if ($rw -eq 0) { Write-Output "CLICK=no-render"; break }
    $lp = [IntPtr](($Y -shl 16) -bor ($X -band 0xFFFF))
    [void][NovaAuto]::PostMessage([IntPtr]$rw, 0x0200, [IntPtr]0, $lp)
    Start-Sleep -Milliseconds 70
    [void][NovaAuto]::PostMessage([IntPtr]$rw, 0x0201, [IntPtr]1, $lp)
    Start-Sleep -Milliseconds 85
    [void][NovaAuto]::PostMessage([IntPtr]$rw, 0x0202, [IntPtr]0, $lp)
    Write-Output ("CLICK=ok X=" + $X + " Y=" + $Y)
  }
  default {
    Write-Output ("UNKNOWN_ACTION=" + $Action)
  }
}
