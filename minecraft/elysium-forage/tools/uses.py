#!/usr/bin/env python3
"""Writes src/main/resources/elysium_forage/uses.json: which useful plant part shears cut from a plant block, by ecoregion.

usage: uses.py [--report]      --report also prints each ecoregion's useful plants and their share of their block

Several species share a block (a bush is yaupon here and bitterbrush there), so each block lists the species that grow it in
an ecoregion with their weights, the useless ones under one entry without an item. The game picks one by the plant's place.
"""
import collections, json, pathlib, sys
import yaml

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parent / "src/main/resources/elysium_forage/uses.json"
sys.path.insert(0, str(HERE.parents[1] / "elysium-atlas/variants"))
import db

LAYERS = ("ground", "flowers", "cactus")
# A useful species is never rarer than this in its block, so that a plant the Field Guide names can be found out.
LEAST = 0.2


# Shears take these for building, as in vanilla. Only a plant whose rule lists one (`grass`) is looked for in it.
GRASS = {f"minecraft:{b}" for b in ("short_grass", "tall_grass", "short_dry_grass", "tall_dry_grass")}


def full(b): return b if ":" in b else "minecraft:" + b


def blocks(node, weight=1.0, out=None):
    """{block: share} of a feature's block provider."""
    out = collections.Counter() if out is None else out
    if isinstance(node, dict):
        if isinstance(node.get("entries"), list) and node["entries"] and "weight" in node["entries"][0]:
            total = sum(e["weight"] for e in node["entries"])
            for e in node["entries"]: blocks(e["data"], weight * e["weight"] / total, out)
        elif "Name" in node: out[full(node["Name"])] += weight
        else:
            for v in node.values(): blocks(v, weight, out)
    elif isinstance(node, list):
        for v in node: blocks(v, weight / len(node), out)
    return out


def title(name):
    name = name.split(" (")[0]
    return " ".join(w if w in ("of", "the") else w[0].upper() + w[1:] for w in name.split())


def named(rule, name, latin):
    if "name" in rule: return rule["name"]
    part = rule.get("parts", {}).get(latin.split()[0], rule["part"])
    name = title(name)
    # "Yaupon Holly Leaves", but not "Bilberry Berries"
    if part == "Berries" and name.lower().endswith("berry"): return name[:-1] + "ies"
    if part == "Root" and name.lower().endswith("root"): return name
    return f"{name} {part}"


def main():
    rules = yaml.safe_load((HERE / "uses.yaml").read_text())
    P, seen = db.plants(), set()

    def use(p):
        latin = p.get("latin") or ""
        for item, r in rules.items():
            for g in r.get("genera", []):
                if latin == g or latin.split(" ")[0] == g:
                    seen.add(g)
                    if latin not in r.get("not", []): return item
            if p["form"] in r.get("forms", []): return item
        return None

    parts, regions, report = [], {}, []

    def part(item, name, latin):
        e = {"item": item, "name": name, "latin": latin}
        if e not in parts: parts.append(e)
        return parts.index(e)

    everywhere = {}
    for item, r in rules.items():
        for b, (name, latin) in r.get("blocks", {}).items(): everywhere[b] = [[1, part(item, named(r, name, latin), latin)]]
    for eco, e in sorted(db.ecoregions().items()):
        by = collections.defaultdict(collections.Counter)
        for layer in LAYERS:
            for pid, w in (e.get(layer) or {}).items():
                p = P[pid]
                if p["kind"] not in ("ground", "cactus"): continue
                item = use(p)
                key = -1 if item is None else part(item, named(rules[item], p["name"], p["latin"]), p["latin"])
                for b, share in blocks(p["feature"]).items():
                    by[b][-1 if b in GRASS and not (item and b in rules[item].get("grass", [])) else key] += w * share
        table = {}
        for b, c in by.items():
            useful = {k: w for k, w in c.items() if k >= 0}
            if not useful:
                if b in everywhere: table[b] = everywhere[b]     # a block that always is one plant stays that plant
                continue
            total = sum(c.values())
            row = {k: max(w / total, LEAST) for k, w in useful.items()}
            rest = max(0, 1 - sum(row.values())) if c[-1] else 0
            table[b] = [[round(w * 100), k] for k, w in sorted(row.items())] + ([[round(rest * 100), -1]] if rest > 0 else [])
            report += [(eco, e["name"], b, parts[k]["name"], row[k]) for k in row]
        table = {b: rows for b, rows in table.items() if everywhere.get(b) != rows}
        if table: regions[str(eco)] = table
    unused = [g for r in rules.values() for g in r.get("genera", []) if g not in seen]
    if unused: raise SystemExit(f"uses.yaml: no plant in the database matches {unused}")
    amounts = {item: {"amount": r["amount"], "water": bool(r.get("water"))} for item, r in rules.items()}
    OUT.write_text(json.dumps({"items": amounts, "parts": parts, "everywhere": everywhere, "regions": regions}, separators=(",", ":")) + "\n")
    print(f"wrote {OUT.name}: {len(parts)} plant parts, {len(regions)} of {len(db.ecoregions())} ecoregions")
    if "--report" in sys.argv:
        for r in report: print("%s %s | %s | %s | %.0f%%" % (r[0], r[1], r[2], r[3], r[4] * 100))
        c = collections.Counter(i for eco in regions.values() for i in {parts[k]["item"] for rows in eco.values() for _, k in rows if k >= 0})
        print("ecoregions by item, besides the blocks that are the same everywhere:", dict(c))


if __name__ == "__main__":
    main()
