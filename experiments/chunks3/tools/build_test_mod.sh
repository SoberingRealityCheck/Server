#!/bin/bash
# Build the chunks3test mod with plain javac.
# usage: build_test_mod.sh OUT.jar [--stub]
#   normally compiles against experiments/chunks3/.build/chunks3.jar (run build.py first).
# C3_CLASSPATH and C3_JAVAC as in build.py, to build outside the cloud layout.
#   --stub leaves out the engine classes and the chunks3 dependency, to test the harness itself.
set -e
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
HERE=$(cd "$(dirname "$0")/.." && pwd); SRC=$HERE/test/mod/src/main;
OUT=${1:?out.jar}; mkdir -p "$(dirname "$OUT")"; OUT=$(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT"); W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
CP=${C3_CLASSPATH:-$(cat /opt/mc/compile-client.cp 2>/dev/null)}
if [ "$2" = --stub ]; then
  FILES=$(find $SRC/java -name '*.java' ! -path '*/cubic/*')
else
  [ -f $HERE/.build/chunks3.jar ] || { echo "no $HERE/.build/chunks3.jar: run $HERE/build.py first"; exit 1; }
  CP=$CP:$HERE/.build/chunks3.jar; FILES="$(find $SRC/java -name '*.java') $(find $HERE/../teton-1to1/core/src -name '*.java' ! -path '*/tools/*')"
fi
"${C3_JAVAC:-/opt/jdk25/lib/jvm/bin/javac}" --release 25 -proc:none -nowarn -cp "$CP" -d $W $FILES
cp -r $SRC/resources/. $W/
[ "$2" != --stub ] || sed -i -e 's/"minecraft": "~26.2",/"minecraft": "~26.2"/' -e '/"chunks3": "\*"/d' $W/fabric.mod.json
(cd "$W" && rm -f "$OUT" && python3 -c 'import pathlib, sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w", zipfile.ZIP_DEFLATED) as jar:
    for f in sorted(pathlib.Path(".").rglob("*")):
        if f.is_file(): jar.write(f, f.as_posix())' "$OUT")
echo "built $OUT"
