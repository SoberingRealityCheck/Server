#!/usr/bin/env bash
# The whole 1:1 pack for a player, from this repository and the mods' own download sites: ./make_client.sh OUT [assemble.py options]
# Writes OUT/client/{mods,files}. Runs on Linux and macOS. Needs python3 with PyYAML (or uv), curl, and, outside the cloud,
# C3_CLASSPATH, C3_JAVAC and C3_SHADER_JARS as in ../chunks3/build.py. No shader pack is included: Illuminate is private.
# config/earth_tiles.json (the tile service's address and token) is not included either; see ../earth/README.md.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; out="${1:?folder to write to}"; shift
python3 "$here/../chunks3/build.py"
python3 "$here/build.py"
if command -v uv >/dev/null; then (cd "$here/../../minecraft" && uv run --script build.py >/dev/null)
else (cd "$here/../../minecraft" && python3 build.py >/dev/null); fi
python3 "$here/assemble.py" "$here/../../minecraft/dist/pack.mrpack" "$out" --client-only "$@"
rm -rf "$out/raw"
# minecraft/.cache holds the downloaded mods, linked from OUT, so it takes no room of its own: the next build needs no download.
