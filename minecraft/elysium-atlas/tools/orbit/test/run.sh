#!/usr/bin/env bash
# The dragon fight test: build the atlas mod first, then
#   MODS=folder-of-server-mods MATCHA=matcha.zip ATLAS=elysium_atlas.jar ./run.sh [OUT]
# Needs the game files under /opt/mc (MC) and Java 25 (JAVA_HOME).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
out="${1:-/tmp/stationtest}"
MC="${MC:-/opt/mc}"
J="${JAVA_HOME:-/opt/jdk25/lib/jvm}/bin"
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
libs=$(find "$MC/libs" "$MC/bundle/META-INF/libraries" -name '*.jar' | tr '\n' ':')
server="$out/server"
rm -rf "$server" "$out/classes"
mkdir -p "$server/mods" "$server/world/datapacks" "$out/classes"
cp "$MODS"/*.jar "$server/mods/"
cp "$ATLAS" "$server/mods/elysium_atlas.jar"
cp "$MATCHA" "$server/world/datapacks/"
# the lifecycle events are a module inside fabric-api
for part in fabric-api-base fabric-lifecycle-events-v1; do unzip -qo "$MODS"/fabric-api-*.jar "META-INF/jars/$part-*.jar" -d "$out/api"; done
"$J/javac" --release 25 -proc:none -Xlint:-classfile -d "$out/classes" \
  -cp "$MC/minecraft-client.jar:$ATLAS:$libs$(find "$out/api" -name '*.jar' | tr '\n' ':')" "$here/StationFightTest.java"
cp "$here/fabric.mod.json" "$out/classes/"
(cd "$out/classes" && "$J/jar" cf "$server/mods/stationtest.jar" .)
echo eula=true > "$server/eula.txt"
printf '%s\n' online-mode=false level-seed=3 server-ip=127.0.0.1 server-port=25591 view-distance=8 simulation-distance=8 \
  spawn-protection=0 pause-when-empty-seconds=-1 max-tick-time=-1 function-permission-level=4 > "$server/server.properties"
cd "$server"
timeout 580 "$J/java" -Xmx6G -Dstationtest=true -Dfabric.gameJarPath="$MC/bundle/META-INF/versions/26.2/server-26.2.jar" \
  -cp "$libs" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$out/server.log" 2>&1 < /dev/null || true
grep '\[stationtest\]' "$out/server.log" | sed 's/.*\[stationtest\] //'
grep -q 'RESULT PASS' "$out/server.log"
