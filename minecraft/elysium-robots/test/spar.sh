#!/usr/bin/env bash
# Eight scripted fighters, each with one way of playing, against a walker or a sentinel each, on a throwaway server: half a minute.
#   JAVA_HOME=... SABLE=/path/to/sable.jar test/spar.sh [TICKS] [walker|sentinel|missiles] [MITES EACH]        needs /opt/mc
set -euo pipefail
foe="${2:-walker}"; volley=false; if [ "$foe" = missiles ]; then foe=sentinel; volley=true; fi
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS; PATH="${JAVA_HOME:=/opt/jdk25/lib/jvm}/bin:$PATH"; export JAVA_HOME
here="$(cd "$(dirname "$0")" && pwd)"; w="$(mktemp -d)"; mkdir -p "$w/mods" "$w/c"; cp="$(cat /opt/mc/compile-client.cp)"
OUT="$w/mods/elysium_robots.jar" MC_CP="$cp" "$here/../build.sh" > /dev/null
javac --release 25 -proc:none -nowarn -Xlint:-classfile -d "$w/c" -cp "$cp:$SABLE:$w/mods/elysium_robots.jar" "$here/Spar.java"
echo '{"schemaVersion":1,"id":"spar","version":"1","entrypoints":{"main":["Spar"]}}' > "$w/c/fabric.mod.json"
jar cf "$w/mods/spar.jar" -C "$w/c" .
cp "$SABLE" /opt/mc/cache/fabric-api-*.jar "$w/mods/"
echo eula=true > "$w/eula.txt"
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25612\nserver-ip=127.0.0.1\npause-when-empty-seconds=-1\nmax-tick-time=-1\ngenerate-structures=false\n' > "$w/server.properties"
b=/opt/mc/bundle/META-INF; run="$(ls /opt/mc/cache/fabric-loader-*.jar | tail -1):$(find /opt/mc/libs $b/libraries -name '*.jar' | grep -v fabric-loader | tr '\n' ':')"
cd "$w"; timeout 150 java -Xmx3G -Dspar="${1:-1500}" -Dfoe="$foe" -Dvolley="$volley" -Dmites="${3:-0}" -Dfabric.gameJarPath=$b/versions/26.2/server-26.2.jar -cp "$run" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > log 2>&1 < /dev/null || true
grep "\[trial\]" log | sed 's/.*\[trial\]//'; grep -E "xception|requires" log | grep -v -i "mojang\|UnknownHost" || true; echo "$w/log"
