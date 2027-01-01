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
Foto start; Wähle Garderobe; Foto garderobe; Wähle Galaxie; Wähle 'Phönix'; Foto hinten; Wähle Fuchs; Foto fuchs
$t = $f.FindAll($S::Descendants, (New-Object System.Windows.Automation.PropertyCondition($A::ControlTypeProperty, [System.Windows.Automation.ControlType]::Pane)))
foreach ($x in $t) { $p = $null; if ($x.TryGetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern, [ref]$p) -and $p.Current.VerticallyScrollable) { $p.SetScrollPercent(-1, 55); Start-Sleep 1; Foto mitte; $p.SetScrollPercent(-1, 100); Start-Sleep 1; Foto unten; $p.SetScrollPercent(-1, 0) } }
Wähle 'umhang: Alle mit Flint'; Wähle 'haustier: Freunde'
function Schreibe($t) { $e = Finde 'Name des Freundes'; $p = $null; if ($e -and $e.TryGetCurrentPattern([System.Windows.Automation.ValuePattern]::Pattern, [ref]$p)) { $p.SetValue($t) }; Wähle 'Hinzufügen' }
Schreibe 'x'; Schreibe 'Otto_12'; Schreibe 'otto_12'; Schreibe 'Lena'
foreach ($x in $t) { $p = $null; if ($x.TryGetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern, [ref]$p) -and $p.Current.VerticallyScrollable) { $p.SetScrollPercent(-1, 45); Start-Sleep 1; Foto wer; $p.SetScrollPercent(-1, 100); Start-Sleep 1; Foto freunde } }
[W]::MoveWindow($h, 60, 40, 1040, 640, $true) | Out-Null; Start-Sleep 3; Foto klein
