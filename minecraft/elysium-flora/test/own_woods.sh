#!/usr/bin/env bash
# Saplings of our own woods grow, and their signs keep their writing over a restart. About 40 s, flat world.
#   test/own_woods.sh WORK      tests the built jar (../overrides/mods/elysium_flora.jar)
# Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; work="$(realpath -m "$1")"; java=/opt/jdk25/lib/jvm/bin; bundle=/opt/mc/bundle/META-INF
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
mkdir "$work"; mkdir -p "$work"/{classes,mods}
"$java/javac" --release 25 -proc:none -nowarn -Xlint:none -d "$work/classes" -cp "$(cat /opt/mc/compile-client.cp)" "$here/OwnWoodTest.java"
echo '{"schemaVersion":1,"id":"own_wood_test","version":"1","entrypoints":{"main":["dev.elysium.flora.test.OwnWoodTest"]}}' > "$work/classes/fabric.mod.json"
"$java/jar" cf "$work/mods/test.jar" -C "$work/classes" .
cp "$here/../../overrides/mods/elysium_flora.jar" /opt/mc/cache/fabric-api-0.161.0+26.2.jar "$work/mods/"
cd "$work"; echo eula=true > eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nlevel-seed=1\nserver-port=25613\nserver-ip=127.0.0.1\nmax-tick-time=-1\ngenerate-structures=false\n' > server.properties
for phase in write read; do
  timeout 200 "$java/java" -Xmx3G -Down.phase=$phase -Dfabric.gameJarPath="$bundle/versions/26.2/server-26.2.jar" \
    -cp "$(find /opt/mc/libs "$bundle/libraries" -name '*.jar' | tr '\n' ':')" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > $phase.log 2>&1 < /dev/null || true
  grep -oE "own: .*" $phase.log
  grep -q "own: .* 0 failed" $phase.log
done
