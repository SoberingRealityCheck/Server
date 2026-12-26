#!/usr/bin/env bash
# Build the 1:1 generator as a mod: ./build.sh OUT.jar ATLAS.jar
# Run experiments/chunks3/build.py first. ATLAS.jar is elysium_atlas built from this branch (it has flora/Ground.java):
#   OUT=/tmp/elysium_atlas.jar minecraft/elysium-atlas/build.sh
set -euo pipefail
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
here="$(cd "$(dirname "$0")" && pwd)"; repo="$here/../.."
full() { case "$1" in /*) echo "$1";; *) echo "$PWD/$1";; esac; }  # macOS has no realpath -m
out="$(full "${1:?out.jar}")"; atlas="$(full "${2:?atlas.jar}")"
jdk="${JAVA_HOME:-/opt/jdk25/lib/jvm}/bin"
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
cp_list="${EARTH_CP:-$(cat /opt/mc/compile-client.cp)}:$repo/experiments/chunks3/.build/chunks3.jar:$atlas"
"$jdk/javac" --release 25 -proc:none -nowarn -cp "$cp_list" -d "$work" \
  $(find "$here/src/main/java" "$repo/minecraft/elysium-tiles/java" -name '*.java') \
  "$repo/experiments/teton-1to1/core/src/dev/elysium/teton/"{TectonicDetail,Detail}.java
cp -r "$here/src/main/resources/." "$work/"
mkdir -p "$work/elysium_earth/ground"
cp -r "$here/data/." "$work/elysium_earth/"
cp "$repo"/minecraft/elysium-atlas/ground/*.json "$work/elysium_earth/ground/"
# This folder's own rules win over the atlas's
[ ! -d "$here/ground" ] || cp "$here"/ground/*.json "$work/elysium_earth/ground/"
mkdir -p "$(dirname "$out")"; (cd "$work" && "$jdk/jar" --create --file "$out" .)
echo "built $out"
