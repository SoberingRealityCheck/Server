#!/bin/bash
# Build both halves of Matcha-flavoured Create.
#
#   build.sh CREATE_JAR MATCHA_DATAPACK_ZIP OUT_DIR [AERONAUTICS_PORT_JAR AERONAUTICS_OFFICIAL_JAR]
#
# OUT_DIR/create-matcha-data.zip   datapack; must load above Create and Matcha
# OUT_DIR/create-matcha-art.zip    resource pack; must load above Create.
#                                  Holds recoloured art we may not publish: keep it private.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
create=$1 matcha=$2 out=$3 port=${4:-} art=${5:-}
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
x() { mkdir -p "$2"; unzip -q -o "$1" -d "$2"; }

x "$create" "$tmp/create"
x "$matcha" "$tmp/matcha"
data=("$tmp/create/data") assets=("$tmp/create/assets")
if [ -n "$port" ]; then
  x "$port" "$tmp/port"; data+=("$tmp/port/data")
  for m in simulated offroad; do x "$tmp/port/META-INF/jars/$m.jar" "$tmp/$m"; data+=("$tmp/$m/data"); done
fi
if [ -n "$art" ]; then
  x "$art" "$tmp/art"
  while read -r jar; do
    d="$tmp/art-$(basename "$jar" .jar)"; x "$jar" "$d"
    if [ -d "$d/assets" ]; then assets+=("$d/assets"); fi
  done < <(find "$tmp/art" -name '*.jar')
fi

python3 -I "$here/recipes.py" "$tmp/data" "$tmp/matcha/data" "${data[@]}"
python3 -I "$here/recolor.py" "$tmp/pack/assets" "${assets[@]}"
python3 -I "$here/names.py" "$tmp/pack/assets" "${assets[@]}"
python3 -I "$here/../elysium-screens/make.py" --create "$tmp/pack" "${assets[@]}"   # its screens in Matcha's brown
echo '{"pack": {"description": "Create, made of Matcha'"'"'s metals", "min_format": [88, 0], "max_format": [88, 0]}}' > "$tmp/pack/pack.mcmeta"
mkdir -p "$out"; out=$(cd "$out" && pwd)
rm -f "$out"/create-matcha-{data,art}.zip
(cd "$tmp/data" && zip -q -X -r "$out/create-matcha-data.zip" .)
(cd "$tmp/pack" && zip -q -X -r "$out/create-matcha-art.zip" .)
ls -la "$out"/create-matcha-*.zip
