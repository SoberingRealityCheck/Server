#!/usr/bin/env python3
"""Find ways to make money out of nothing: buy from one villager, craft, smelt or not, and sell to the same or another for more.

usage: trade_check.py MODS_DIR PACKS_DIR [--game SERVER_JAR] [--of ID_START] [--all]

Works out the least that each item costs in Obols (emeralds) when everything is bought from villagers, through crafting, smelting, cutting
and Create's machines, and then looks at every trade that pays Obols. Exits 1 if one pays more than its goods cost.
Run it on experiments/playable/assemble.py's server/mods and server/packs after adding or changing a trade. --of elysium_mounts: shows
only loops that pass through a trade whose id starts so. --all also lists what every trade that pays asks and costs.
Trades are taken as written: a villager's discounts after trouble (Hero of the Village, cures) come on top.
"""
import argparse, json, math, re, sys
import recipe_check
from recipe_check import full, layers

MONEY = "minecraft:emerald"


class Data(recipe_check.Data):
    def __init__(self, *a):
        self.trades, self.sets, self.trade_tags = {}, {}, {}
        super().__init__(*a)

    def hide(self, z, names):
        super().hide(z, names)
        if "pack.mcmeta" not in names: return
        try: blocks = json.loads(z.read("pack.mcmeta"), strict=False).get("filter", {}).get("block", [])
        except ValueError: return
        for b in blocks:
            for kind, table in (("villager_trade", self.trades), ("trade_set", self.sets), ("tags/villager_trade", self.trade_tags)):
                for key in [k for k in table if re.search(b.get("namespace", ""), k.split(":")[0]) and re.search(b.get("path", ""), f"{kind}/{k.split(':', 1)[1]}.json")]: del table[key]

    def load(self, name, z, names, root):
        super().load(name, z, names, root)
        for n in names:
            m = re.fullmatch(re.escape(root) + r"data/([^/]+)/(villager_trade|trade_set|tags/villager_trade)/(.+)\.json", n)
            if not m: continue
            key, d = f"{m[1]}:{m[3]}", json.loads(z.read(n), strict=False)
            if m[2] == "villager_trade": self.trades[key] = d
            elif m[2] == "trade_set": self.sets[key] = d
            else: self.trade_tags[key] = ([] if d.get("replace") else self.trade_tags.get(key, [])) + [v if isinstance(v, str) else v["id"] for v in d["values"]]

    def offered(self):
        """The trades that some villager can have."""
        def names(v):
            if isinstance(v, list): return {n for x in v for n in names(x)}
            return {n for x in self.trade_tags.get(full(v[1:]), []) for n in names(x)} if v.startswith("#") else {full(v)}
        return {n: self.trades[n] for s in self.sets.values() for n in names(s["trades"]) if n in self.trades}


def number(n, most):
    """A count, or the most or least of one that varies."""
    if isinstance(n, (int, float)): return n
    if "value" in n: return number(n["value"], most)
    found = [number(n[k], most) for k in (("max", "max_inclusive") if most else ("min", "min_inclusive")) if k in n]
    return found[0] if found else 64 if most else 1


def thing(stack):
    """What a stack is. With components of its own it is another thing than the plain item."""
    own = stack.get("components")
    return full(stack["id"]) + (" " + json.dumps(own, sort_keys=True) if own else "")


def ways(data):
    """(what comes out, how many, [(any of these, how many)], by what)"""
    for key, d in data.recipes.items():
        kind = d["type"].split(":")[-1]
        try:
            if d["type"] in recipe_check.CRAFTING: needs = [(c, 1) for c in data.grid(d)[2] if c]
            elif "ingredients" in d: needs = [(data.ingredient(i), i.get("amount", i.get("count", 1)) if isinstance(i, dict) and "fluid" not in str(i.get("type", "")) else 1) for i in d["ingredients"]]
            elif "ingredient" in d: needs = [(data.ingredient(d["ingredient"]), 1)]
            else: continue
            if kind == "sequenced_assembly" or not needs: continue
            outs = d.get("results") or [d["result"]]
            for o in outs:
                o = {"id": o} if isinstance(o, str) else o
                if "id" not in o: continue
                yield thing(o), o.get("count", 1) * o.get("chance", 1), needs, key
        except (KeyError, TypeError, StopIteration, AttributeError): continue


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("mods"); ap.add_argument("packs"); ap.add_argument("--game", default="/opt/mc/minecraft-client.jar")
    ap.add_argument("--of", default=""); ap.add_argument("--all", action="store_true")
    a = ap.parse_args()
    data = Data(a.game, a.mods, a.packs)
    offers = data.offered()
    steps, pays = list(ways(data)), []
    for key, t in offers.items():
        needs = [(frozenset({thing(w)}), number(w.get("count", 1), False)) for w in (t["wants"], t.get("additional_wants")) if w]
        gives, n = thing(t["gives"]), number(t["gives"].get("count", 1), True)
        if t.get("given_item_modifiers"): gives += " (made up)"
        if gives == MONEY: pays.append((key, n, needs))
        else: steps.append((gives, n, needs, key))
    cost, by = {MONEY: 1.0}, {}
    def price(needs):
        total = 0
        for any_of, n in needs:
            best = min((cost.get(i, math.inf) for i in any_of), default=math.inf)
            total += best * n
        return total
    for _ in range(60):
        changed = False
        for out, n, needs, key in steps:
            if out == MONEY or not n: continue
            c = price(needs) / n
            if c < cost.get(out, math.inf) - 1e-9: cost[out], by[out], changed = c, (key, needs), True
        if not changed: break
    else: print("prices did not settle: some recipes make more of a thing than goes in")
    def path(i, seen=()):
        if i not in by or i in seen: return []
        key, needs = by[i]
        return [x for any_of, _ in needs for x in path(min(any_of, key=lambda j: cost.get(j, math.inf)), (*seen, i))] + [key]
    bad = 0
    for key, n, needs in sorted(pays):
        c = price(needs)
        how = [x for any_of, _ in needs for x in path(min(any_of, key=lambda j: cost.get(j, math.inf), default=""))]
        mine = not a.of or any(x.startswith(a.of) for x in [key, *how])
        if c < n - 1e-6 and mine:
            bad += 1
            print(f"LOOP {key}: {' + '.join(f'{k} {min(s)}' for s, k in needs)} costs {c:.3f}, pays {n}, by way of {', '.join(how)}")
        elif a.all and mine: print(f"ok   {key}: {' + '.join(f'{k} {min(s)}' for s, k in needs)} costs {c:.3f}, pays {n}")
    print(f"{len(offers)} trades, {len(pays)} of them pay, {bad} loops")
    sys.exit(bool(bad))


if __name__ == "__main__": main()
