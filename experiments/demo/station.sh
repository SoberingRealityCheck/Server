#!/usr/bin/env bash
# The atlas mod with the ring station (PR 174, not in the pack yet) and a way into it, for a client built from another commit:
#   ./station.sh BASE STATION OUT.jar      BASE and STATION are unpacked archives of this repository; BASE is changed
# Put OUT.jar in place of the client's elysium_atlas.jar. Every new world then starts at the station's arrival gallery.
# Needs what minecraft/elysium-atlas/build.sh needs.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; base="$(cd "$1" && pwd)"; station="$(cd "$2" && pwd)"; out="$3"
a=minecraft/elysium-atlas/src/main
[ ! -e "$base/.git" ] || { echo "this changes the copy it runs in: use an unpacked archive, not a checkout" >&2; exit 1; }
rm -rf "$base/$a/java/dev/elysium/atlas/orbit"
cp -R "$station/$a/java/dev/elysium/atlas/orbit" "$base/$a/java/dev/elysium/atlas/orbit"
cp "$station/$a"/java/dev/elysium/atlas/mixin/Station*.java "$base/$a/java/dev/elysium/atlas/mixin/"
[ ! -d "$station/$a/resources/station" ] || cp -R "$station/$a/resources/station" "$base/$a/resources/"
cp -R "$here/station-data/data" "$base/$a/resources/"
python3 - "$base/$a/resources/elysium_atlas.mixins.json" "$station/$a/resources/elysium_atlas.mixins.json" <<'P'
import json, sys
ours, theirs = (json.load(open(p)) for p in sys.argv[1:])
for side in ("mixins", "client"):
    ours[side] += [m for m in theirs.get(side, []) if m not in ours[side] and m.startswith("Station")]
json.dump(ours, open(sys.argv[1], "w"), indent=2)
P
OUT="$out" bash "$base/minecraft/elysium-atlas/build.sh"
