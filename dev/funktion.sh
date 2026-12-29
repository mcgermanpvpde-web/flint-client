#!/bin/bash
# Prüft, was die Module bewirken: Nachtwelt mit Regen, wenig Leben, Rüstung und Tränken (dev/nbt.mjs), dann Fullbright, Kein Regen, Umschalttasten, Stoppuhr, Menü, HUD-Editor, Speichern.
# Aufruf: MC_DIR=... DATA=... dev/funktion.sh 1.8.9 1.20.1 ...   Vorher muss dev/welt.sh für die Version gelaufen sein.
cd "$(dirname "$0")/.."
T="wait 3500;off danger;off fullbright;off rain;shot nacht;on fullbright;wait 600;shot hell;on rain;wait 1200;shot trocken;on danger;on count;on health;on light;on day;wait 600;shot status;texts"
T="$T;press 341 1;wait 250;press 341 0;wait 500;stat;shot sprint;press 341 1;wait 250;press 341 0;wait 500;stat;on sneak;press 340 1;wait 250;press 340 0;wait 500;stat;press 340 1;wait 250;press 340 0;wait 400;stat"
T="$T;on watch;press 74 1;press 74 0;wait 1300;press 74 1;press 74 0;wait 200;texts;press 344 1;press 344 0;wait 900;shot start;passt;scroll -1;scroll -1;zeige Kompass;wait 500;shot rollen;rechts Koordinaten;klick Farbe 1;klick Biom;klick Größe +;wait 400;shot modul;passt;press 256 1;press 256 0;wait 300;passt"
T="$T;klick Kampf;wait 400;klick CPS;wait 500;shot kampf;press 89 1;press 89 0;press 90 1;press 90 0;wait 300;shot suche-zy;press 259 1;press 259 0;press 259 1;press 259 0;press 70 1;press 70 0;press 80 1;press 80 0;wait 400;klick FPS;wait 500;shot suche"
T="$T;klick HUD;klick Größe +;klick Hintergrund;wait 500;shot hud-reiter;klick Größe -;klick Hintergrund;klick Optionen;klick Farbe 2;klick Zoom-Taste;wait 200;press 86 1;press 86 0;wait 300;klick Zoom-Stärke +;wait 500;shot einst;klick HUD;wait 100;klick Anordnen;wait 400;shot edit;mouse .03 .03;down;mouse .4 .4;wait 200;up;scroll 1;wait 300;shot gezogen;press 344 1;press 344 0;wait 100;press 344 1;press 344 0;wait 500;shot fertig;stat;quit"
for v in "$@"; do
  I="$DATA/instances/$v"; W=$(ls -t "$I/saves" | grep -v '^Test$' | head -1); rm -rf "$I/saves/Test"; cp -r "$I/saves/$W" "$I/saves/Test"; node dev/nbt.mjs "$I/saves/Test" > /dev/null; rm -f "$I/flintdev/flint.properties"
  case $v in 1.20*|1.21*|2*) A="--args=--quickPlaySingleplayer Test"; P="until world 80000";; *) A=""; P="until screen 60000;wait 4500;click .5 .465;wait 1500;click .5 .22;wait 500;click .314 .825;until world 25000";; esac
  node dev/drive.mjs $v "$P;$T" --profile "--jvm=-Xmx2G -XX:+UseG1GC" --secs=115 ${A:+"$A"} > "$MC_DIR/$v.f.txt" 2>&1 &
done; wait
for v in "$@"; do grep -vE 'LOG|shot|distance|nether|chunk|compass|text (cps|keys|speed|clock|session|ram|server|ping|frametime|tps|players|fps) ' "$MC_DIR/$v.f.txt" | cut -c1-330; grep -vE '=-1.0$|size=0$|[.]y=0.0$|=(true|false)$|^#' "$DATA/instances/$v/flintdev/flint.properties" | tr '\n' ' '; echo; done
