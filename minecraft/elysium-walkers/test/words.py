#!/usr/bin/env python3
"""words.py OUT: copies the Ponder pages' texts, which Pages.java found, into the language file. They are written once, in client/ponder."""
import json, pathlib, sys
lang = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_walkers/lang/en_us.json"
old = json.loads(lang.read_text())
new = json.loads((pathlib.Path(sys.argv[1]) / "words.json").read_text())
lang.write_text(json.dumps({k: v for k, v in old.items() if ".ponder." not in k} | new, indent=2, ensure_ascii=False) + "\n")
print(len(new), "texts")
