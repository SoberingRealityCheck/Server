#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_mounts.jar (both sides: it adds an entity). Plain javac.
# Compiles against the Field Guide, the atlas mod and Elysium Moments (whose elk model it uses), so build those first.
#   JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" ./build.sh
# tools/make.py remakes the models, textures and data.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
version=0.4.0
mods="$here/../overrides/mods"
out="$mods/elysium_mounts.jar"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
: "${MC_CP:?set MC_CP to the client compile classpath, see the top of this file}"
work="$here/.build"
rm -rf "$work"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" \
  -cp "$MC_CP:$mods/elysium_guide.jar:$mods/elysium_moments.jar:$here/../server-overrides/mods/elysium_atlas.jar" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_mounts"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
