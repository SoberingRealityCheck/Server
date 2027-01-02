#!/usr/bin/env bash
# EarthTrial on the 1:1 world with the whole pack: earth.sh FULL (assemble.py's output, made with --create) OUT. Needs what build.sh needs, OUR_JAR,
# Fabric Loader 0.20.1 in /opt/mc/libs, and ../../../experiments/{chunks3,playable} built.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; play="$here/../../../experiments/playable"; w="$(mktemp -d)"
mkdir -p "$w/src" "$w/classes"
sed '1i package dev.elysium.earthtest;' "$here/Trial.java" > "$w/src/Trial.java"; T="${EARTH_TRIAL:-EarthTrial}"; cp "$here/$T.java" "$w/src/"; sed '1i package dev.elysium.earthtest;' "$here/Zoo.java" > "$w/src/Zoo.java"
javac --release 25 -proc:none -nowarn -Xlint:-classfile -d "$w/classes" -cp "$MC_CP:$SABLE:$OUR_JAR:$play/.build/earthtest.jar:$play/.build/elysium_earth.jar:$play/.build/earthgen.jar:$play/../chunks3/.build/chunks3.jar" "$w"/src/*.java
echo '{"schemaVersion":1,"id":"walkers_earthtrial","version":"1","entrypoints":{"main":["dev.elysium.earthtest.'"$T"'"],"preLaunch":["dev.elysium.earthtest.'"$T"'"]}}' > "$w/classes/fabric.mod.json"
(cd "$w/classes" && jar cf "$w/earthtrial.jar" .)
mods=(); for m in "$1"/server/mods/*.jar; do case "$m" in */elysium_walkers.jar|*/fabric-api-*|*/chunks3.jar|*/earthgen.jar|*/elysium_earth.jar|*/earthtest.jar) ;; *) mods+=("$m");; esac; done
python3 "$play/run.py" --out "$2" --mods "${mods[@]}" "$OUR_JAR" "$w/earthtrial.jar" --packs "$1"/server/packs/* --files "$1/server/files" --boots "${BOOTS:-play,reload}" --limit 300 --port 25660
