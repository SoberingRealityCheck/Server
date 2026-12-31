#!/usr/bin/env bash
# What thin logs hold and join, and that trees already in a world keep their shape. About a minute, flat world.
#   test/run.sh OLD_JAR WORK    grows trees with OLD_JAR (an earlier elysium_flora.jar), then checks the built jar on that world
# Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; old="$(realpath "$1")"; work="$(realpath -m "$2")"; java=/opt/jdk25/lib/jvm/bin
new="$here/../../overrides/mods/elysium_flora.jar"; bundle=/opt/mc/bundle/META-INF
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
mkdir "$work"; mkdir -p "$work"/{classes,grow/mods,check/mods}
"$java/javac" --release 25 -proc:none -nowarn -Xlint:none -d "$work/classes" -cp "$(cat /opt/mc/compile-client.cp)" "$here/ThinLogTest.java"
echo '{"schemaVersion":1,"id":"thin_log_test","version":"1","entrypoints":{"main":["dev.elysium.flora.test.ThinLogTest"]}}' > "$work/classes/fabric.mod.json"
"$java/jar" cf "$work/test.jar" -C "$work/classes" .
cp "$old" "$work/grow/mods/elysium_flora.jar"; cp "$new" "$work/check/mods/"
cp_all="$(find /opt/mc/libs "$bundle/libraries" -name '*.jar' | tr '\n' ':')"
serve() {
  cd "$work/$1"; cp "$work/test.jar" /opt/mc/cache/fabric-api-0.161.0+26.2.jar mods/; echo eula=true > eula.txt
  printf 'online-mode=false\nlevel-type=minecraft\\:flat\nlevel-seed=1\nserver-port=%s\nserver-ip=127.0.0.1\nmax-tick-time=-1\ngenerate-structures=false\n' "$2" > server.properties
  timeout 200 "$java/java" -Xmx3G -Dthin.phase="$1" -Dthin.dir="$work" -Dfabric.gameJarPath="$bundle/versions/26.2/server-26.2.jar" \
    -cp "$cp_all" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$work/$1.log" 2>&1 < /dev/null || true
}
serve grow 25611 & grow=$!
until [ -f "$work/saved" ]; do kill -0 $grow 2>/dev/null || { tail -40 "$work/grow.log"; exit 1; }; sleep .3; done
cp -r "$work/grow/world" "$work/check/world"; rm -f "$work/check/world/session.lock"; touch "$work/copied"
wait $grow
serve check 25612
grep -E "thin: |Mixin.*(rror|fail)" "$work/check.log" "$work/grow.log" | cut -d: -f2- | cut -c1-300
grep -q "ALL PASSED" "$work/check.log"
