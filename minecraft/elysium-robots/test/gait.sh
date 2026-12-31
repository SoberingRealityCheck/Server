#!/usr/bin/env bash
# The walker's legs alone, at a stand, a walk, a trot, a charge and a stop: speed, bob, sway, tilt and sliding feet. A quarter of a minute.
#   JAVA_HOME=... SABLE=/path/to/sable.jar test/gait.sh        needs /opt/mc, like run.py
set -euo pipefail
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS; PATH="${JAVA_HOME:=/opt/jdk25/lib/jvm}/bin:$PATH"; export JAVA_HOME
here="$(cd "$(dirname "$0")" && pwd)"; src="$here/../src/main/java/dev/elysium/robots"; w="$(mktemp -d)"; mkdir -p "$w/mods" "$w/c"
javac --release 25 -proc:none -nowarn -Xlint:-classfile -d "$w/c" -cp "$(cat /opt/mc/compile-client.cp):$SABLE" "$src/Rig.java" "$src/Stance.java" "$here/Gait.java"
echo '{"schemaVersion":1,"id":"gait","version":"1","entrypoints":{"main":["dev.elysium.robots.Gait"]}}' > "$w/c/fabric.mod.json"
jar cf "$w/mods/gait.jar" -C "$w/c" .; cp "$SABLE" /opt/mc/cache/fabric-api-*.jar "$w/mods/"; echo eula=true > "$w/eula.txt"
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25601\nserver-ip=127.0.0.1\npause-when-empty-seconds=-1\nmax-tick-time=-1\ngenerate-structures=false\n' > "$w/server.properties"
b=/opt/mc/bundle/META-INF; run="$(ls /opt/mc/cache/fabric-loader-*.jar | tail -1):$(find /opt/mc/libs $b/libraries -name '*.jar' | grep -v fabric-loader | tr '\n' ':')"
cd "$w"; timeout 80 java -Xmx2G -Dfabric.gameJarPath=$b/versions/26.2/server-26.2.jar -cp "$run" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > log 2>&1 < /dev/null || true
grep "\[trial\]" log | sed 's/.*\[trial\]//'; echo "$w/log"
