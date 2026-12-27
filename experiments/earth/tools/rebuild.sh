#!/usr/bin/env bash
# Rebuild everything made from the region tables: plants, colours, birds, grass, the 1:1 region table and the jars.
#   experiments/earth/tools/rebuild.sh [OUT]     jars for a test go to OUT (default /tmp/earth-jars): earthgen, elysium_atlas,
#                                                elysium_flora, elysium_grass, chunks3
# Runs in the cloud container set up by /mnt/project-files/render-loop (needs /opt/mc and /opt/jdk25); a few minutes.
# PYTHON must have numpy, scipy, Pillow and PyYAML. ECO is a folder with Ecoregions2017.dbf (RESOLVE, CC BY 4.0).
set -euo pipefail
repo="$(cd "$(dirname "$0")/../../.." && pwd)"; out="$(mkdir -p "${1:-/tmp/earth-jars}" && cd "${1:-/tmp/earth-jars}" && pwd)"
py="${PYTHON:-python3}"; eco="${ECO:-/mnt/project-files/earth-1to1/second-pass/shp}"; mc="${MC:-/opt/mc}"
[ -x /opt/jdk25/lib/jvm/bin/javac ] && export JAVA_HOME=/opt/jdk25/lib/jvm  # the container sets an older one
export MC_CLIENT_JAR="${MC_CLIENT_JAR:-$mc/minecraft-client.jar}" JAVA_TOOL_OPTIONS=
export PYTHONDONTWRITEBYTECODE=1 PYTHONHASHSEED=0  # the same order every run
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
step() { local name="$1" from=$SECONDS; shift; "$@" >"$work/log" 2>&1 || { echo "== $name"; tail -40 "$work/log" | cut -c1-400; echo "failed: $*"; exit 1; }; echo "== $name: $((SECONDS - from)) s"; }
flora="$repo/minecraft/elysium-flora"; atlas="$repo/minecraft/elysium-atlas"; grass="$repo/minecraft/elysium-grass"; earth="$repo/experiments/earth"

one() { ls "$mc"/cache/$1 | head -1; }
# The tables and models take most of the time, and code changes leave them as they are. So they are made only when anything
# they are made from, or they themselves, differ from the last run. ALL=1 makes them anyway.
state() {
  { cat "$0"; echo "$MC_CLIENT_JAR" "$mc"/cache/*.jar "$eco"
    find "$flora" "$atlas" "$grass/tools" "$grass/src/main/resources" "$earth/bake" "$earth/data" "$earth/src/main/resources" \
      "$repo/minecraft/overrides/mods/elysium_flora.jar" \( -name .build -o -name __pycache__ -o -name java \) -prune -o -type f -print0 | sort -z | xargs -0 sha1sum
  } | sha1sum
}
stamp="$atlas/.build/tables.sha1"
if [ -z "${ALL:-}" ] && [ -f "$stamp" ] && [ "$(state)" = "$(cat "$stamp")" ]; then echo "== tables and models: unchanged"; else
rm -f "$stamp"
(cd "$flora/tools" && step "tree models" "$py" build_trees.py)
step "blocks and trees" "$py" "$flora/tools/gen_assets.py"
step "flora jar" "$flora/build.sh"
(cd "$flora/src/main/resources" && zip -qr0 "$work/flora.zip" data)
step "leaf and cactus textures" "$py" "$atlas/variants/leaf_tints.py" "$MC_CLIENT_JAR" "$(one 'BiomesOPlenty-*.jar')" "$(one 'WilderWild-*.jar')" "$(one 'terrestria-*.jar')"
step "plants and colours" "$py" "$atlas/variants/biome_variants.py" "$MC_CLIENT_JAR" "$(one 'Terralith_*.jar')" "$(one 'BiomesOPlenty-*.jar')" \
  "$(one 'WilderWild-*.jar')" "$(one 'terrestria-*.jar')" "$work/flora.zip" "$repo/minecraft/overrides/mods/elysium_flora.jar"
step "birds" "$py" "$atlas/variants/birds.py"
step "grass table" "$py" "$grass/tools/regions.py"
(cd "$earth/bake" && step "1:1 region table" "$py" bake_regions.py "$eco/Ecoregions2017.shp" --part units)
mkdir -p "${stamp%/*}"; state > "$stamp"
fi
step "Chunks3 jar" "$py" "$repo/experiments/chunks3/build.py"
OUT="$out/elysium_atlas.jar" step "atlas jar" "$atlas/build.sh"
step "1:1 generator jar" "$earth/build.sh" "$out/earthgen.jar" "$out/elysium_atlas.jar"
grass_cp="$(cat "$mc/compile-client.cp"):$(one 'iris-fabric-*.jar'):$(one 'sodium-fabric-*.jar')"
PATH="$JAVA_HOME/bin:$PATH" MC_CP="$grass_cp" OUT_JAR="$out/elysium_grass.jar" step "grass jar" bash "$grass/build.sh"
cp "$repo/minecraft/overrides/mods/elysium_flora.jar" "$repo/experiments/chunks3/.build/chunks3.jar" "$out/"
echo "jars in $out"
