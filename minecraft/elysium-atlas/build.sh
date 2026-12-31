#!/usr/bin/env bash
# Compile the mod into ../server-overrides/mods/elysium_atlas.jar.
# Plain javac. No gradle. Not run by build.py. The built jar is checked in.
# 26.x jars are unobfuscated, so nothing needs remapping.
#
# Needs: Java 25 (the game jar is class version 69), curl, unzip.
#   JAVA_HOME=/path/to/jdk-25 ./build.sh
# Everything it downloads lands in .build/ (ignored by git).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
work="$here/.build"
version=0.29.0
out="${OUT:-$here/../server-overrides/mods/elysium_atlas.jar}"

if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
major="$(javac -version 2>&1 | sed -nE 's/^javac ([0-9]+).*/\1/p')"
if [ "$major" -lt 25 ]; then
  echo "javac is $major. Need 25. Set JAVA_HOME to a JDK 25 and run again." >&2
  exit 1
fi
mkdir -p "$work"

# --- downloads (all pinned, all from the same sources pack.yaml uses) ----
get() { [ -f "$work/$2" ] || curl -sSfL --retry 4 --retry-all-errors -o "$work/$2" "$1"; }
get "https://maven.fabricmc.net/net/fabricmc/fabric-loader/0.19.5/fabric-loader-0.19.5.jar" loader.jar
get "https://maven.fabricmc.net/net/fabricmc/sponge-mixin/0.17.4%2Bmixin.0.8.7/sponge-mixin-0.17.4%2Bmixin.0.8.7.jar" mixin.jar
get "https://repo1.maven.org/maven2/io/github/llamalad7/mixinextras-fabric/0.5.5/mixinextras-fabric-0.5.5.jar" mixinextras.jar
get "https://piston-data.mojang.com/v1/objects/823e2250d24b3ddac457a60c92a6a941943fcd6a/server.jar" mc-bundle.jar
get "https://repo1.maven.org/maven2/org/lwjgl/lwjgl/3.4.1/lwjgl-3.4.1.jar" lwjgl.jar
get "https://repo1.maven.org/maven2/org/lwjgl/lwjgl-opengl/3.4.1/lwjgl-opengl-3.4.1.jar" lwjgl-opengl.jar
get "https://cdn.modrinth.com/data/P7dR8mSH/versions/ewUK83HI/fabric-api-0.161.0%2B26.2.jar" fabric-api.jar
get "https://cdn.modrinth.com/data/YL57xq9U/versions/gxZWWnKH/iris-fabric-1.11.4%2Bmc26.2.jar" iris.jar

# --- unpack what javac needs ---------------------------------------------
if [ ! -d "$work/mc" ]; then
  unzip -qo "$work/mc-bundle.jar" 'META-INF/versions/26.2/server-26.2.jar' 'META-INF/libraries/*' -d "$work/mc"
fi
if [ ! -d "$work/fapi" ]; then
  mkdir -p "$work/fapi"
  for part in fabric-api-base fabric-biome-api-v1 fabric-data-attachment-api-v1 fabric-command-api-v2 fabric-lifecycle-events-v1 fabric-resource-loader-v1 fabric-object-builder-api-v1 fabric-rendering-v1 fabric-rendering-fluids-v1 fabric-particles-v1 fabric-networking-api-v1 fabric-block-getter-api-v2; do
    unzip -qo "$work/fabric-api.jar" "META-INF/jars/$part-*.jar" -d "$work/fapi"
  done
fi

# client classes (leaf tints): the merged 26.2 jar from a Loom cache, e.g.
#   ~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged-deobf/26.2/minecraft-merged-deobf-26.2.jar
client="${MC_CLIENT_JAR:-$work/mc-merged.jar}"
if [ ! -f "$client" ]; then echo "Need the 26.2 client classes: set MC_CLIENT_JAR or copy the jar to $work/mc-merged.jar" >&2; exit 1; fi
cp_list="$client:$work/loader.jar:$work/mixin.jar:$work/mixinextras.jar:$work/iris.jar:$work/lwjgl.jar:$work/lwjgl-opengl.jar:$here/../overrides/mods/elysium_map.jar:$work/mc/META-INF/versions/26.2/server-26.2.jar"
for j in $(find "$work/fapi" "$work/mc/META-INF/libraries" -name '*.jar'); do
  cp_list="$cp_list:$j"
done

# --- compile -------------------------------------------------------------
# SurfaceRules.Condition and Context are not public in source; widen.py makes compile-time copies that are
rm -rf "$work/widened"
python3 "$here/widen.py" "$client" "$work/widened"
cp_list="$work/widened:$cp_list"
rm -rf "$work/classes"
mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$cp_list" \
  $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
python3 "$here/join_landforms.py" "$work/classes/elysium_atlas/landforms.json"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_atlas"

mkdir -p "$(dirname "$out")"
(cd "$work/classes" && jar cf "$out" .)
echo "wrote $out"
