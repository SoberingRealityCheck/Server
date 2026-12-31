"""Every tree is made of its own wood, where the pack has it (db/woods.yaml).

    python3 variants/woods.py check JARS...    lists the plants whose blocks are another wood's, and the genera without a wood
    python3 variants/woods.py fix JARS...      rewrites them: inline trees in db/plants/*.yaml, models in elysium-flora/tools/*.py
                                               (then rebuild: experiments/earth/tools/rebuild.sh)
JARS as for biome_variants.py, elysium_flora.jar last. biome_variants.py runs the check on every build.
"""
import collections, functools, glob, gzip, os, re, sys
import yaml
import db, render

HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.join(HERE, "..", "..", "elysium-flora", "tools")
DEAD = {"biomesoplenty:dead_log", "biomesoplenty:dead_wood", "elysium_flora:thin_dead_log"}     # standing dead wood, any species
WOODY = re.compile(r"_(log|wood)$")


@functools.cache
def woods():
    out = yaml.safe_load(open(os.path.join(HERE, "db", "woods.yaml")))
    genera = [g for w in out.values() for g in w["genera"]]
    if twice := {g for g in genera if genera.count(g) > 1}: raise SystemExit(f"woods.yaml: in two woods: {', '.join(sorted(twice))}")
    return out


def fits(pid, block):
    """Whether a leaf block is of the plant's own wood; any is for a plant the pack has no wood for."""
    w = of(db.plants()[pid].get("latin"))
    return not w or "leaves" not in w or block in w["leaves"]


def thin(log): return "elysium_flora:thin_" + log.split(":")[1]


def of(latin):
    """The wood of a species by its name or its genus, or None where the pack has none."""
    names = (latin or "").split(" "); genus, species = names[0], " ".join(names[:2])
    return next((w for w in woods().values() if species in w.get("species", ())), None) or next((w for w in woods().values() if genus in w["genera"]), None)


@functools.cache
def accents():
    """Second leaf blocks that are no leaves of the tree's own: blossom, dead needles and fronds, monarch butterflies."""
    with open(os.path.join(HERE, "db", "seasons", "tree_bloom.yaml"), encoding="utf-8") as f: trees = yaml.safe_load(f)
    return {t["block"] for t in trees.values()} | {"biomesoplenty:yellow_autumn_leaves", "biomesoplenty:orange_autumn_leaves", "biomesoplenty:dead_leaves"}


def blocks(plant, src):
    """The wood and leaf blocks of a plant's tree. Empty for another mod's own tree, which is of a piece already."""
    found = set()

    def walk(node):
        if isinstance(node, dict):
            if isinstance(node.get("Name"), str): found.add(node["Name"])
            for k, v in node.items():
                if k == "data" and isinstance(v, str) and ":tree/" in v: found.update(src.structure_blocks(v))
                else: walk(v)
        elif isinstance(node, list):
            for v in node: walk(v)

    if plant["kind"] == "tree": walk(plant["feature"])
    elif plant["kind"] == "ref" and plant["feature"].startswith("elysium_flora:"): walk(src.get("configured_feature", plant["feature"]))
    return {b for b in found if WOODY.search(b)}, {b for b in found if b.endswith("_leaves")}


def wrong(plant, src):
    """What a plant's tree has of other woods: (logs, leaves)."""
    w = of(plant.get("latin"))
    if not w or plant["form"] not in db.WOODY: return set(), set()
    log, leaf = blocks(plant, src)
    good = {w["log"], *w.get("logs", ())}
    plain = lambda b: b.replace(":stripped_", ":").replace("_wood", "_log")
    good_thin = {thin(b).split(":")[1] for b in good}
    bad = {b for b in log - DEAD if plain(b) not in good and b.split(":")[1].replace("thin_stripped_", "thin_") not in good_thin}
    return bad, (leaf - set(w["leaves"]) - accents()) if "leaves" in w else set()


def problems(src):
    return {pid: bad for pid, e in db.plants().items() if any(bad := wrong(e, src))}


def check(src):
    bad = problems(src)
    if bad: raise SystemExit("these trees are made of another tree's wood or leaves (db/woods.yaml; woods.py fix rewrites them):\n" + "\n".join(
        f"  {pid} ({db.plants()[pid]['latin']}): {', '.join(sorted(a | b))}" for pid, (a, b) in bad.items()))


# ---- fix ------------------------------------------------------------------------------------------------------------
def distance(a, b): return sum((int(a[i:i + 2], 16) - int(b[i:i + 2], 16)) ** 2 for i in (1, 3, 5)) ** .5


def choose(pids, wood, leaves_of):
    """The leaf block of a wood on which these plants clash least with what grows beside them: neighbours on the same block
    share one colour, so each counts by how far its own colour is and how common it is."""
    P = db.plants(); cost = collections.Counter({b: i * 1e-6 for i, b in enumerate(wood["leaves"])})
    for eco in db.ecoregions().values():
        here = {p: w for L in ("trees", "shrubs") for p, w in (eco.get(L) or {}).items() if w > 0 and P[p].get("leaf")}
        total = sum(here.values()) or 1
        for pid in pids:
            for q, w in here.items():
                if pid not in here or q in pids: continue
                for b in leaves_of(q) & set(wood["leaves"]):
                    cost[b] += here[pid] * w / total ** 2 * (distance(P[pid]["leaf"], P[q]["leaf"]) + 60 * (P[pid]["evergreen"] != P[q]["evergreen"]))
    return min(wood["leaves"], key=lambda b: cost[b])


def fix(src, leaves_of):
    P = db.plants(); bad = problems(src); text = {}
    read = lambda f: text.setdefault(f, open(f, encoding="utf-8").read())
    short = lambda b: b.removeprefix("minecraft:")
    # inline trees
    for pid, (logs, leaves) in bad.items():
        if P[pid]["kind"] != "tree": continue
        w = of(P[pid]["latin"]); f = os.path.join(HERE, "db", "plants", P[pid]["file"])
        entry = re.compile(rf"(?ms)^{pid}:.*?(?=^\S|\Z)"); body = entry.search(read(f)).group(0); new = body
        def tree(m):
            log = m.group(1); leaf = m.group(2)
            if logs: log = short(w["log"].replace(":", ":stripped_") if "stripped_" in log and "cherry" not in w["log"] else w["log"])
            if leaves: leaf = short(choose([pid], w, leaves_of))
            return f'tree("{log}", "{leaf}"'
        new = re.sub(r'tree\("([^"]+)", "([^"]+)"', tree, new)
        new = re.sub(r"(?m)^  stand_in: [^\n]*(leaves|log|trunk|spruce|oak)[^\n]*\n", "", new, flags=re.I)     # no longer a stand-in
        text[f] = text[f].replace(body, new); print(f"{pid}: {re.search('tree.*?leaves', body).group(0)}  ->  {re.search('tree.*?leaves', new).group(0)}")
    # models: one function each, shared by several plants
    users = collections.defaultdict(list)
    models = set()
    for f in sorted(glob.glob(os.path.join(TOOLS, "*trees*.py"))): models |= set(re.findall(r"(?m)^def (\w+)\(form, seed\)", read(f)))
    for pid, e in P.items():
        if e["kind"] != "ref" or not e["feature"].startswith("elysium_flora:"): continue
        name = e["feature"].split(":")[1]
        while name and name not in models: name = name.rpartition("_")[0]
        if name: users[name].append(pid)
    for f in sorted(text):
        if not f.endswith(".py"): continue
        for m in re.finditer(r"(?ms)^def (\w+)\(form, seed\):\n(.*?)(?=^\S)", text[f]):
            name, body = m.groups(); latin = re.search(r'"""([A-Z][a-z]+ [a-z]+)', body)
            w = of(latin.group(1)) if latin else None
            t = re.search(r'Tree\("([^"]+)", "([^"]+)", "([^"]+)"', body)
            if not w or not t: continue
            log, twig, leaf = t.groups(); good = {w["log"], *w.get("logs", ())}
            if log.replace(":stripped_", ":") not in good: log = w["log"]
            if log.split(":")[1] == w["log"].split(":")[1]: log = w["log"]          # one mod's cypress, not two
            twig = thin(log.replace("stripped_", ""))
            if "leaves" in w and leaf not in w["leaves"]: leaf = choose(users[name] or [], w, leaves_of)
            new = f'Tree("{log}", "{twig}", "{leaf}"'
            if new != t.group(0): text[f] = text[f].replace(m.group(0), m.group(0).replace(t.group(0), new)); print(f"{name}: {t.group(0)[5:]}  ->  {new[5:]}")
    for f, s in text.items():
        with open(f, "w", encoding="utf-8") as out: out.write(s)


def main():
    import biome_variants as bv
    src = bv.Sources(*sys.argv[2:])
    if sys.argv[1] == "fix": fix(src, bv.leaf_blocks(src)); return
    bad = problems(src)
    for pid, (a, b) in bad.items(): print(f"{db.plants()[pid]['file'][:-5]}: {pid} ({db.plants()[pid]['latin']}): {', '.join(sorted(a | b))}")
    print(f"{len(bad)} plants on another tree's wood or leaves")
    none = collections.defaultdict(set); used = {p for e in db.ecoregions().values() for L in ("trees", "shrubs") for p, w in (e.get(L) or {}).items() if w > 0}
    for pid in used:
        e = db.plants()[pid]
        if e["form"] == "tree" and not of(e.get("latin")) and "latin" in e: none[e["latin"].split(" ")[0]].add(pid)
    print("no wood of their own:", "; ".join(f"{g} ({', '.join(sorted(p))})" for g, p in sorted(none.items())))


if __name__ == "__main__": main()
