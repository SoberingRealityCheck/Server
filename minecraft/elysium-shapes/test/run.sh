#!/usr/bin/env bash
# Check drops, silk touch and recipes on a dedicated server with the whole pack, in a flat world. About a minute.
#   test/run.sh SERVER WORK     SERVER is experiments/playable/assemble.py's OUT/server, with fresh elysium_*.jar in it
# Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh) with Fabric Loader 0.20.1 in /opt/mc/libs.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; server="$1"; work="$2"; java=/opt/jdk25/lib/jvm/bin
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
rm -rf "$work"; mkdir -p "$work"/{classes,run/mods,run/world/datapacks}
"$java/javac" --release 25 -proc:none -nowarn -Xlint:none -d "$work/classes" -cp "$(cat /opt/mc/compile-client.cp):$(ls /opt/mc/libs/*.jar | tr "\n" ":"):$here/../../overrides/mods/elysium_shapes.jar" "$here/ShapesTest.java"
echo '{"schemaVersion":1,"id":"shapes_test","version":"1","entrypoints":{"main":["dev.elysium.shapes.test.ShapesTest"]},"depends":{"elysium_shapes":"*"}}' > "$work/classes/fabric.mod.json"
(cd "$work/classes" && "$java/jar" cf "$work/run/mods/shapes_test.jar" .)
cp "$server"/mods/*.jar "$work/run/mods/"; cp -r "$server"/files/. "$work/run/"; cp -r "$server"/packs/. "$work/run/world/datapacks/"
cp "$here/../../overrides/mods/elysium_shapes.jar" "$work/run/mods/"
cd "$work/run"; echo eula=true > eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25597\nserver-ip=127.0.0.1\nmax-tick-time=-1\n' > server.properties
bundle=/opt/mc/bundle/META-INF
cp="$(find /opt/mc/libs "$bundle/libraries" -name '*.jar' | tr '\n' ':')"
timeout 240 "$java/java" -Xmx6G -Dfabric.gameJarPath="$bundle/versions/26.2/server-26.2.jar" -cp "$cp" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$work/log" 2>&1 < /dev/null || true
grep -E "shapes:|elysium_shapes|Incompatible|Crash|shapes_test" "$work/log" | cut -c1-400 | head -80
grep -q "ALL PASSED" "$work/log"
