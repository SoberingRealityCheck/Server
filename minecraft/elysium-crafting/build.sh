#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_crafting.jar (both sides). Plain javac; the built jar is checked in.
# Needs Java 25, MC_CP (a classpath holding the 26.2 client classes, fabric-loader, MixinExtras and Fabric API),
# MC_CLIENT_JAR (the 26.2 client classes alone) and JEI (the pack's JEI jar; compiled against only).
# tools/gen_assets.py draws the stations and writes the recipe lists; run it first if you changed it.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
out="${OUT:-$here/../overrides/mods/elysium_crafting.jar}"
res="$here/src/main/resources"
: "${MC_CP:?set MC_CP (see the top of this file)}" "${MC_CLIENT_JAR:?set MC_CLIENT_JAR}" "${JEI:?set JEI}"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi

rm -rf "$work" && mkdir -p "$work/classes"
python3 "$here/../elysium-map/widen.py" "$MC_CLIENT_JAR" "$res/elysium_crafting.accesswidener" "$work/widened"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$work/widened:$MC_CP:$JEI" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$res"/. "$work/classes/"
mkdir -p "$(dirname "$out")"
rm -f "$out"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
