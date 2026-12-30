#!/usr/bin/env bash
# Compile the mod into ../create-mods/elysium_radio.jar (both sides). Plain javac; the built jar is checked in.
# It needs Create, so it is not among ../overrides/mods: experiments/playable/assemble.py --create adds it.
# Needs Java 25, MC_CP (a classpath holding the 26.2 client classes, fabric-loader and Fabric API), CREATE and VOICECHAT (those
# mods' jars) and CHUNKS3 (the engine's jar, from experiments/chunks3/build.py). All three are compiled against only.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="$here/../create-mods/elysium_radio.jar"
: "${MC_CP:?set MC_CP (see the top of this file)}" "${CREATE:?set CREATE}" "${VOICECHAT:?set VOICECHAT}"
chunks3="${CHUNKS3:-$here/../../experiments/chunks3/.build/chunks3.jar}"

rm -rf "$work" && mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP:$CREATE:$VOICECHAT:$chunks3" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
