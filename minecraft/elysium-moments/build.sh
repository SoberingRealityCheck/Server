#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_moments.jar (both sides: it adds entities). Plain javac.
# Compiles against the Field Guide and the atlas mod, so build those first.
# Needs Java 25 and a classpath holding the 26.2 client, Fabric loader and the Fabric API modules:
#   JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" ./build.sh
# tools/models.py remakes the models and textures, tools/sounds.py the sounds (CREDITS.md).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
version=0.1.0
out="$here/../overrides/mods/elysium_moments.jar"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
guide="$here/../overrides/mods/elysium_guide.jar"
atlas="$here/../server-overrides/mods/elysium_atlas.jar"
: "${MC_CP:?set MC_CP to the client compile classpath, see the top of this file}"
work="$here/.build"
rm -rf "$work"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$guide:$atlas" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_moments"
cp "$here/CREDITS.md" "$work/classes/CREDITS_elysium_moments.md"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
