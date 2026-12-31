#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_combat.jar (both sides: it adds an entity). Plain javac.
# Needs Java 25, MC_CP (the 26.2 client classes, fabric-loader, sponge-mixin, MixinExtras and the Fabric API modules)
# and DC_API, the API jar inside Dynamic Crosshair (META-INF/jars/dynamiccrosshair-*-api.jar in the jar pack.yaml names).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../overrides/mods/elysium_combat.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}" "${DC_API:?set DC_API (see the top of this file)}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$DC_API" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.1.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_combat"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
