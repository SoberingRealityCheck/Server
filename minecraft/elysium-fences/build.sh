#!/usr/bin/env bash
# Compile ../overrides/mods/elysium_fences.jar. Plain javac, like elysium-menu/build.sh; the built jar is
# checked in. Needs Java 25 and MC_CP: a classpath with the 26.2 game, fabric-loader, its Mixin library and Fabric API.
# Compiled against only: CHUNKS3 (the engine's jar, from experiments/chunks3/build.py) and DIAGONAL_FENCES (the mod's jar).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../overrides/mods/elysium_fences.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}" "${DIAGONAL_FENCES:?set DIAGONAL_FENCES (see the top of this file)}"
chunks3="${CHUNKS3:-$here/../../experiments/chunks3/.build/chunks3.jar}"

rm -rf "$work" && mkdir -p "$work/classes"
unzip -qoj "$DIAGONAL_FENCES" 'META-INF/jars/diagonalblocks-*.jar' -d "$work/lib"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$chunks3:$(echo "$work"/lib/*.jar)" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.2.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_fences"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
