#!/bin/bash
# FPS mit und ohne Mods in derselben Welt an derselben Stelle, immer nur ein Spiel gleichzeitig.  MC_DIR=... DATA=... dev/fps.sh 26.4.1 [mit|ohne]
# Vorher muss dev/welt.sh für die Version gelaufen sein. Beide Läufe bekommen dieselben Grafikeinstellungen.
cd "$(dirname "$0")/.."; v=$1; I="$DATA/instances/$v"; G="$MC_DIR/test/$v"; W=$(ls -t "$I/saves" | grep -v '^Test$' | head -1); mkdir -p "$G/saves"
[ "$2" = ohne ] && { D=$G; P=--game=$G; id=$(cat "$I/flint-version.txt"); # derselbe Loader ohne Mods, sonst fehlen dem Test die Klassennamen
  cp "$I/options.txt" "$G/options.txt"; } || { D=$I; P=--profile; id=$v; }
rm -rf "$D/saves/Test"; cp -r "$I/saves/$W" "$D/saves/Test"; node dev/nbt.mjs "$D/saves/Test" tag > /dev/null; rm -f "$D/flintdev/flint.properties"
case $v in 1.20*|1.21*|2*) A="--args=--quickPlaySingleplayer Test"; O="until world 80000";; *) O="until screen 60000;wait 4500;click .5 .465;wait 1500;click .5 .22;wait 500;click .314 .825;until world 25000";; esac
node dev/drive.mjs $id "$O;wait 14000;nichts;fps;wait 6000;stat;standard;wait 500;fps;wait 6000;stat;shot ende;quit" $P "--jvm=-Xmx4G -XX:+UseG1GC" --voll --secs=115 ${A:+"$A"} | grep -E "[|] (stat|ZEIT)" | sed -E "s/ err=.*//; s/^/$2 /"
