#!/usr/bin/env bash
# Builds the practice shore into OUT (heatdemo.jar here by default). Needs what ../build.sh needs, and its jar.
set -euo pipefail
cd "$(dirname "$0")"; out="$(realpath -m "${1:-heatdemo.jar}")"; tmp="$(mktemp -d)"
javac --release 25 -proc:none -nowarn -d "$tmp" -cp "$MC_CP:../../overrides/mods/elysium_heat.jar" src/dev/elysium/heat/demo/*.java
cp res/* "$tmp"; jar cf "$out" -C "$tmp" .; rm -r "$tmp"
