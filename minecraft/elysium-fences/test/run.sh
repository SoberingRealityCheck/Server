#!/usr/bin/env bash
# Diagonal Fences and elysium_fences with the whole pack in a flat world: standing fences, new ones, and taking the mod out again.
#   test/run.sh SERVER WORK     SERVER is experiments/playable/assemble.py's OUT/server
# Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh) with Fabric Loader 0.20.1 in /opt/mc/libs. About five minutes.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; server="$1"; work="$2"; java=/opt/jdk25/lib/jvm/bin
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
rm -rf "$work"; mkdir -p "$work"/run/{mods,world/datapacks}
build() { # name, entry class, source
    mkdir -p "$work/$1"
    "$java/javac" --release 25 -proc:none -nowarn -Xlint:none -d "$work/$1" -cp "$(cat /opt/mc/compile-client.cp)" "$3"
    echo "{\"schemaVersion\":1,\"id\":\"$1\",\"version\":\"1\",\"entrypoints\":{\"main\":[\"$2\"]}}" > "$work/$1/fabric.mod.json"
    (cd "$work/$1" && "$java/jar" cf "../$1.jar" .)
}
build fences_test dev.elysium.fences.test.FencesTest "$here/FencesTest.java"
cp "$server"/mods/*.jar "$here/../../overrides/mods/elysium_fences.jar" "$work/fences_test.jar" "$work/run/mods/"; cp -r "$server"/files/. "$work/run/"; cp -r "$server"/packs/. "$work/run/world/datapacks/"
rm -f "$work"/run/mods/{chunks3,earthgen,elysium_earth}.jar  # the 1:1 world needs map tiles; its saves use the same block codec
mod="$(basename "$(ls "$work"/run/mods/DiagonalFences-*.jar)")"; mv "$work/run/mods/$mod" "$work/"
echo eula=true > "$work/run/eula.txt"
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nserver-port=25598\nserver-ip=127.0.0.1\nmax-tick-time=-1\n' > "$work/run/server.properties"
bundle=/opt/mc/bundle/META-INF
cp="$(find /opt/mc/libs "$bundle/libraries" -name '*.jar' | tr '\n' ':')"
phase() { # phase, folder
    (cd "$work/$2" && timeout 300 "$java/java" -Xmx5G -Dfences.phase="$1" -Dfabric.gameJarPath="$bundle/versions/26.2/server-26.2.jar" -cp "$cp" \
        net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$work/$2-$1.log" 2>&1 < /dev/null) || true
    echo "== $1 ($2)"; grep -E "fences: |Incompatible|Crash|Done \(" "$work/$2-$1.log" | cut -c1-330
}
phase old run
cp "$work/$mod" "$work/run/mods/"; phase new run; rm "$work/run/mods/$mod"
cp -r "$work/run" "$work/bare"; sed -i s/25598/25599/ "$work/bare/server.properties"
rm "$work/bare/mods/elysium_fences.jar"
phase gone run & phase gone bare > "$work/bare.txt"; wait
echo "-- the same without elysium_fences, where the diagonal fences are expected to be lost:"; cat "$work/bare.txt"
! grep -q "FAILED" "$work"/run-*.log && [ "$(grep -l "ALL PASSED" "$work"/run-*.log | wc -l)" = 3 ]
