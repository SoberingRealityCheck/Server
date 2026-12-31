#!/usr/bin/env python3
"""Find crafting-table recipes that get in each other's way, from the mods and datapacks alone (no game needed).

usage: recipe_check.py MODS_DIR PACKS_DIR [--game SERVER_JAR] [--json OUT]

Conflict:  one grid of items fits two recipes with different results. The game takes the first and the other can't be made.
Twin:      two recipes give the same result from the same grid. Harmless, but the recipe book shows both.
Run it on experiments/playable/assemble.py's server/mods and server/packs after adding a mod or a recipe. Exits 1 on conflicts.
Recipes of our own stations (elysium-crafting) only meet others of the same station: the crafting table doesn't take them.
Follows data load order: the game, then mods by file name, then packs by name; tags add up and recipes replace each other by id.
"""
import argparse, collections, io, itertools, json, pathlib, re, sys, zipfile

CRAFTING = ("minecraft:crafting_shaped", "minecraft:crafting_shapeless")
# Recipe book page -> the station it belongs to, as in elysium-crafting's Station.java.
PAGES = {"crafting": "Crafting Table", **dict.fromkeys(("machines", "contraptions", "logistics", "building", "parts"), "Engineering Bench"),
         **dict.fromkeys(("airships", "flight"), "Aviation Station"), **dict.fromkeys(("mechs", "mech_gear", "vehicles"), "Mech Workshop")}


class Folder:
    def __init__(self, root): self.root = root
    def namelist(self): return [p.relative_to(self.root).as_posix() for p in self.root.rglob("*") if p.is_file()]
    def read(self, name): return (self.root / name).read_bytes()


def layers(path):
    """A jar and the jars inside it, inner ones first."""
    z = Folder(path) if path.is_dir() else zipfile.ZipFile(path)
    def inner(z, name):
        for n in z.namelist():
            if n.startswith("META-INF/jars/") and n.endswith(".jar"):
                yield from inner(zipfile.ZipFile(io.BytesIO(z.read(n))), name)
        yield name, z
    yield from inner(z, path.name)


def full(i): return i if ":" in i else "minecraft:" + i


class Data:
    def __init__(self, game, mods, packs):
        self.recipes, self.tags, self.origin = {}, collections.defaultdict(list), {}
        self.stations = {}
        self.items, self.mods = set(), {"minecraft", "fabricloader", "java"}
        sources = [("vanilla", zipfile.ZipFile(game))]
        for folder in (mods, packs):
            for p in sorted(pathlib.Path(folder).iterdir()):
                sources += layers(p)
        for _, z in sources:
            if "fabric.mod.json" in z.namelist():
                try: about = json.loads(z.read("fabric.mod.json"), strict=False)
                except ValueError: continue
                self.mods |= {about["id"], *about.get("provides", [])}
        for name, z in sources:
            names = z.namelist()
            self.hide(z, names)
            roots = [""] + self.overlays(z, names)
            for root in roots:
                self.load(name, z, names, root)

    @staticmethod
    def overlays(z, names):
        """Datapack folders that a pack turns on for our game version."""
        if "pack.mcmeta" not in names: return []
        try: entries = json.loads(z.read("pack.mcmeta"), strict=False).get("overlays", {}).get("entries", [])
        except ValueError: return []
        return [e["directory"] + "/" for e in entries]

    def hide(self, z, names):
        """A pack's filter removes what the packs below it brought."""
        if "pack.mcmeta" not in names: return
        try: blocks = json.loads(z.read("pack.mcmeta"), strict=False).get("filter", {}).get("block", [])
        except ValueError: return
        for b in blocks:
            space, path = re.compile(b.get("namespace", "")), re.compile(b.get("path", ""))
            for kind, table in (("recipe", self.recipes), ("tags/item", self.tags)):
                for key in [k for k in table if space.search(k.split(":")[0]) and path.search(f"{kind}/{k.split(':', 1)[1]}.json")]:
                    del table[key]

    def allowed(self, conditions):
        def holds(c):
            kind = c.get("condition", c.get("type", "")).split(":")[-1]
            if kind in ("all_mods_loaded", "any_mods_loaded"):
                return (all if kind.startswith("all") else any)(m in self.mods for m in c["values"])
            if kind == "not": return not holds(c["value"])
            if kind == "and": return all(map(holds, c["values"]))
            if kind == "or": return any(map(holds, c["values"]))
            return True
        return all(map(holds, conditions or []))

    def station(self, key):
        """The table that makes a recipe."""
        return PAGES[self.stations[max((s for s in self.stations if key.startswith(s)), key=len, default="")]] if self.stations else PAGES["crafting"]

    def load(self, name, z, names, root):
        for n in names:
            if re.fullmatch(r"data/[^/]+/engineering/[^/]+\.json", n):
                self.stations.setdefault("", "crafting")
                self.stations |= {start: tab for tab, starts in json.loads(z.read(n)).items() for start in starts}
            m = re.fullmatch(re.escape(root) + r"data/([^/]+)/(recipe|tags/item)/(.+)\.json", n)
            if not m: continue
            key = f"{m[1]}:{m[3]}"
            try: d = json.loads(z.read(n), strict=False)
            except ValueError: print("unreadable:", name, n, file=sys.stderr); continue
            if m[2] == "recipe":
                if not self.allowed(d.get("fabric:load_conditions")): continue
                self.recipes[key], self.origin[key] = d, name
            else:
                if d.get("replace"): self.tags[key] = []
                self.tags[key] += [v if isinstance(v, str) else v["id"] for v in d["values"]]

    def tag(self, key, seen=()):
        if key in seen: return frozenset()
        out = set()
        for v in self.tags.get(key, []):
            out |= self.tag(full(v[1:]), (*seen, key)) if v[0] == "#" else {full(v)}
        return frozenset(out)

    def ingredient(self, i):
        if isinstance(i, list): return frozenset().union(*map(self.ingredient, i))
        if isinstance(i, dict):
            if "fabric:type" in i: 
                parts = i.get("base"), i.get("ingredients")
                return self.ingredient(next(p for p in parts if p is not None)) if any(p is not None for p in parts) else frozenset()
            i = i.get("item") or "#" + i["tag"]
        return self.tag(full(i[1:])) if i[0] == "#" else frozenset({full(i)})

    def grid(self, d):
        """(width, height, cells) of a shaped recipe, or (0, 0, items) of a shapeless one."""
        if d["type"].endswith("shapeless"):
            return 0, 0, tuple(self.ingredient(i) for i in d["ingredients"])
        rows = d["pattern"]
        while rows and not rows[0].strip(): rows = rows[1:]
        while rows and not rows[-1].strip(): rows = rows[:-1]
        wide = max(map(len, rows)); rows = [r.ljust(wide) for r in rows]
        left = min(len(r) - len(r.lstrip()) for r in rows if r.strip()); right = max(len(r.rstrip()) for r in rows)
        rows = [r[left:right] for r in rows]
        key = {k: self.ingredient(v) for k, v in d["key"].items()}
        return right - left, len(rows), tuple(key[c] if c != " " else None for r in rows for c in r)


def mirrored(w, h, cells): return tuple(cells[y * w + (w - 1 - x)] for y in range(h) for x in range(w))


def pairing(a, b):
    """A way to fill both lists of ingredients with the same items, or None."""
    match = {}
    def place(i, seen):
        for j, other in enumerate(b):
            if j not in seen and a[i] & other:
                seen.add(j)
                if j not in match or place(match[j], seen):
                    match[j] = i
                    return True
        return False
    if len(a) != len(b) or not all(place(i, set()) for i in range(len(a))): return None
    return [a[i] & b[j] for j, i in sorted(match.items())]


def meet(a, b):
    (wa, ha, ca), (wb, hb, cb) = a, b
    if wa and wb:
        if (wa, ha) != (wb, hb): return None
        for other in (cb, mirrored(wb, hb, cb)):
            if all((x is None) == (y is None) and (x is None or x & y) for x, y in zip(ca, other)):
                return [x & y for x, y in zip(ca, other) if x is not None]
        return None
    return pairing([c for c in ca if c is not None], [c for c in cb if c is not None])


def result(d):
    r = d["result"]
    return (full(r), 1, "") if isinstance(r, str) else (full(r["id"]), r.get("count", 1), json.dumps(r.get("components", ""), sort_keys=True))


def check(data):
    crafting = {}
    for key, d in data.recipes.items():
        if full(d.get("type", "")) in CRAFTING and not key.startswith("debug:"):
            crafting[key] = data.grid(d)
    crafting = {k: g for k, g in crafting.items() if all(c is None or c for c in g[2])}
    size = collections.defaultdict(list)
    for key, g in sorted(crafting.items()): size[sum(c is not None for c in g[2])].append(key)
    conflicts, twins = [], []
    for keys in size.values():
        # Two recipes can only meet if they share an item, so compare those alone.
        using = collections.defaultdict(set)
        for k in keys:
            for item in frozenset().union(*(c for c in crafting[k][2] if c)): using[item].add(k)
        pairs = set()
        for k in keys:
            rarest = min((c for c in crafting[k][2] if c), key=lambda c: sum(len(using[i]) for i in c))
            here = data.station(k)
            for item in rarest: pairs |= {tuple(sorted((k, o))) for o in using[item] if o != k and data.station(o) == here}
        for a, b in sorted(pairs):
            both = meet(crafting[a], crafting[b])
            if both: (twins if result(data.recipes[a]) == result(data.recipes[b]) else conflicts).append((a, b, both))
    return crafting, conflicts, twins


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("mods"); ap.add_argument("packs")
    ap.add_argument("--game", default="/opt/mc/bundle/META-INF/versions/26.2/server-26.2.jar")
    ap.add_argument("--json")
    a = ap.parse_args()
    data = Data(a.game, a.mods, a.packs)
    crafting, conflicts, twins = check(data)
    def show(k):
        r = result(data.recipes[k])
        return f"{k} -> {r[1]} {r[0]}{' +data' if r[2] not in ('', chr(34) * 2) else ''} [{data.origin[k][:18]}]"
    for title, found in (("CONFLICT", conflicts), ("TWIN", twins)):
        for x, y, both in found:
            print(title, show(x), "|", show(y), "|", " + ".join(f"{min(c)}{'(' + str(len(c)) + ')' if len(c) > 1 else ''}" for c in sorted(set(both), key=min)))
    print(f"{len(crafting)} crafting recipes, {dict(collections.Counter(map(data.station, crafting)))}, {len(conflicts)} conflicts, {len(twins)} twins")
    if a.json:
        pathlib.Path(a.json).write_text(json.dumps([{"a": x, "b": y, "items": [sorted(c) for c in both]} for x, y, both in conflicts], indent=1))
    return 1 if conflicts else 0


if __name__ == "__main__":
    sys.exit(main())
