#!/usr/bin/env bash
# Builds Chunks3 (Fabric only) from a copy of the upstream checkout, then the teton mod.
#   ./build.sh [gradle tasks for the teton project, default: build]
#   e.g. ./build.sh runClient -Ptiles=/abs/tiles
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
src="${CHUNKS3_SRC:-/home/user/pirut/mc-mods}"
copy="$here/upstream"

if [ ! -d "$copy" ]; then
    mkdir -p "$copy"
    # The working tree only, never .git; upstream itself is left untouched.
    (cd "$src" && tar --exclude=./.git --exclude=build --exclude=.gradle -cf - .) | (cd "$copy" && tar -xf -)
    # Drop the NeoForge projects from the copy so NeoForge's Minecraft is never set up.
    rm -rf "$copy/mods/chunks3/neoforge" "$copy/mods/chunks3/example"
fi

# Upstream's Gradle 9 wrapper: Loom 1.17 does not run on Gradle 8.
gradlew="$copy/gradlew"
jar=("$copy"/mods/chunks3/fabric/build/libs/chunks3-fabric-1.21.1-*[0-9].jar)
if [ ! -f "${jar[0]}" ]; then
    "$gradlew" -p "$copy" -Pmods=chunks3 :chunks3:fabric:remapJar
fi

if [ "$#" -eq 0 ]; then set -- build; fi
"$gradlew" -p "$here" "$@"
