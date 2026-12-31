#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_cloaks.jar (both sides: it adds items and a slot).
# Plain javac, like elysium-gear/build.sh. The built jar is checked in.
# Needs Java 25 and MC_CP: the 26.2 client classes, fabric-loader, sponge-mixin, mixinextras, Fabric API and reliable_gliders.
# Elysium Armor's shapes come from its own built jar.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../overrides/mods/elysium_cloaks.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$here/../overrides/mods/elysium_armor.jar" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.1.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_cloaks"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
