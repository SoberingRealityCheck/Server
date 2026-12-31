#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_update.jar (both sides). Plain javac; the built jar is checked in.
# Needs Java 25 and MC_CP: a classpath holding the 26.2 client classes, fabric-loader and Fabric API.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="${OUT:-$here/../overrides/mods/elysium_update.jar}"
: "${MC_CP:?set MC_CP (see the top of this file)}"
rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar --create --file "$out" --date 2026-01-01T00:00:00Z .)
echo "wrote $out"
