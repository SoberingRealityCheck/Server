#!/usr/bin/env bash
# Compile ../client-overrides/mods/elysium_grass.jar. Plain javac, like elysium-menu/build.sh. The built jar is checked in.
# Needs Java 25 and MC_CP: a classpath holding the 26.2 client classes, fabric-loader, the Fabric API modules and Iris.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="${OUT_JAR:-$here/../client-overrides/mods/elysium_grass.jar}"
: "${MC_CP:?set MC_CP (see the top of this file)}"
rm -rf "$work" && mkdir -p "$work/classes" "$(dirname "$out")"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.1.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_grass"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
