#!/usr/bin/env bash
# EarthRoute on the 1:1 world with the whole pack: earth.sh PACK OUT, PACK being a folder with server/mods and server/packs (assemble.py's output). Needs what
# build.sh needs, MAIN=EarthVoyage for the airship (then simulated.jar in SABLE), OUR_JAR (this mod), Fabric Loader 0.20.1 in /opt/mc/libs, and ../../../experiments/{chunks3,playable} built. Our own mods come from the repository.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; mc="$here/../.."; play="$mc/../experiments/playable"; w="$(mktemp -d)"
mkdir -p "$w/src" "$w/classes" "$w/mods"
sed '1i package dev.elysium.earthtest;' "$mc/elysium-walkers/test/Trial.java" > "$w/src/Trial.java"; main="${MAIN:-EarthRoute}"; cp "$here/$main.java" "$w/src/"
[ "$main" != EarthVoyage ] || sed '1i package dev.elysium.earthtest;' "$here/Voyage.java" > "$w/src/Voyage.java"
[ "$main" != EarthWoods ] || cp "$here/Woods.java" "$w/src/"
walkers="$mc/create-mods/elysium_walkers.jar"
javac --release 25 -proc:none -nowarn -Xlint:-classfile -d "$w/classes" -cp "$MC_CP:$SABLE:${AERO:-}:$walkers:$OUR_JAR:$play/.build/earthtest.jar:$play/.build/elysium_earth.jar:$play/.build/earthgen.jar:$play/../chunks3/.build/chunks3.jar" "$w"/src/*.java
echo '{"schemaVersion":1,"id":"routes_earthtrial","version":"1","entrypoints":{"main":["dev.elysium.earthtest.'$main'"],"preLaunch":["dev.elysium.earthtest.'$main'"]}}' > "$w/classes/fabric.mod.json"
(cd "$w/classes" && jar cf "$w/mods/earthroute.jar" .)
for m in "$1"/server/mods/*.jar; do case "$m" in */fabric-api-*|*/chunks3.jar|*/earthgen.jar|*/elysium_earth.jar|*/earthtest.jar) ;; *) cp "$m" "$w/mods/";; esac; done
for m in "$mc"/server-overrides/mods/*.jar "$mc"/overrides/mods/*.jar "$mc"/create-mods/*.jar; do case "$m" in *dh-emissive*) ;; *) cp "$m" "$w/mods/";; esac; done  # Distant Horizons is not in the 1:1 pack
cp "$OUR_JAR" "$w/mods/elysium_routes.jar"
files=(); [ -d "$1/server/files" ] && files=(--files "$1/server/files")
python3 "$play/run.py" --out "$2" --mods "$w"/mods/*.jar --packs "$1"/server/packs/* "${files[@]}" --boots "${BOOTS:-play,reload}" --limit 300 --port 25660
