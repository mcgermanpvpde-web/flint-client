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
function Groß($b, $ho) { [W]::MoveWindow($script:h, 60, 40, $b, $ho, $true) | Out-Null; Start-Sleep -Milliseconds 1500 }
function Hin($n) { $e = Finde $n; if ($e) { $p = $null; if ($e.TryGetCurrentPattern([System.Windows.Automation.ScrollItemPattern]::Pattern, [ref]$p)) { $p.ScrollIntoView() } else { $e.SetFocus() } }; Start-Sleep -Milliseconds 900 }
function Rolle($proz) { foreach ($e in $script:f.FindAll($S::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) { $p = $null; if ($e.TryGetCurrentPattern([System.Windows.Automation.ScrollPattern]::Pattern, [ref]$p) -and $p.Current.VerticallyScrollable -and -not $e.Current.IsOffscreen) { $p.SetScrollPercent(-1, $proz); break } }; Start-Sleep -Milliseconds 900 }
function Knöpfe { foreach ($e in $script:f.FindAll($S::Descendants, (New-Object System.Windows.Automation.PropertyCondition($A::ControlTypeProperty, [System.Windows.Automation.ControlType]::Button)))) { if (-not $e.Current.IsOffscreen) { Write-Host -NoNewline "[$($e.Current.Name)] " } }; Write-Host '' }
function Ordner($wo) { Write-Host "$wo $(@(Get-ChildItem "$D/instances" -Directory | ForEach-Object { "$($_.Name):" + (@(Get-ChildItem "$($_.FullName)/mods" -ErrorAction Ignore).Name -join ',') }) -join ' | ')" }
[System.Windows.Forms.Cursor]::Position = New-Object Drawing.Point(1700, 1000)
Klick 'Alles klar'; 
function Taste($n) { foreach ($e in $script:f.FindAll($S::Descendants, (New-Object System.Windows.Automation.PropertyCondition($A::NameProperty, $n)))) { if ($e.Current.ControlType -eq [System.Windows.Automation.ControlType]::Button -and -not $e.Current.IsOffscreen) { $e.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke(); Write-Host "taste $n"; Start-Sleep 2; return } }; Write-Host "KEINE TASTE $n" }
Wähle Profile; Knöpfe; Taste Alt; Knöpfe; Foto p0
Wähle Welten; Foto p2; Knöpfe
foreach ($e in $f.FindAll($S::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) { if ($e.Current.Name -match '^Testwelt' -and $e.Current.ControlType -eq [System.Windows.Automation.ControlType]::Button) { Write-Host "Kachel $($e.Current.Name)"; $letzte = $e } }
if ($letzte) { $letzte.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke(); Start-Sleep 2; Foto p3; Klick 'Zurückholen'; Start-Sleep 3; Foto p4 }
foreach ($x in Get-ChildItem "$D/instances/alt/saves" -Directory) { Write-Host "WELT $($x.Name) = $(Get-Content "$($x.FullName)/level.dat")" }
function AusCode { if (Finde 'Zurück zu allen Profilen') { Taste 'Zurück zu allen Profilen' }; if (-not (Finde Erstellen)) { Wähle Start; Wähle Profile; Knöpfe }; Klick Erstellen; Start-Sleep 1; Klick 'Aus einem Code'; Start-Sleep 2 }
function Sichtbar($n) { foreach ($e in $script:f.FindAll($S::Descendants, (New-Object System.Windows.Automation.PropertyCondition($A::NameProperty, $n)))) { if (-not $e.Current.IsOffscreen -and $e.Current.IsEnabled) { return $e } } }
function Meldung { foreach ($e in $script:f.FindAll($S::Descendants, [System.Windows.Automation.Condition]::TrueCondition)) { if ($e.Current.Name -match 'Lade |Suche |Installiere |bgebrochen|Code|Mods' -and $e.Current.Name.Length -lt 260) { Write-Host "  TEXT $($e.Current.Name)" } } }
Set-Clipboard 'FLINT1-Fci9DkAwFIbhW2nOLIKxWxeJAZtFRFo_cRItqbKIe9dve973JUdSUHc4UbOmRNCDztMiS3Pkjiy18TwhVyRggODCePG8YExxBH8vkWfkqvcLttE9WalUcxhTV7Llba7YKhq-Hw'
AusCode; Foto c1; Meldung; Klick 'Profil erstellen'; Start-Sleep 5; Foto c2; Ordner 'vor Abbruch'; Meldung
$x = Sichtbar 'Abbrechen'; if ($x) { $x.GetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern).Invoke(); Write-Host 'abgebrochen' } else { Write-Host 'KEIN ABBRECHEN'; Knöpfe }
Start-Sleep 5; Foto c3; Meldung; Ordner 'nach Abbruch'
if (Sichtbar 'Profil erstellen') { Klick 'Profil erstellen' } else { AusCode; Klick 'Profil erstellen' }
for ($i = 0; $i -lt 90; $i++) { Start-Sleep 2; if (Sichtbar 'Profil teilen') { break } }; Write-Host "fertig nach $($i * 2) s"; Start-Sleep 2; Foto c4; Meldung; Ordner 'fertig'; Knöpfe
Set-Clipboard 'leer'; Taste 'Profil teilen'; Start-Sleep 2; Foto c5; Meldung; $neu = Get-Clipboard; Write-Host "CODE $neu"
