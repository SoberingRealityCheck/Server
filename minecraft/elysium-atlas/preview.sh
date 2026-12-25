#!/usr/bin/env bash
# Draw an area of an atlas without the game (preview/Preview.java). Needs ./build.sh to have run once.
#   JAVA_HOME=/path/to/jdk-25 ./preview.sh --atlas DIR --at 46.45,6.6 --width 4096
# Options: --at LAT,LON | --block X,Z, --width blocks, --px image size, --out file, --biomes, --world WORLD_DIR
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
[ -d "$work/classes" ] || { echo "run ./build.sh first" >&2; exit 1; }
cp_list="$work/classes"
for j in "$work/loader.jar" "$work/mc/META-INF/versions/26.2/server-26.2.jar" $(find "$work/fapi" "$work/mc/META-INF/libraries" -name '*.jar'); do
  cp_list="$cp_list:$j"
done
if [ ! -f "$work/preview/dev/elysium/atlas/Preview.class" ] || [ "$here/preview/Preview.java" -nt "$work/preview/dev/elysium/atlas/Preview.class" ] \
    || [ "$work/classes/dev/elysium/atlas/Atlas.class" -nt "$work/preview/dev/elysium/atlas/Preview.class" ]; then
  javac --release 25 -proc:none -nowarn -d "$work/preview" -cp "$cp_list" "$here/preview/Preview.java"
fi
exec java -cp "$work/preview:$cp_list" dev.elysium.atlas.Preview "$@"
