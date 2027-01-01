#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_guide.jar (both sides). Plain javac; the built jar is checked in.
# Needs Java 25 and MC_CP: a classpath holding the 26.2 client classes, fabric-loader and Fabric API.
# It compiles against the jars of the atlas and the crafting stations. Run tools/gen_guide.py first if text or plants changed.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../overrides/mods/elysium_guide.jar"
crafting="$here/../overrides/mods/elysium_crafting.jar"
atlas="$here/../server-overrides/mods/elysium_atlas.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$atlas:$crafting" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.11.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_guide"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
