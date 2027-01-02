#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_forage.jar (both sides: it adds items). Plain javac.
# Compiles against the Field Guide and the atlas mod, so build those first.
# Needs Java 25 and a classpath holding the 26.2 client, Fabric loader and the Fabric API modules:
#   JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" BIRDS_JAR=/path/to/birdsandflocks.jar ./build.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
version=0.5.0
out="$here/../overrides/mods/elysium_forage.jar"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
guide="$here/../overrides/mods/elysium_guide.jar"
# Birds and Flocks (its version is in pack.yaml), whose raven gets our looks
birds="${BIRDS_JAR:?set BIRDS_JAR to the birdsandflocks jar}"
atlas="$here/../server-overrides/mods/elysium_atlas.jar"
: "${MC_CP:?set MC_CP to the client compile classpath, see the top of this file}"
work="$here/.build"
rm -rf "$work"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$guide:$atlas:$birds" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_forage"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
