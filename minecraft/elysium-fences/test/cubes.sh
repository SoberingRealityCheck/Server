#!/usr/bin/env bash
# The 1:1 world's side of it, on real cubes: fences saved the old way, then with the mod, then without it again.
#   test/cubes.sh SERVER WORK     as run.sh, with the engine's jars in SERVER/mods; map tiles from EARTH_TILES
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; server="$1"; work="$2"; java=/opt/jdk25/lib/jvm/bin
tiles="${EARTH_TILES:-/mnt/project-files/earth-1to1/tiles}"
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
rm -rf "$work"; mkdir -p "$work"/run/{mods,world/datapacks} "$work/probe"
"$java/javac" --release 25 -proc:none -nowarn -Xlint:none -d "$work/probe" -cp "$(cat /opt/mc/compile-client.cp):$server/mods/chunks3.jar" "$here/CubesTest.java"
echo '{"schemaVersion":1,"id":"cubes_test","version":"1","entrypoints":{"main":["dev.elysium.fences.test.CubesTest"]}}' > "$work/probe/fabric.mod.json"
(cd "$work/probe" && "$java/jar" cf "$work/run/mods/cubes_test.jar" .)
cp "$server"/mods/*.jar "$here/../../overrides/mods/elysium_fences.jar" "$work/run/mods/"; cp -r "$server"/files/. "$work/run/"; cp -r "$server"/packs/. "$work/run/world/datapacks/"
mod="$(basename "$(ls "$work"/run/mods/DiagonalFences-*.jar)")"; mv "$work/run/mods/$mod" "$work/"
echo eula=true > "$work/run/eula.txt"
printf 'online-mode=false\nlevel-seed=elysium\nserver-port=25597\nserver-ip=127.0.0.1\nmax-tick-time=-1\n' > "$work/run/server.properties"
bundle=/opt/mc/bundle/META-INF
cp="$(find /opt/mc/libs "$bundle/libraries" -name '*.jar' | tr '\n' ':')"
for phase in old new gone; do
    [ $phase = new ] && cp "$work/$mod" "$work/run/mods/" || rm -f "$work/run/mods/$mod"
    (cd "$work/run" && timeout 300 "$java/java" -Xmx5G -Delysium.earth.tiles="$tiles" -Dfences.phase=$phase -Dfabric.gameJarPath="$bundle/versions/26.2/server-26.2.jar" -cp "$cp" \
        net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$work/$phase.log" 2>&1 < /dev/null) || true
    echo "== $phase"; grep -E "fences: |Incompatible|Crash|Done \(" "$work/$phase.log" | cut -c1-330
done
! grep -q "FAILED" "$work"/*.log && [ "$(grep -l "ALL PASSED" "$work"/*.log | wc -l)" = 3 ]
