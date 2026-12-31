#!/usr/bin/env bash
# The practice ground as a mod: ./build.sh OUT.jar. Start a client with it, elysium_robots, elysium_gear and reliable_gliders and
# -Darena.new=true; it makes the world "robots", which later starts can open. Never part of the pack. Needs what ../../build.sh needs.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; out="$1"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
w="$(mktemp -d)"
javac --release 25 -proc:none -Xlint:-classfile -nowarn -d "$w" -cp "$MC_CP:$here/../../../overrides/mods/elysium_robots.jar" "$here/Arena.java"
echo '{"schemaVersion":1,"id":"robots_arena","version":"1","entrypoints":{"main":["Arena"],"client":["Arena"]},"depends":{"elysium_robots":"*"}}' > "$w/fabric.mod.json"
jar cf "$out" -C "$w" .; rm -r "$w"
