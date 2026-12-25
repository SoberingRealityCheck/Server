#!/usr/bin/env bash
# Bake shot.png into the cube map, add the title logo (title/B.png; TITLE=A for the other), add our splash list and compile ../client-overrides/mods/elysium_menu.jar.
# Plain javac, like elysium-flora/build.sh. The built jar is checked in.
# Needs Java 25, python3 with numpy and Pillow, and MC_CP: a classpath holding the 26.2 client
# classes and sponge-mixin, e.g. MC_CP=minecraft-merged.jar:sponge-mixin.jar ./build.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../client-overrides/mods/elysium_menu.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.3.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_menu"
python3 "$here/bake_panorama.py" "$here/shot.png" \
  "$work/classes/assets/elysium_menu/textures/gui/title/background"
cp "$here/title/${TITLE:-B}.png" "$work/classes/assets/elysium_menu/textures/gui/title/elysium.png"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
