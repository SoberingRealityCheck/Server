#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_robots_next.jar, or the jar named on the command line (both sides: it adds entities).
# Needs Java 25 and a classpath holding the 26.2 client, Fabric loader and the Fabric API modules:
#   JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" ./build.sh [OUT.jar]
# tools/ remakes models, textures and sounds.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
version=0.1.0
out="$(realpath -m "${1:-$here/../overrides/mods/elysium_robots_next.jar}")"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
: "${MC_CP:?set MC_CP to the client compile classpath, see the top of this file}"
work="$here/.build"
rm -rf "$work"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$here/../overrides/mods/elysium_robots.jar" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_robots_next"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
