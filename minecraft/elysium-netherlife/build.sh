#!/usr/bin/env bash
# Compile the mod into ../overrides/mods/elysium_netherlife.jar (both sides: it adds entities). Plain javac.
#   JAVA_HOME=/path/to/jdk-25 MC_CP="$(cat /opt/mc/compile-client.cp)" ./build.sh
# The jar holds art that may not be passed on (tools/art.py), so git ignores it: run this before minecraft/build.py.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
version=0.1.0
out="$here/../overrides/mods/elysium_netherlife.jar"
if [ -n "${JAVA_HOME:-}" ]; then PATH="$JAVA_HOME/bin:$PATH"; fi
: "${MC_CP:?set MC_CP to the client compile classpath, see the top of this file}"
work="$here/.build"
rm -rf "$work/classes"; mkdir -p "$work/classes"
javac --release 25 -proc:none -Xlint:-classfile -d "$work/classes" -cp "$MC_CP" $(find "$here/src/main/java" -name '*.java')
cp -r "$here"/src/main/resources/. "$work/classes/"
MC_CP="$MC_CP" python3 "$here/tools/art.py" "$work/classes"
sed -i.bak "s/\${version}/$version/" "$work/classes/fabric.mod.json" && rm "$work/classes/fabric.mod.json.bak"
cp "$here/LICENSE" "$work/classes/LICENSE_elysium_netherlife"
rm -f "$out"
# the same bytes every time: sorted names, one fixed date
python3 - "$work/classes" "$out" <<'PY'
import hashlib, pathlib, sys, zipfile
root, out = map(pathlib.Path, sys.argv[1:])
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for f in sorted(p for p in root.rglob("*") if p.is_file()):
        z.writestr(zipfile.ZipInfo(f.relative_to(root).as_posix(), (2026, 1, 1, 0, 0, 0)), f.read_bytes(), zipfile.ZIP_DEFLATED)
print("wrote", out, hashlib.sha256(out.read_bytes()).hexdigest())
PY
