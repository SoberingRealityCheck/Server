#!/usr/bin/env bash
# TreeShape over every tree model, without the game: about 20 s. Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh).
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"; work="$(mktemp -d)"; java=/opt/jdk25/lib/jvm/bin
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
python3 -I "$here/tools/models.py" "$work/bare.txt" "$work/all.txt"
cmp "$work/bare.txt" "$here/src/main/resources/elysium_timber/bare_trees.txt" || { echo "bare_trees.txt is out of date: run tools/models.py"; exit 1; }
cp="$(find /opt/mc -name 'fastutil*.jar' | tr '\n' ':')"
"$java/javac" -nowarn -d "$work/classes" -cp "$cp" "$here"/src/main/java/dev/elysium/timber/{TreeShape,BareTrees}.java "$here/test/ShapeTest.java"
"$java/java" -Xmx3g -cp "$work/classes:$cp" dev.elysium.timber.ShapeTest "$work/all.txt" "$work/bare.txt"
rm -rf "$work"
