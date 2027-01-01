#!/usr/bin/env bash
# Compile ../client-overrides/mods/elysium_soundscape.jar. Plain javac, like elysium-menu/build.sh; the built jar is
# checked in. Needs Java 25 and MC_CP: a classpath holding the 26.2 client classes and libraries, fabric-loader,
# fabric-lifecycle-events, sponge mixin and mixinextras. The sounds are checked in too; tools/make_sounds.py remakes them.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../client-overrides/mods/elysium_soundscape.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
sed -i.bak 's/\${version}/0.2.0/' "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_soundscape"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
