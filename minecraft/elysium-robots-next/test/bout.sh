#!/usr/bin/env bash
# Scripted fighters against the climber, gardener, lineman and dredger at their places in the practice ground, on a throwaway server: a minute.
#   JAVA_HOME=... SABLE=/path/to/sable.jar test/bout.sh [TICKS] [climber|gardener|lineman|dredger]        needs /opt/mc
set -euo pipefail
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS; PATH="${JAVA_HOME:=/opt/jdk25/lib/jvm}/bin:$PATH"; export JAVA_HOME
here="$(cd "$(dirname "$0")" && pwd)"; robots="$here/../../elysium-robots"; w="$(mktemp -d)"; mkdir -p "$w/mods" "$w/c"; cp="$(cat /opt/mc/compile-client.cp)"
OUT="$w/mods/elysium_robots.jar" MC_CP="$cp" "$robots/build.sh" > /dev/null
cp="$cp:$SABLE:$w/mods/elysium_robots.jar"
MC_CP="$cp" "$here/../build.sh" "$w/mods/next.jar" > /dev/null
# the practice ground without its client half
sed -e '/void onInitializeClient/,/^    }/d' -e 's/, ClientModInitializer//' -e '/import net.fabricmc.api.ClientModInit\|event.lifecycle.v1.ClientTick\|import net.minecraft.client/d' -e 's/@Override *$//' "$robots/test/arena/Arena.java" > "$w/Arena.java"
javac --release 25 -proc:none -nowarn -Xlint:-classfile -d "$w/c" -cp "$cp:$w/mods/next.jar" "$w/Arena.java" "$here/Bout.java"
echo '{"schemaVersion":1,"id":"bout","version":"1","entrypoints":{"main":["Bout"]}}' > "$w/c/fabric.mod.json"
jar cf "$w/mods/bout.jar" -C "$w/c" .
cp "$SABLE" /opt/mc/cache/fabric-api-*.jar "$w/mods/"
echo eula=true > "$w/eula.txt"
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25611\nserver-ip=127.0.0.1\npause-when-empty-seconds=-1\nmax-tick-time=-1\ngenerate-structures=false\nspawn-protection=0\n' > "$w/server.properties"
b=/opt/mc/bundle/META-INF; run="$(ls /opt/mc/cache/fabric-loader-*.jar | tail -1):$(find /opt/mc/libs $b/libraries -name '*.jar' | grep -v fabric-loader | tr '\n' ':')"
cd "$w"; timeout 100 java -Xmx3G -Dbout="${1:-1000}" -Donly="${2:-}" -Dfabric.gameJarPath=$b/versions/26.2/server-26.2.jar -cp "$run" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > log 2>&1 < /dev/null || true
grep "\[trial\]" log | sed 's/.*\[trial\]//'; grep -E "xception|requires" log | grep -v -i "mojang\|UnknownHost" || true; echo "$w/log"
