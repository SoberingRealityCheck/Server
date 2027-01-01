#!/usr/bin/env bash
# The textures of some regions' animals, plain and painted, from the built jar.
# usage: MC_CP=... MODS=directory_with_the_pack's_mods ./tools/sheet.sh OUT.png 429,353
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"; work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
mods="$here/../overrides/mods"
cp="$MC_CP:$mods/elysium_fauna.jar:$mods/elysium_guide.jar"
javac -nowarn -d "$work" -cp "$cp" "$here/tools/dev/elysium/fauna/client/Sheet.java"
java -Djava.awt.headless=true -cp "$work:$cp" dev.elysium.fauna.client.Sheet "$1" "$2" "$mods" "$MODS" "${MC_CLIENT:-/opt/mc/minecraft-client.jar}"
