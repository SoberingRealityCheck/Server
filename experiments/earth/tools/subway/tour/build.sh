#!/usr/bin/env bash
# The tour as a test mod: build.sh OUT.jar CLASSPATH   (classpath: the game, Create, chunks3 and the generator)
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
"${JAVA_HOME:-/opt/jdk25/lib/jvm}/bin/javac" --release 25 -proc:none -nowarn -cp "$2" -d "$work" "$here"/src/dev/elysium/subwaytour/*.java
cp "$here/fabric.mod.json" "$work"; (cd "$work" && "${JAVA_HOME:-/opt/jdk25/lib/jvm}/bin/jar" --create --file "$1" .)
