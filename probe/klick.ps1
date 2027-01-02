param($D)
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes, System.Drawing, System.Windows.Forms
Add-Type 'using System; using System.Runtime.InteropServices; public class W { [DllImport("user32.dll")] public static extern bool MoveWindow(IntPtr h,int x,int y,int w,int b,bool r); [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h); [DllImport("user32.dll")] public static extern bool SetProcessDPIAware(); }'
[W]::SetProcessDPIAware() | Out-Null
try { Set-DisplayResolution -Width 1920 -Height 1080 -Force } catch { Write-Host $_ }
$A = [System.Windows.Automation.AutomationElement]; $S = [System.Windows.Automation.TreeScope]
function Finde($name, $n = 0) { $r = $script:f.FindAll($S::Descendants, (New-Object System.Windows.Automation.PropertyCondition($A::NameProperty, $name))); if ($r.Count -le $n) { Write-Host "FEHLT: $name ($($r.Count))"; return $null }; $r[$n] }
function Wähle($name, $n = 0) { $e = Finde $name $n; if ($e) { $p = $null; if ($e.TryGetCurrentPattern([System.Windows.Automation.SelectionItemPattern]::Pattern, [ref]$p)) { $p.Select() } elseif ($e.TryGetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern, [ref]$p)) { $p.Invoke() } }; Start-Sleep -Milliseconds 2500 }
function Foto($n) { $r = $script:f.Current.BoundingRectangle; $b = New-Object Drawing.Bitmap([int]$r.Width, [int]$r.Height); $g = [Drawing.Graphics]::FromImage($b); $g.CopyFromScreen([int]$r.X, [int]$r.Y, 0, 0, $b.Size); $b.Save("$PWD/bilder/$n.png"); Write-Host "$n $r" }
for ($i = 0; $i -lt 60; $i++) { $w = Get-Process FlintClient -ErrorAction Ignore | Where-Object MainWindowHandle -ne 0; if ($w) { break }; Start-Sleep 1 }
$h = $w.MainWindowHandle; $f = $A::FromHandle($h); [W]::MoveWindow($h, 60, 40, 1240, 780, $true) | Out-Null; [W]::SetForegroundWindow($h) | Out-Null
for ($i = 0; $i -lt 90 -and -not (Test-Path "$D/texturen/steve.png"); $i++) { Start-Sleep 1 }; Start-Sleep 12
function Text($re) { foreach ($e in $script:f.FindAll($S::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) { if ($e.Current.Name -match $re) { return $e.Current.Name } } }
function Warte($re, $sek) { $u = [Diagnostics.Stopwatch]::StartNew(); while ($u.Elapsed.TotalSeconds -lt $sek) { $x = Text $re; if ($x) { Write-Host ("{0:0.0}s: {1}" -f $u.Elapsed.TotalSeconds, $x); return $true }; Start-Sleep -Milliseconds 150 }; Write-Host "NICHT GEKOMMEN: $re"; Foto "fehlt"; return $false }
function Klick($n) { $e = Finde $n; if ($e) { $e.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke(); Write-Host "klick $n" } }
function Java($wo) { $j = @(Get-CimInstance Win32_Process -Filter "Name='javaw.exe' or Name='java.exe'" | Where-Object CommandLine -match 'flint|installClient'); Write-Host "$wo java: $($j.Count) inst=$(Test-Path "$D/instances/*/flint-version.txt")" }
Write-Host "NRC: $((Get-ChildItem "$D/instances/alt/mods").Name -join ' ')"
Foto 0-vorher
Klick Installieren; Warte '^Abbrechen$' 5; Start-Sleep -Milliseconds 700; Foto 1-laedt; Klick Abbrechen; Warte '^Abgebrochen' 15; Start-Sleep 1; Foto 2-abgebrochen; Java nach1
Klick Installieren; Warte 'Lade Spieldateien' 120; Foto 3-spieldateien; Klick Abbrechen; Warte '^Abgebrochen' 15; Java nach2; Start-Sleep 1
Klick Spielen; Warte 'startet' 240; Java startet; Start-Sleep -Milliseconds 300; Foto 4-startet; Klick Abbrechen; Warte '^Abgebrochen' 15; Java nach3; Start-Sleep 4; Foto 5-ende; Java nach4
Get-ChildItem "$D/instances/*/logs/*.log" -ErrorAction Ignore | ForEach-Object { Write-Host "$($_.Name) Schluessel: $((Get-Content $_ -Raw) -match 'spiel1')" }
[W]::MoveWindow($h, 60, 40, 1040, 640, $true) | Out-Null; Klick Spielen; Warte 'startet' 120; Foto 6-klein; Klick Abbrechen; Warte '^Abgebrochen' 15; Java ende
