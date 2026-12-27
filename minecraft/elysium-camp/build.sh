#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_camp.jar (both sides). Plain javac; the built jar is checked in.
# Needs Java 25, MC_CP (a classpath holding the 26.2 client classes, fabric-loader and Fabric API) and CHUNKS3 (the
# engine's jar, from experiments/chunks3/build.py; compiled against only).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../overrides/mods/elysium_camp.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}"
chunks3="${CHUNKS3:-$here/../../experiments/chunks3/.build/chunks3.jar}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$chunks3" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
