#!/usr/bin/env bash
# The practice ground as a mod: ./build.sh OUT.jar. Start a client with it, elysium_walkers and sable, and -Darena.new=true; it makes the
# world "mechs", which later starts can open. Never part of the pack. Needs what ../../build.sh needs, after that has run.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; out="$1"
w="$(mktemp -d)"
javac --release 25 -proc:none -Xlint:-classfile -nowarn -d "$w" -cp "$MC_CP:$SABLE:$here/../../../create-mods/elysium_walkers.jar" "$here/Arena.java" "$here/../Film.java" "$here/../Trial.java" "$here/../Zoo.java"
echo '{"schemaVersion":1,"id":"mech_arena","version":"1","entrypoints":{"main":["Arena"],"client":["Arena"]},"depends":{"elysium_walkers":"*"}}' > "$w/fabric.mod.json"
jar cf "$out" -C "$w" .; rm -r "$w"
