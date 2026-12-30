#!/usr/bin/env bash
# Generate the shapes' files and compile the mod into ../overrides/mods/elysium_shapes.jar (both sides: it adds blocks).
# Plain javac, like elysium-food/build.sh. The built jar is checked in, the generated files are not.
# Needs Java 25, python3, MC_CLIENT_JAR (the 26.2 client jar) and MC_CP: a classpath holding the client classes,
# fabric-loader and the Fabric API modules fabric-api-base, fabric-registry-sync-v0 and fabric-lifecycle-events-v1.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="${OUT_JAR:-$here/../overrides/mods/elysium_shapes.jar}"
: "${MC_CP:?set MC_CP (see the top of this file)}" "${MC_CLIENT_JAR:?set MC_CLIENT_JAR}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
python3 "$here/tools/gen_assets.py" "$MC_CLIENT_JAR" "$work/classes"
sed -i.bak 's/\${version}/0.1.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_shapes"

(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
