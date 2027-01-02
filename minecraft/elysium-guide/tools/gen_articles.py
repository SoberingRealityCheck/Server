#!/usr/bin/env python3
"""Writes articles.json, the long texts of the species' pages, from articles/<kind>s/*.yaml (species -> paragraphs, one to a line).

animals go by their name in ../elysium-fauna/species, or <name>/<region> where the region gives that name to a close relative, plants by their id in the flora database, creatures by entity id.
"=other" takes the text of another of the same kind. Stops at a text that is given twice, an unknown species, or a character the
book's small letters are poor at.
"""
import json, pathlib, re, yaml

HERE = pathlib.Path(__file__).resolve().parents[1]
OUT = HERE / "src/main/resources/elysium_guide"


def read(folder):
    out = {}
    for f in sorted(folder.glob("*.yaml")):
        for k, v in yaml.safe_load(f.read_text()).items():
            if k in out: raise SystemExit(f"{f.name}: {k} has a text already")
            out[k] = v.strip()
    return out


def main():
    book = json.loads((OUT / "guide.json").read_text())
    fauna = HERE.parent / "elysium-fauna"
    other = {f"{k}/{f.stem}" for f in (fauna / "regions").glob("*.yaml") for k, a in yaml.safe_load(f.read_text())["animals"].items() if "latin" in a}
    known = {"animal": {k for f in (fauna / "species").glob("*.yaml") for k in yaml.safe_load(f.read_text())},
             "creature": set(book["creatures"]),
             "plant": {s["id"] for r in book["regions"].values() for s in r["species"]} | set(book["plants"])}
    out = {}
    for kind, names in known.items():
        texts = read(HERE / "articles" / f"{kind}s")
        for k, v in texts.items():
            if k not in names and not (kind == "animal" and k in other): raise SystemExit(f"{kind} {k}: no such species")
            v = texts[v[1:]] if v.startswith("=") else v
            odd = set(re.findall(r"[^\w\s.,;:!?'\"()%/°+-]", v))
            if odd: raise SystemExit(f"{kind} {k}: {odd}")
            out[f"{kind}/{k}"] = "\n".join(" ".join(p.split()) for p in v.splitlines() if p.strip())
        print(f"{kind}s: {len(texts)} of {len(names)}")
    (OUT / "articles.json").write_text(json.dumps(out, ensure_ascii=False, indent=0, sort_keys=True) + "\n")


if __name__ == "__main__": main()
