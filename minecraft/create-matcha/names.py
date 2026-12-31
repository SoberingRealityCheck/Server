#!/usr/bin/env python3
"""Rename Create's metal parts in English, tooltips and Ponder scenes included.

    names.py OUT_ASSETS ASSETS_DIR [ASSETS_DIR ...]

Writes only the lines that change. Andesite the stone keeps its name.
"""
import json
import re
import sys
from pathlib import Path

STONE = re.compile(r"\b(Cut|Small|Layered|Polished) Andesite|Andesite Pillar")
WORDS = [
    (r"\bAndesite Alloy\b", "Machine Steel"),
    (r"\bAndesite\b(?= (Alloy|Bars|Belt|Casing|Door|Encased|Funnels?|Ladder|Scaffolding|Table|Tunnels?|Propeller)\b)", "Steel"),
    (r"\bIron Sheets?\b", lambda m: m[0].replace("Iron", "Steel")),
    (r"\ban Steel\b", "a Steel"),
    (r"\bBrass Ingots?\b", "Hepatizon Sheets"),
    (r"\bBrass\b", "Hepatizon"),
    (r"\bbrass\b", "Hepatizon"),
    (r"\bElectron Tube", "Electrum Tube"),
]
LINES = {
    "advancement.create.andesite_alloy.desc": "Cast some Machine Steel from a Steel Alloy and stone, Create's most important resource",
    "advancement.create.andesite_casing": "The Steel Age",
    "advancement.create.brass_casing": "The Hepatizon Age",
    "advancement.create.brass": "Black Bronze",
    "advancement.create.brass.desc": "Press a Hepatizon Alloy into Hepatizon Sheets",
    "advancement.create.brass_casing.desc": "Apply Hepatizon Sheets to stripped wood, creating a casing for more sophisticated machines",
}


def main():
    out = Path(sys.argv[1])
    for assets in map(Path, sys.argv[2:]):
        for f in sorted(assets.glob("*/lang/en_us.json")):
            new = {}
            for key, text in json.loads(f.read_text()).items():
                if not isinstance(text, str) or key.startswith("tag."):
                    continue
                after = LINES.get(key, text)
                if after == text and not STONE.search(text):
                    for pattern, word in WORDS:
                        after = re.sub(pattern, word, after)
                if after != text:
                    new[key] = after
            if new:
                dst = out / f.relative_to(assets)
                dst.parent.mkdir(parents=True, exist_ok=True)
                dst.write_text(json.dumps(new, indent=2, ensure_ascii=False) + "\n")
                print(f"{f.parent.parent.name}: {len(new)} lines renamed")


if __name__ == "__main__":
    main()
