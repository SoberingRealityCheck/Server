#!/usr/bin/env bash
# Puts the mech practice ground on Clay's Mac: install-mac.sh COMMIT. About 25 MB in ~/chunks3-mac-test/mech-practice and one file to double-click.
# Downloads our two jars from this repository; copies Sable, Fabric API and Sodium from what is already there. Changes nothing else.
set -euo pipefail
T="$HOME/chunks3-mac-test"; G="$T/mech-practice"; P="$HOME/Library/Application Support/ModrinthApp/profiles"
from="https://raw.githubusercontent.com/SoberingRealityCheck/Server/${1:?commit}/minecraft"
SABLE=6d86c6e01c663e4a838cd77f91e7ab9c52ba5d709f34ae9ab135067a185ed0ad      # sha256 of the build it was tested with
[ "$(df -m "$HOME" | awk 'NR==2 {print $4}')" -gt 3500 ] || { echo "less than 3.5 GB free, stopped"; exit 1; }
mkdir -p "$G/mods"
curl -fsSL "$from/create-mods/elysium_walkers.jar" -o "$G/mods/elysium_walkers.jar"
curl -fsSL "$from/elysium-walkers/test/arena/mech_arena.jar" -o "$G/mods/mech_arena.jar"
curl -fsSL "$from/elysium-walkers/test/arena/practice.py" -o "$G/practice.py"
while IFS= read -r j; do
  unzip -p "$j" META-INF/jars/sable.jar > "$G/sable.tmp" 2>/dev/null || true
  if [ "$(shasum -a 256 "$G/sable.tmp" | cut -d' ' -f1)" = "$SABLE" ]; then mv "$G/sable.tmp" "$G/mods/sable.jar"; echo "Sable from $j"; break; fi
done < <(find "$P" "$T" -name "create-aeronautics*.jar" -not -path "*/aeronautics-assets/*" 2>/dev/null)
rm -f "$G/sable.tmp"
[ -f "$G/mods/sable.jar" ] || { echo "MISSING: no Create Aeronautics port with the right Sable on this Mac"; exit 1; }
for m in fabric-api sodium-fabric; do
  j="$(find "$T/robot-practice/mods" "$P" -name "$m-*26.2*.jar" 2>/dev/null | head -1)"; [ -n "$j" ] || { echo "MISSING: $m"; exit 1; }
  cp "$j" "$G/mods/"; echo "$m from $j"
done
[ -f "$G/options.txt" ] || printf 'renderDistance:12\nsimulationDistance:8\nmaxFps:120\nonboardAccessibility:false\ntutorialStep:none\n' > "$G/options.txt"
printf '#!/bin/bash\npython3 "$HOME/chunks3-mac-test/mech-practice/practice.py"\n' > "$T/Mech practice ground.command"; chmod +x "$T/Mech practice ground.command"
python3 "$G/practice.py" check; du -sh "$G"; ls -la "$G/mods"
