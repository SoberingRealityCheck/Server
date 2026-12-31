#!/usr/bin/env bash
# Cut real trees with a stand-in player on a flat world, then restart. About a minute.
#   test/run.sh WORK
# Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; work="$(realpath -m "$1")"; java=/opt/jdk25/lib/jvm/bin
mods="$here/../../overrides/mods"; bundle=/opt/mc/bundle/META-INF
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
mkdir -p "$work/classes" "$work/server/mods"
"$java/javac" --release 25 -proc:none -nowarn -Xlint:none -d "$work/classes" -cp "$mods/elysium_timber.jar:$(cat /opt/mc/compile-client.cp)" "$here/TimberTest.java"
echo '{"schemaVersion":1,"id":"timber_test","version":"1","entrypoints":{"main":["dev.elysium.timber.test.TimberTest"]}}' > "$work/classes/fabric.mod.json"
"$java/jar" cf "$work/timber_test.jar" -C "$work/classes" .
cp "$work/timber_test.jar" "$mods/elysium_timber.jar" "$mods/elysium_flora.jar" /opt/mc/cache/fabric-api-0.161.0+26.2.jar "$work/server/mods/"
for m in terrestria BiomesOPlenty GlitchCore TerraBlender WilderWild FrozenLib cloth-config; do cp /opt/mc/cache/$m-*.jar "$work/server/mods/"; done  # our trees' woods
cp_all="$(find /opt/mc/libs "$bundle/libraries" -name '*.jar' | tr '\n' ':')"
cd "$work/server"; echo eula=true > eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nlevel-seed=1\nserver-port=25613\nserver-ip=127.0.0.1\nmax-tick-time=-1\ngenerate-structures=false\npause-when-empty-seconds=-1\n' > server.properties
for again in false true; do
  timeout 240 "$java/java" -Xmx3G -Dtimber.again=$again -Dfabric.gameJarPath="$bundle/versions/26.2/server-26.2.jar" \
    -cp "$cp_all" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$work/$again.log" 2>&1 < /dev/null || true
  grep -E "timber: |Mixin.*(rror|fail)|Exception|Can't keep up" "$work/$again.log" | cut -c1-240 || tail -30 "$work/$again.log"
done
grep -q "ALL PASSED" "$work/false.log" && grep -q "ALL PASSED" "$work/true.log"
