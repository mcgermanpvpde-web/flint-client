#!/bin/bash
# Funktionstest: Titel -> neue Welt -> Module -> Menü per Rechts-Shift. Aufruf: MC_DIR=... dev/welt.sh 1.8.9 1.20.1 ...  (höchstens 3 auf einmal, wegen RAM)
cd "$(dirname "$0")/.."
C="until screen 60000;wait 4500;shot title;click .5 .465;wait 1500;click .685 .825;wait 1500;shot create;click .3126 .925;until world 25000;wait 4000;wait 300;shot start;all;wait 2600;shot hud;stat;texts;press 67 1;wait 900;shot zoom;stat;press 67 0;wait 700;press 344 1;press 344 0;wait 700;shot menu;press 344 1;press 344 0;wait 400;stat;press 256 1;press 256 0;wait 3000;quit"
for v in "$@"; do node dev/drive.mjs $v "$C" --profile "--jvm=-Xmx2G -XX:+UseG1GC" --secs=110 > "$MC_DIR/$v.txt" 2>&1 & done; wait
for v in "$@"; do grep -vE 'authlib|SystemReport|oshi|ealms|status=401|user properties|OpenAL|SignedJWT|authentication' "$MC_DIR/$v.txt" | cut -c1-420; echo; done
