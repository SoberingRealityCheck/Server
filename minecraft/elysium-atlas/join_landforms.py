#!/usr/bin/env python3
"""Join landforms/<ecoregion>.json (and _shared.json) into the one file the mod reads.

    join_landforms.py OUT.json
"""
import json
import sys
from pathlib import Path

here = Path(__file__).parent / "landforms"
out = json.loads((here / "_shared.json").read_text())
out["ecoregions"] = {}
for path in sorted(here.glob("[0-9]*.json"), key=lambda p: int(p.stem)):
    try:
        out["ecoregions"][path.stem] = json.loads(path.read_text())
    except json.JSONDecodeError as e:
        sys.exit(f"{path.name}: {e}")
Path(sys.argv[1]).write_text(json.dumps(out, indent=1))
