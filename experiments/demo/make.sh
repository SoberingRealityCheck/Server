#!/usr/bin/env bash
# The demo tour's client: the fire, a buried computer and the ring station in one build, from this repository alone.
#   ./make.sh OUT        writes OUT/client/{mods,files}, like ../playable/make_client.sh
# Run it in a throwaway copy of the repository: it lays files of three branches over it (files.txt) and rebuilds the atlas mod.
# None of that belongs in the pack yet. Outside the cloud it needs what make_client.sh needs, and MC_CLIENT_JAR, the 26.2 client jar.
# The game is started with -Dearthtest.tour=demo -Delysium.earth.arrival=-849800,-462500 -Delysium.earth.deep=-849100,-461900
# (see ../playable/test/.../Tour.java).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; repo="$(cd "$here/../.." && pwd)"; out="${1:?folder to write to}"
[ ! -e "$repo/.git" ] || { echo "this changes the copy it runs in: use an unpacked archive, not a checkout" >&2; exit 1; }
grep -v '^#' "$here/files.txt" | while read -r commit path; do
  mkdir -p "$repo/$(dirname "$path")"
  curl -sSfL --retry 4 -o "$repo/$path" "https://raw.githubusercontent.com/SoberingRealityCheck/Server/$commit/$path"
done
cp -R "$here/overlay/." "$repo/"
export ELYSIUM_ATLAS_JAR="$repo/minecraft/server-overrides/mods/elysium_atlas.jar"
OUT="$ELYSIUM_ATLAS_JAR" bash "$repo/minecraft/elysium-atlas/build.sh"
bash "$repo/experiments/playable/make_client.sh" "$out" --client-mod "$repo/minecraft/client-overrides/mods/elysium_grass.jar"
