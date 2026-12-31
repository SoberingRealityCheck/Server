#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_mail.jar (both sides). Its mod id stays `envelope`.
# Plain javac. No gradle. Not run by build.py. The built jar is checked in.
#
# Needs Java 25 and the 26.2 client classes, as ../elysium-map/build.sh does, plus Forge Config API Port:
#   JAVA_HOME=/path/to/jdk-25 MC_CLIENT_JAR=/path/to/minecraft-merged.jar ./build.sh
# Set MC_CP to a ready class path (the render rig's compile-client.cp) to skip most downloads, OUT to write the jar elsewhere.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
version=0.8.2-elysium.1
out="${OUT:-$here/../overrides/mods/elysium_mail.jar}"

if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
major="$(javac -version 2>&1 | sed -nE 's/^javac ([0-9]+).*/\1/p')"
if [ "$major" -lt 25 ]; then echo "javac is $major. Need 25. Set JAVA_HOME to a JDK 25 and run again." >&2; exit 1; fi
mkdir -p "$work" "$(dirname "$out")"
client="${MC_CLIENT_JAR:-$work/mc-merged.jar}"
if [ ! -f "$client" ]; then echo "Need the 26.2 client classes: set MC_CLIENT_JAR or copy the jar to $work/mc-merged.jar" >&2; exit 1; fi

# --- class path (downloads are pinned, from the same sources pack.yaml uses) ---
get() { [ -f "$work/$2" ] || curl -sfL -o "$work/$2" "$1"; }
if [ -n "${MC_CP:-}" ]; then
  cp_list="$MC_CP"
else
  get "https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.19.5/fabric-loader-0.19.5.jar" loader.jar
  get "https://maven.fabricmc.net/net/fabricmc/sponge-mixin/0.17.4%2Bmixin.0.8.7/sponge-mixin-0.17.4%2Bmixin.0.8.7.jar" mixin.jar
  get "https://repo1.maven.org/maven2/io/github/llamalad7/mixinextras-fabric/0.5.5/mixinextras-fabric-0.5.5.jar" mixinextras.jar
  get "https://piston-data.mojang.com/v1/objects/823e2250d24b3ddac457a60c92a6a941943fcd6a/server.jar" mc-bundle.jar
  get "https://cdn.modrinth.com/data/P7dR8mSH/versions/ewUK83HI/fabric-api-0.161.0%2B26.2.jar" fabric-api.jar
  [ -d "$work/mc" ] || unzip -qo "$work/mc-bundle.jar" 'META-INF/libraries/*' -d "$work/mc"
  [ -d "$work/fapi" ] || unzip -qo "$work/fabric-api.jar" 'META-INF/jars/*.jar' -d "$work/fapi"
  cp_list="$client:$work/loader.jar:$work/mixin.jar:$work/mixinextras.jar"
  for j in $(find "$work/fapi" "$work/mc" -name '*.jar'); do cp_list="$cp_list:$j"; done
fi
get "https://repo1.maven.org/maven2/org/jetbrains/annotations/26.0.2/annotations-26.0.2.jar" annotations.jar
get "https://cdn.modrinth.com/data/ohNO6lps/versions/rSd3GiG8/ForgeConfigAPIPort-v26.2.1-mc26.2.x-Fabric.jar" config-api.jar
[ -d "$work/config-api" ] || unzip -qo "$work/config-api.jar" 'META-INF/jars/*.jar' -d "$work/config-api"
cp_list="$cp_list:$work/annotations.jar:$work/config-api.jar"
for j in $(find "$work/config-api" -name '*.jar'); do cp_list="$cp_list:$j"; done

# --- compile, jar ----------------------------------------------------
res="$here/src/main/resources"
rm -rf "$work/widened" "$work/classes"
mkdir -p "$work/classes"
python3 "$here/../elysium-map/widen.py" "$client" "$res/envelope.accesswidener" "$work/widened"
javac --release 25 -proc:none -nowarn -Xlint:-classfile -d "$work/classes" -cp "$work/widened:$cp_list" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$res"/. "$work/classes/"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE.md" "$work/classes/LICENSE_envelope.md"
cp "$here/LICENSE-mortaar.md" "$work/classes/LICENSE_mortaar.md"

rm -f "$out"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
