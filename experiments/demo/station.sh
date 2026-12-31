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
[ ! -e "$station/$a/java/dev/elysium/atlas/mixin/EndGravityMixin.java" ] || cp "$station/$a/java/dev/elysium/atlas/mixin/EndGravityMixin.java" "$base/$a/java/dev/elysium/atlas/mixin/"
for f in blockstates/lift_vent models/block/lift_vent models/block/lift_vent_sealed; do
  [ ! -e "$station/$a/resources/assets/elysium_atlas/$f.json" ] || cp "$station/$a/resources/assets/elysium_atlas/$f.json" "$base/$a/resources/assets/elysium_atlas/$f.json"
done
[ ! -d "$station/$a/resources/station" ] || cp -R "$station/$a/resources/station" "$base/$a/resources/"
cp -R "$here/station-data/data" "$base/$a/resources/"
python3 - "$base/$a/resources/elysium_atlas.mixins.json" "$station/$a/resources/elysium_atlas.mixins.json" "$base/$a" "$station/$a" <<'P'
import json, os, sys
ours, theirs = (json.load(open(p)) for p in sys.argv[1:3])
base, station = sys.argv[3:]
for side in ("mixins", "client"):
    ours[side] += [m for m in theirs.get(side, []) if m not in ours[side] and m.startswith(("Station", "EndGravity"))]
json.dump(ours, open(sys.argv[1], "w"), indent=2)
# The lifts are blocks: their name, and the line that registers them.
lang = "resources/assets/elysium_atlas/lang/en_us.json"
names = json.load(open(f"{base}/{lang}"))
names.update({k: v for k, v in json.load(open(f"{station}/{lang}")).items() if "lift_vent" in k})
json.dump(names, open(f"{base}/{lang}", "w"), indent=2)
main, call = f"{base}/java/dev/elysium/atlas/ElysiumAtlas.java", "dev.elysium.atlas.orbit.Lifts.register();"
code = open(main).read()
if call not in code and os.path.exists(f"{station}/java/dev/elysium/atlas/orbit/Lifts.java"):
    head = "public void onInitialize() {"
    assert head in code
    open(main, "w").write(code.replace(head, head + "\n        " + call, 1))
P
OUT="$out" bash "$base/minecraft/elysium-atlas/build.sh"
