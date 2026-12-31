#!/usr/bin/env bash
# Builds the pass timer with plain javac: ./build.sh OUT.jar
# C3_CLASSPATH, C3_JAVAC and C3_SHADER_JARS as in ../chunks3/build.py.
set -euo pipefail
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
here="$(cd "$(dirname "$0")" && pwd)"; out="${1:?jar to write}"; w="$(mktemp -d)"; trap 'rm -rf "$w"' EXIT
mkdir -p "$(dirname "$out")"; out="$(cd "$(dirname "$out")" && pwd)/$(basename "$out")"
jars="$(ls "${C3_SHADER_JARS:-/tmp/irisjars}"/*.jar | tr '\n' ':')"
"${C3_JAVAC:-/opt/jdk25/lib/jvm/bin/javac}" --release 25 -proc:none -nowarn -cp "$jars${C3_CLASSPATH:-$(cat /opt/mc/compile-client.cp 2>/dev/null)}" \
  -d "$w" $(find "$here/src" -name '*.java')
cp "$here"/*.json "$w/"
rm -f "$out"; (cd "$w" && python3 -m zipfile -c "$out" dev fabric.mod.json passtime.mixins.json)
echo "built $out"
