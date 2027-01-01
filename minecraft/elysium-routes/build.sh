#!/usr/bin/env bash
# Compile the mod into ../create-mods/elysium_routes.jar (both sides: it adds a block). Plain javac; the built jar is checked in.
# Needs Java 25, MC_CP (a classpath holding the 26.2 client, Fabric loader and Fabric API), SABLE (sable.jar, from META-INF/jars of the
# Create Aeronautics port's jar), AERO (that jar, its simulated.jar and Create Fly, joined by colons) and CHUNKS3 (the engine's jar, from experiments/chunks3/build.py; optional at run time).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
aero="${AERO:?set AERO}"
out="${OUT:-$here/../create-mods/elysium_routes.jar}"
work="$here/.build"
: "${MC_CP:?set MC_CP}" "${SABLE:?set SABLE}" "${CHUNKS3:?set CHUNKS3}"
walkers="${WALKERS:-$here/../create-mods/elysium_walkers.jar}"
map="${MAP:-$here/../overrides/mods/elysium_map.jar}"
rm -rf "$work"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$aero:$SABLE:$walkers:$map:$CHUNKS3" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
