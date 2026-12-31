#!/usr/bin/env bash
# Two towers, two players 31 km apart, a real voice server and a real client, in a flat world: two minutes.
# usage: run.sh NEW_FOLDER MOD.jar...   (Create, Simple Voice Chat, Fabric API; the mod itself comes from ../../create-mods)
# Needs the render loop's game files in /opt/mc, Java 25 in JAVA_HOME, MC_CP and Xvfb. Prints PASS and FAIL lines.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; mkdir "$1"; work="$(cd "$1" && pwd)"; shift
mod="$here/../../create-mods/elysium_radio.jar"
mkdir -p "$work"/{classes,out,server/mods,client/mods}
"$JAVA_HOME/bin/javac" --release 25 -proc:none -nowarn -d "$work/classes" -cp "$MC_CP:$mod:$(IFS=:; echo "$*")" "$here"/src/dev/elysium/radio/test/*.java
cp "$here"/res/* "$work/classes/"; "$JAVA_HOME/bin/jar" cf "$work/test.jar" -C "$work/classes" .
for side in server client; do cp "$@" "$mod" "$work/test.jar" "$work/$side/mods/"; done
echo eula=true > "$work/server/eula.txt"
printf '%s\n' online-mode=false level-type=minecraft\\:flat server-port=25599 spawn-protection=0 view-distance=8 gamemode=creative spawn-monsters=false generate-structures=false > "$work/server/server.properties"
cp /mnt/project-files/render-loop/rig/options.txt "$work/client/options.txt"
printf '%s\n' tutorialStep:none onboardAccessibility:false skipMultiplayerWarning:true joinedFirstServer:true pauseOnLostFocus:false >> "$work/client/options.txt"
mkdir -p "$work/client/config/voicechat"; printf '%s\n' config_version=1 onboarding_finished=true > "$work/client/config/voicechat/voicechat-client.properties"
libs="$(ls /opt/mc/libs/*.jar | tr '\n' ':')$(find /opt/mc/bundle/META-INF/libraries -name '*.jar' ! -name '*osx*' ! -name '*aarch_64*' | tr '\n' ':')"
(cd "$work/server" && exec "$JAVA_HOME/bin/java" -Xmx3G -Dradiotest.out="$work/out" -Dfabric.gameJarPath=/opt/mc/bundle/META-INF/versions/26.2/server-26.2.jar -cp "$libs" net.fabricmc.loader.impl.launch.knot.KnotServer nogui > "$work/server.log" 2>&1) &
server=$!
for _ in $(seq 90); do grep -q 'Done (' "$work/server.log" 2>/dev/null && break; kill -0 $server 2>/dev/null || break; sleep 1; done
grep -q 'Done (' "$work/server.log" || { grep -m20 -iE 'error|exception|caused' "$work/server.log"; kill $server 2>/dev/null; exit 1; }
(cd "$work/client" && LIBGL_ALWAYS_SOFTWARE=1 ALSOFT_DRIVERS=null timeout 240 xvfb-run -a -s "-screen 0 1280x720x24" "$JAVA_HOME/bin/java" -Xmx4G -Dradiotest.out="$work/out" -cp "$libs$(ls /opt/mc/clientlibs/*.jar | tr '\n' ':')/opt/mc/minecraft-client.jar" \
  net.fabricmc.loader.impl.launch.knot.KnotClient --version 26.2 --accessToken 0 --userType legacy --username Camera --gameDir . --assetsDir /opt/mc/assets --assetIndex 26.2-32 --width 1280 --height 720 --quickPlayMultiplayer 127.0.0.1:25599 > "$work/client.log" 2>&1) || true
kill $server 2>/dev/null || true; wait $server || true
grep -hE 'radiotest' "$work/server.log" "$work/client.log" | grep -E 'PASS|FAIL|DONE' | cut -c1-600
