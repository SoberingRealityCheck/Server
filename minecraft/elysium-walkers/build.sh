#!/usr/bin/env bash
# Compile the mod into ../create-mods/elysium_walkers.jar (both sides: it adds blocks). Plain javac; the built jar is checked in.
# Needs Java 25, CREATE (Create Fly's jar, for the Ponder pages; optional at run time), MC_CP (a classpath holding the 26.2 client, Fabric loader and Fabric API) and SABLE (sable.jar, from
# META-INF/jars of the Create Aeronautics port's jar; compiled against only).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
out="${OUT:-$here/../create-mods/elysium_walkers.jar}"
work="$here/.build"
: "${MC_CP:?set MC_CP}" "${SABLE:?set SABLE}" "${CREATE:?set CREATE}"
rm -rf "$work"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$SABLE:$CREATE" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
