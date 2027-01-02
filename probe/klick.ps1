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
$en = Test-Path "$D/en"
$L = if ($en) { @('Wardrobe','Options','Random','Save outfit','Crown','Home','Straw hat') } else { @('Garderobe','Optionen','Zufall','Outfit merken','Krone','Start','Strohhut') }
$v = if ($en) { 'en-' } else { 'de-' }
function Rolle($p) { foreach ($e in $script:f.FindAll($S::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) { $x = $null; if ($e.TryGetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern, [ref]$x) -and $x.Current.VerticallyScrollable) { $x.SetScrollPercent(-1, $p) } }; Start-Sleep 1 }
Foto "${v}start"
Wähle $L[0]; Wähle $L[4]; Wähle $L[3]; Foto "${v}garderobe1"; Wähle $L[2]; Wähle $L[3]; Rolle 45; Foto "${v}garderobe2"; Rolle 100; Foto "${v}garderobe3"
Wähle $L[1]; Foto "${v}optionen1"; Rolle 60; Foto "${v}optionen2"; Rolle 100; Foto "${v}optionen3"
foreach ($e in $script:f.FindAll($S::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) { if ($e.Current.Name -match '[äöüß]') { Write-Host "deutsch: $($e.Current.Name)" } }
