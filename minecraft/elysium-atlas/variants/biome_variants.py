"""Regional biome variants: definitions and generator.

A variant is a child of a parent biome in one or more region units (regions.py: one per ecoregion). It inherits
everything from its parent at runtime (tags, spawns, carvers, features after every mod's changes, surface rules,
key and list checks; see Variants.java). It declares only what differs: colours and effects, attributes, and a
feature patch. Temperature, downfall and precipitation are always the atlas biome's, so seasons and snow behave
the same.

Two sources, in order of precedence for a (unit, atlas biome) pair:
  VARIANTS below       hand-written variants
  db/ecoregions/*.yaml per-ecoregion species lists (the plant and ecoregion database, db/README.md): the parent's
                       plants replaced by the ecoregion's species, and grass, foliage and leaf colours derived
                       from those species. Ecoregions without an entry keep the atlas biome unchanged.
Data: data/unit_biomes.json and data/ecoregions.json (bake/bake_regions.py).

  python3 variants/biome_variants.py SERVER_JAR TERRALITH_JAR      # writes src/main/resources/...
  python3 variants/biome_variants.py SERVER_JAR TERRALITH_JAR --check

Feature patch: "remove" names placed features of the parent; "add" names placed features (existing ones are
copied under elysium:variant/<namespace>/<path>), appended to the step so feature order stays acyclic.
"""
import collections, functools, colorsys, glob, importlib.util, json, math, os, re, shutil, sys, zipfile, gzip

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources")
sys.path.insert(0, HERE)
from regions import REGIONS, unit_names, profile_id
import db, seasons, woods
BARE = 0x7a6c5c     # leafless crowns read as grey-brown twigs until leaf blocks can be swapped out (art direction ask 2)

FOREST_ATTRS = "minecraft:forest"   # plain overworld sky, fog and music, for variants of stylized parents
CLIMATE = ("temperature", "downfall", "has_precipitation", "temperature_modifier")
# Snowy forest and plain parents freeze the ground at generation and season mods treat them as always cold, so in
# regions whose snow is seasonal (region_climate winter: snow) they kept snow through mid-summer (region pass,
# Middle Rockies, 2026-12-22). Their variants get a cool temperature (above taiga, to offset altitude cooling); the season mod brings the winter snow (Ecliptic lowers it by up to
# 0.45 in deep winter, under the 0.15 snow line).
# Peaks, slopes, glaciers, ice and treeline biomes keep their own cold.
SEASONAL_SNOW = re.compile(r"snowy_(coniferous_forest|fir_clearing|plains|taiga|maple_forest|maple_woods|hemlock_forest|"
                           r"old_growth_pine_taiga|dying_forest|dying_mixed_forest|shield)$|wintry_(forest|lowlands)$|:grove$|:muskeg$")
SEASONAL_TEMP = 0.4   # vanilla cools 0.00125 per block above y 80; 0.4 keeps summer snow-free to about y 280 (~4,000 m at 18.75 m/block)
MIN_SHARE = 0.003                   # atlas biome share of a unit that gets a variant
MIN_CELLS = 12
# Mod biomes that paint orange sand, or coarse dirt and bare granite. Outside deserts (WWF biome 13) they are rebuilt
# on plains, however rare (savanna gets Terralith's dirt-path ribbons), unless the region's own `rebase` says otherwise.
DESERT = 13
BARE_OUTSIDE_DESERT = {"biomesoplenty:lush_desert": "minecraft:plains", "biomesoplenty:lush_savanna": "minecraft:plains",
                       "terralith:hot_shrubland": "minecraft:plains"}
TREES_PER_CHUNK_AT_FULL_COVER = 12.0
TREE_COUNT_CAP = 30.0                # parent tree counts above this are attempts thinned by filters (Terralith dark forest: 155)
# default tree and shrub cover by WWF habitat type (Ecoregions 2017 BIOME_NUM), when a profile gives none
TREE_COVER = {1: 0.8, 2: 0.5, 3: 0.6, 4: 0.6, 5: 0.6, 6: 0.5, 7: 0.25, 8: 0.15, 9: 0.15, 10: 0.15, 11: 0.03, 12: 0.35, 13: 0.05, 14: 0.6}
SHRUB_COVER = {7: 0.1, 8: 0.05, 10: 0.1, 12: 0.3, 13: 0.15}
GENERATED_DIRS = ("data/elysium/worldgen/biome/eco", "data/elysium/worldgen/noise/surface", "data/elysium/worldgen/placed_feature/flora",
                  "data/elysium/worldgen/configured_feature/flora", "data/elysium/worldgen/configured_feature/plant",
                  "data/elysium/worldgen/placed_feature/micro", "data/elysium/worldgen/configured_feature/micro")

VARIANTS = {}     # hand-written variants; none since the ecoregion database took over (slice-9)
# plant id -> (kind, feature or feature id, sapling, look), from the database
PLANT_DB = db.plants()
PLANTS = {k: (e["kind"], e["feature"], e.get("sapling"), e.get("look", e["name"])) for k, e in db.plants().items()}


# Leaf blocks a species' tree used to place, as {plant: [blocks]}. Land made then still holds them, so its regions keep the colours
# they had: two_ages() lays the blocks trees place now beside those. Add a plant when its leaves change; never take one out.
OLD_LEAVES = json.load(open(os.path.join(HERE, "data", "old_leaves.json")))


def two_ages(eid, prof, leaves_of):
    """Season palettes, leaf colours and evergreen leaf blocks of a region, and the species whose leaf block moves. Every block the
    region's trees ever held keeps the colour it had with those trees; only blocks new to the region get theirs from today's."""
    P = db.plants()
    def look(leaves, choices=None):
        spal, tropical, moves = seasons.palettes(eid, prof, leaves, choices)
        here = lambda p: {moves[p][1]} if p in moves else leaves(p)
        return spal, tropical, moves, db.colours(prof, here), db.evergreen_blocks(prof, here), here
    then = look(lambda p: set(OLD_LEAVES[p]) if p in OLD_LEAVES else leaves_of(p))
    now = look(leaves_of, lambda p: (woods.of(P[p].get("latin")) or {}).get("leaves"))
    spal, hexes, ever = {**now[0], **then[0]}, {**now[3][2], **then[3][2]}, set(then[4])
    here = {p: w for L in ("trees", "shrubs") + tuple(db.TINT_LAYERS) for p, w in (prof.get(L) or {}).items() if w > 0 and P[p].get("leaf")}
    for b in set(now[3][2]) - set(then[3][2]):
        if b in now[4]: ever.add(b)
        # the region's hand-authored palette follows its trees to their new block
        came = collections.Counter()
        for p, w in here.items():
            if b in now[5](p):
                for old in then[5](p): came[old] += w
        old = came.most_common(1)[0][0] if came else None
        if old in seasons.hand_blocks(eid) and old in then[0] and b not in seasons.hand_blocks(eid): spal[b] = then[0][old]
    return spal, now[1], now[2], (*now[3][:2], hexes), ever


def leaf_blocks(src):
    """plant id -> the leaf blocks its tree feature places (following references into vanilla and mod features)."""
    memo = {}

    def walk(node, seen, out):
        if isinstance(node, dict):
            n = node.get("Name")
            if isinstance(n, str) and (n.endswith("_leaves") or db.TINTED_BLOCK.fullmatch(n)): out.add(n)
            for k, v in node.items():
                if k == "feature" and isinstance(v, str): ref(v, seen, out)
                elif k == "data" and isinstance(v, str) and ":tree/" in v: out.update(src.leaves_in_structure(v))   # template_tree
                else: walk(v, seen, out)
        elif isinstance(node, list):
            for v in node: walk(v, seen, out)

    def ref(ident, seen, out):
        if ident in seen: return
        seen.add(ident)
        for kind in ("configured_feature", "placed_feature"):
            try: walk(src.get(kind, ident), seen, out); return
            except SystemExit: pass
        if ident.startswith("elysium_flora:"):      # without it these trees would silently lose their leaf colours
            raise SystemExit(f"no feature {ident}: give overrides/mods/elysium_flora.jar as one of the jars")

    def of(pid):
        if pid not in memo:
            kind, feat = PLANTS[pid][:2]; out = set()
            if kind == "ref": ref(feat, set(), out)
            elif kind == "tree": walk(feat, set(), out)
            elif kind == "ground": walk(feat, set(), out); out = {n for n in out if db.TINTED_BLOCK.fullmatch(n)}
            memo[pid] = out
        return memo[pid]
    return of


class Sources:
    def __init__(self, *jars): self.z = [zipfile.ZipFile(j) for j in jars]
    def leaves_in_structure(self, ident):
        return {b for b in self.structure_blocks(ident) if b.endswith("leaves")}

    @functools.cache
    def structure_blocks(self, ident):
        """Leaf and wood block ids named in a structure template's palette."""
        ns, path = ident.split(":")
        for z in reversed(self.z):
            try: raw = gzip.decompress(z.read(f"data/{ns}/structure/{path}.nbt"))
            except KeyError: continue
            return {m.decode() for m in re.findall(rb"[a-z_]+:[a-z_]*(?:leaves|log|wood)(?![a-z_])", raw)}
        raise SystemExit(f"no structure {ident} in the given jars")

    def get(self, kind, ident):
        ns, path = ident.split(":")
        for z in reversed(self.z):      # later jars win, as in game: Terralith replaces vanilla biomes such as grove
            try: return json.loads(z.read(f"data/{ns}/worldgen/{kind}/{path}.json"))
            except KeyError: pass
        raise SystemExit(f"no {kind} {ident} in the given jars")

    def versions(self, kind, ident):
        """Every jar's own version of a file, the winning one last."""
        ns, path = ident.split(":"); name = f"data/{ns}/worldgen/{kind}/{path}.json"
        return [json.loads(z.read(name)) for z in self.z if name in z.namelist()]


def wrapped(ident):
    ns, path = ident.split(":"); return f"elysium:variant/{ns}/{path}"


# ---------------------------------------------------------------- parent plants
PLANT_BLOCKS = {f"minecraft:{b}" for b in (
    "short_grass tall_grass fern large_fern dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip "
    "pink_tulip oxeye_daisy cornflower lily_of_the_valley sunflower lilac rose_bush peony torchflower pink_petals wildflowers "
    "leaf_litter bush firefly_bush short_dry_grass tall_dry_grass dead_bush cactus cactus_flower bamboo pitcher_plant "
    "open_eyeblossom closed_eyeblossom").split()}


# the flora mods' plant blocks, by name: their flowers, grasses, bushes and the like
MOD_PLANT = re.compile(r"^(biomesoplenty|wilderwild|terrestria):.*(grass|flower|bloom|bush|fern|petal|lily|rose|tulip|daisy|clover|sprout|"
                       r"lavender|goldenrod|oats|cattail|reed|weed|thistle|pear|cactus|agave|yucca|paintbrush|marigold|phlox|lantana|datura|"
                       r"tumbleweed|shrub|bramble|sprout|dune|moss|seed|lupine|aster|violet|poppy|iris|orchid|hydrangea|wildflower)")


class Plants:
    """Which of a parent's placed features are plants, and how many trees per chunk they make."""
    def __init__(self, src): self.src = src; self.memo = {}

    def _walk(self, node, seen):
        """(is_plant, has_tree) for a configured feature JSON fragment."""
        plant = tree = False
        if isinstance(node, dict):
            t = node.get("type")
            if t in ("minecraft:tree", "minecraft:fallen_tree", "minecraft:bamboo"): plant = True; tree = t == "minecraft:tree"
            elif isinstance(t, str) and "tree" in t:                     # the mods' own tree feature types
                plant = True; tree = "fallen" not in t
            n = node.get("Name")
            if n in PLANT_BLOCKS or (isinstance(n, str) and MOD_PLANT.match(n)): plant = True
            for k, v in node.items():
                if k == "feature" and isinstance(v, str):
                    p, tr = self.placed_ref(v, seen); plant |= p; tree |= tr
                else:
                    p, tr = self._walk(v, seen); plant |= p; tree |= tr
        elif isinstance(node, list):
            for v in node: p, tr = self._walk(v, seen); plant |= p; tree |= tr
        return plant, tree

    def placed_ref(self, ident, seen):
        """A "feature" string inside a configured feature names a placed feature; inside a placed one a configured."""
        if ident in seen: return False, False
        seen = seen | {ident}
        for kind in ("placed_feature", "configured_feature"):
            try: j = self.src.get(kind, ident)
            except SystemExit: continue
            if kind == "placed_feature":
                return self.configured(j["feature"], seen) if isinstance(j["feature"], str) else self._walk(j["feature"], seen)
            return self._walk(j, seen)
        return False, False

    def configured(self, ident, seen=frozenset()):
        if ident in self.memo: return self.memo[ident]
        try: r = self._walk(self.src.get("configured_feature", ident), seen | {ident})
        except SystemExit: r = (False, False)
        self.memo[ident] = r; return r

    def placed(self, ident):
        j = self.src.get("placed_feature", ident); f = j["feature"]
        plant, tree = self.configured(f) if isinstance(f, str) else self._walk(f, frozenset())
        return plant, tree, expected_count(j["placement"]) if tree else 0.0

    def of_biome(self, biome_json):
        """(plant feature ids in the parent, expected trees per chunk)."""
        ids, trees = [], 0.0
        for step in biome_json.get("features", []):
            for f in step:
                p, _, n = self.placed(f)
                if p: ids.append(f); trees += n
        return ids, min(trees, TREE_COUNT_CAP)


def _dist_mean(d):
    if isinstance(d, (int, float)): return float(d)
    t = d.get("type")
    if t == "minecraft:constant": return float(d["value"])
    if t == "minecraft:uniform": return (d["min_inclusive"] + d["max_inclusive"]) / 2
    if t == "minecraft:weighted_list":
        w = sum(e["weight"] for e in d["distribution"]); return sum(_dist_mean(e["data"]) * e["weight"] for e in d["distribution"]) / w
    if t in ("minecraft:clamped", "minecraft:clamped_normal"): return _dist_mean(d.get("source", d.get("mean", 1)))
    if t in ("minecraft:biased_to_bottom", "minecraft:very_biased_to_bottom"): return (d["min_inclusive"] + d["max_inclusive"]) / 3
    return 1.0


# the biome-info noise behind noise_based_count, as quantiles of a normal with sd 0.35 (assumed, not measured)
_BIOME_NOISE = [0.35 * __import__("statistics").NormalDist().inv_cdf((i + 0.5) / 64) for i in range(64)]


def expected_count(placement):
    """Mean placements per chunk. Successive noise_based_counts read the same smooth noise at nearly the same spot, so
    they are taken jointly: Terralith masks tree sizes with pairs of them (count where noise > -1, then where noise < -0.5)."""
    n = 1.0; nb = []
    for m in placement:
        t = m["type"]
        if t == "minecraft:count": n *= _dist_mean(m["count"])
        elif t == "minecraft:rarity_filter": n /= m["chance"]
        elif t == "minecraft:noise_threshold_count": n *= (m["above_noise"] + m["below_noise"]) / 2
        elif t == "minecraft:noise_based_count": nb.append((m.get("noise_offset", 0.0), m["noise_to_count_ratio"]))
        elif t == "minecraft:count_on_every_layer": n *= _dist_mean(m["count"])
    if nb:
        import math
        n *= sum(math.prod(max(0, math.ceil((v + o) * r)) for o, r in nb) for v in _BIOME_NOISE) / len(_BIOME_NOISE)
    return max(0.0, n)


# ---------------------------------------------------------------- colours
def rgb(h): return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))
def hexc(c): return "#%02x%02x%02x" % c



def palette(foliage, leaves, leaf_table, evergreen=frozenset()):
    """An ecoregion's leaf colours ({leaf block: hex}, the summer colour of that leaf type there, from its species) as
    (hue shift, saturation ratio, value ratio) against its foliage colour, so the season moves them too. Leaf blocks
    without a regional tint (pale oak, cherry, the mods' coloured leaves) are left out."""
    out = {}
    h0, s0, v0 = colorsys.rgb_to_hsv(*(x / 255 for x in rgb(foliage)))
    for b, c in sorted(leaves.items()):
        if b not in leaf_table: continue
        h, sat, v = colorsys.rgb_to_hsv(*(x / 255 for x in rgb(seasons.needles(b, c))))
        out[b] = [round((h - h0 + 0.5) % 1.0 - 0.5, 4), round(sat / s0, 4), round(v / v0, 4)] + ([1] if b in evergreen else [])
    return out


def shade(c, f):
    h, s, v = colorsys.rgb_to_hsv(*[x / 255 for x in c]); return tuple(int(round(x * 255)) for x in colorsys.hsv_to_rgb(h, s, max(0, min(1, v * f))))


# ---------------------------------------------------------------- flora features
LEVELS = [0, 0.05, 0.1, 0.2, 0.35, 0.5, 0.75, 1, 1.5, 2, 3, 4, 5, 6, 8, 10, 12, 15, 20, 25, 30, 40]


def level(x): return min(range(len(LEVELS)), key=lambda i: abs(LEVELS[i] - x))


DEFAULT_CROWN_AREA = 20.0   # blocks^2, for trees whose feature we can't read (other mods' features)
MAX_COVER = 0.95


def crown_area(name):
    """Crown footprint of one tree in blocks^2: the plant's crown_area, else pi*(r+0.5)^2 from its foliage placer."""
    e = PLANT_DB.get(name, {})
    if e.get("crown_area"): return float(e["crown_area"])
    def radius(o):
        if isinstance(o, dict):
            fp = o.get("foliage_placer")
            if isinstance(fp, dict) and "radius" in fp:
                r = fp["radius"]
                if isinstance(r, dict): r = (r.get("min_inclusive", r.get("value", 2)) + r.get("max_inclusive", r.get("value", 2))) / 2
                return float(r)
            for v in o.values():
                r = radius(v)
                if r is not None: return r
        elif isinstance(o, list):
            for v in o:
                r = radius(v)
                if r is not None: return r
        return None
    r = radius(PLANTS[name][1]) if PLANTS.get(name) and PLANTS[name][0] != "ref" else None
    return math.pi * (r + 0.5) ** 2 if r is not None else DEFAULT_CROWN_AREA


def mean_crown(trees):
    return sum(crown_area(p) * w for p, w in trees.items()) / (sum(trees.values()) or 1.0)


def trees_for_cover(area, cover):
    """Poisson crowns: N trees of mean crown area A leave a share exp(-N*A/256) of a chunk open, so cover C needs
    N = -ln(1-C) * 256 / A. Wide crowns need fewer trees than thin ones for the same cover."""
    return -math.log(1 - min(MAX_COVER, max(0.0, cover))) * 256.0 / area


def trees_per_chunk(trees, cover, patch=None):
    """Mean trees per chunk for a region without landscape zones. With tree patches the woods hold the cover (C / share
    inside them), and the result is the mean count that patch_gain scales back up."""
    return trees_for_cover(mean_crown(trees), cover / patch["share"] if patch else cover) / patch_gain(patch)


def wood(prof):
    """The vanilla wood closest to the region's main tree, for fallen trunks."""
    main = max(prof.get("trees", {"oak": 1}).items(), key=lambda kv: kv[1])[0]
    txt = json.dumps(PLANTS.get(main, ("", ""))[1])
    return next((t for t in ("birch", "spruce", "jungle") if f"{t}_log" in txt or (PLANTS.get(main, ("",))[0] == "ref" and t in txt)), "oak")


class Zoned:
    """One layer of an ecoregion laid over its landscape zones: `n` is the area mean count per chunk (what the placement
    keeps, and what Distant Horizons reads), `gain` raises it to the densest spot, and `json` thins it back. counts are
    (low, high) per zone: the zone's amount ranges between them from stand to stand."""

    def __init__(self, eco, land, counts, patches, creek, spots=()):
        peaks = [(lo * patch_gain(p), hi * patch_gain(p)) for (lo, hi), p in zip(counts, patches)]
        peak = max([hi for _, hi in peaks] + [creek, *spots]) or 1.0
        self.n = sum(z["share"] * (lo + hi) / 2 for z, (lo, hi) in zip(land["zones"], counts))
        self.gain = peak / self.n if self.n > 0 else 1.0
        self.json = {"size": land["size"][0], "size_max": land["size"][1], "key": f"{eco}/landscape", "creek": round(creek / peak, 4), "zones": [
            {"share": round(z["share"], 4), "density": round(lo / peak, 4), "density_max": round(hi / peak, 4),
             **({"patch": clump_json(p, f"{eco}/zone{i}")} if p else {})}
            for i, (z, (lo, hi), p) in enumerate(zip(land["zones"], peaks, patches))]}
        if land["stands"] and spots: self.json["stands"] = stands_json(land["stands"], [s / peak for s in spots])


def stands_json(st, densities):
    return {"spacing": st["spacing"], "chance": st["chance"], "kinds": [
        {"weight": k["weight"], "radius": k["radius"][0], "radius_max": k["radius"][1], "stretch": k["stretch"][0],
         "stretch_max": k["stretch"][1], "density": round(min(1.0, d), 4)} for k, d in zip(st["kinds"], densities)]}


def spot_kinds(land):
    return land["stands"]["kinds"] if land["stands"] else []


def zoned_trees(eco, land, trees, patch, scale):
    """Trees over the zones: each zone has its own cover range, with the layer's patches where the cover is low enough to
    break up (or the zone's own patch); `scale` is the profile's tree_density."""
    area = mean_crown(trees); counts = []; patches = []
    for z in land["zones"]:
        cover = z["trees"]["cover"]; p = z["trees"].get("patch", patch)
        if p == "none" or (p and "patch" not in z["trees"] and sum(cover) / 2 > 0.75 * p["share"]): p = None
        counts.append(tuple(trees_for_cover(area, c / p["share"] if p else c) * scale / patch_gain(p) for c in cover)); patches.append(p)
    return Zoned(eco, land, counts, patches, trees_for_cover(area, land["creek"].get("cover", 0.0)) * scale,
                 [trees_for_cover(area, k["cover"]) * scale for k in spot_kinds(land)])


def zoned_amount(eco, land, layer, patch, n):
    """A layer whose zones are relative amounts of the region's mean count n."""
    counts = [(n * z[layer] * 0.7, n * z[layer] * 1.3) for z in land["zones"]]
    return Zoned(eco, land, counts, [patch] * len(counts), n * land["creek"].get(layer, 0.0),
                 [n * k[layer] for k in spot_kinds(land)])


WATER_PARENT = re.compile(r"ocean|river|beach|shore")


def fauna_json(fauna, eco):
    """A profile's land animals for the variant table: a list of {type, weight, min, max} (Fauna.java).
    Profile form: fauna: [{type: minecraft:fox, weight: 8, group: [2, 4]}, ...]; type may omit 'minecraft:'."""
    out = []
    for f in fauna:
        t = f["type"] if ":" in f["type"] else "minecraft:" + f["type"]
        lo, hi = f.get("group", [1, 3])
        if not (1 <= lo <= hi): raise ValueError(f"ecoregion {eco}: fauna {t} group {lo}-{hi}")
        out.append({"type": t, "weight": int(f.get("weight", 10)), "min": int(lo), "max": int(hi)})
    return out


TERRAIN_KEYS = {"roughness": (0.2, 3.0), "cliffs": (0.2, 3.0), "gullies": (0.0, 20.0), "buttes": (0.0, 2.0)}


def terrain_table(ecos):
    """Per-region terrain controls (Terrain.java): profile terrain: {roughness: 1.4, cliffs: 1.5}. roughness scales
    Tectonic's roughness and the atlas hills, cliffs scales Tectonic's jaggedness, gullies cuts badland relief that many
    blocks high; blended over about 64 blocks at region borders. 1 = unchanged. buttes (Buttes.java) is a density instead:
    0, the default, is none."""
    out = {}
    for eid, prof in ecos.items():
        t = prof.get("terrain") or {}
        for k, v in t.items():
            if k not in TERRAIN_KEYS: raise ValueError(f"ecoregion {eid}: unknown terrain key {k}")
            lo, hi = TERRAIN_KEYS[k]
            if not lo <= float(v) <= hi: raise ValueError(f"ecoregion {eid}: terrain {k} {v} outside {lo}-{hi}")
        if t: out[str(eid)] = {k: float(v) for k, v in t.items()}
    return out


def count_of(n):
    """A count distribution with mean n."""
    lo = int(math.floor(n)); f = n - lo
    if f < 0.01: return lo
    return {"type": "minecraft:weighted_list", "distribution": [{"data": lo, "weight": int(round((1 - f) * 100))}, {"data": lo + 1, "weight": int(round(f * 100))}]}


def survive(sapling):
    """Where the sapling could grow; saplings also stand on snow blocks, as vanilla grove spruces do (snowy parents
    such as grove have a snow-block surface on which no sapling survives)."""
    p = {"type": "minecraft:would_survive", "state": {"Name": sapling, **({"Properties": {"stage": "0"}} if "sapling" in sapling else {})}}
    if "sapling" in sapling:
        p = {"type": "minecraft:any_of", "predicates": [p, {"type": "minecraft:matching_blocks", "offset": [0, -1, 0],
                                                         "blocks": ["minecraft:snow_block", "minecraft:powder_snow"]}]}
    return {"type": "minecraft:block_predicate_filter", "predicate": p}


def selector(weighted):
    """random_selector with the given (placed feature json, weight) pairs, weights honoured."""
    items = [(f, w) for f, w in weighted if w > 0]
    feats = []; rest = sum(w for _, w in items)
    for f, w in items[:-1]:
        feats.append({"chance": round(w / rest, 6), "feature": f}); rest -= w
    return {"type": "minecraft:random_selector", "config": {"default": items[-1][0], "features": feats}}


def niche_selector(weighted, patches=None, landscape=None):
    """elysium_atlas:niche_selector over (placed feature json, weight, niche, clump) tuples (NicheSelectorFeature.java)."""
    return {"type": "elysium_atlas:niche_selector", "config": {"features": [
        {"data": f, "weight": round(float(w), 4), **({"niche": n} if n else {}), **({"clump": c} if c else {})}
        for f, w, n, c in weighted if w > 0], **({"patches": patches} if patches else {}),
        **({"landscape": landscape} if landscape else {})}}


def clump_json(c, key):
    if not c: return None
    lo, hi = db.span(c["size"], 0.7, 1.6)
    return {"size": round(lo, 1), "size_max": round(hi, 1), "share": c["share"], "outside": c["outside"], "key": key}


def scaled(factor):
    """elysium_atlas:scaled_count for a patch gain (ScaledCountPlacement.java); none when there is nothing to scale."""
    return [{"type": "elysium_atlas:scaled_count", "factor": round(factor, 4)}] if factor != 1.0 else []


def patch_gain(c):
    """placement count factor for a layer in patches: the count rises so that the mean density is kept."""
    return 1.0 / (c["outside"] + (1 - c["outside"]) * c["share"]) if c else 1.0


# ---------------------------------------------------------------- regional ground surface
# parents whose own surface is the point (snow, ice, sand beaches, badlands bands, water): no regional surface
NO_SURFACE = re.compile(r"snow|frozen|ice|glacier|peak|beach|shore|ocean|river|badlands|mesa|lake|dune")
# outcrops about 15-30 blocks across with ragged edges, soil patches about 8-16; all have sd 0.31 (measured)
SURFACE_NOISES = {"outcrop": (-5, [1.0, 1.0, 1.0, 1.0]), "rock_mix": (-7, [1.0, 1.0]), "fragment": (-2, [1.0, 1.0]), "ledge": (-4, [1.0, 1.0]),
                  "coast": (-9, [1.0, 1.0]), "coast_mix": (-1, [1.0, 1.0]),
                  "soil_0": (-4, [1.0, 1.0, 1.0]), "soil_1": (-4, [1.0, 1.0, 1.0]), "soil_2": (-4, [1.0, 1.0, 1.0])}
NOISE_SD = 0.31     # standard deviation of these normal noises (measured: 0.31 for 2 and 3 octaves); share s of ground lies above SD * z(1 - s)


def above(share):
    """noise threshold above which about `share` of positions lie."""
    from statistics import NormalDist
    return round(NOISE_SD * NormalDist().inv_cdf(1 - share), 4)


def block(b): return {"type": "minecraft:block", "result_state": {"Name": b, **({"Properties": {"axis": "y"}} if b.endswith(("basalt", "_log")) else {})}}
def cond(c, then): return {"type": "minecraft:condition", "if_true": c, "then_run": then}
def seq(*rs): return {"type": "minecraft:sequence", "sequence": [r for r in rs if r]}
def noise(name, share): return {"type": "minecraft:noise_threshold", "noise": f"elysium:surface/{name}", "min_threshold": above(share), "max_threshold": 1e6}


def surface_rule(vids, g):
    """A surface rule for one ecoregion's variants: rock on steep ground and outcrops, soil patches, subsoil."""
    rock = None
    if g["rock"]:
        rock = block(g["rock"][0]) if len(g["rock"]) == 1 else seq(cond(noise("rock_mix", 0.5), block(g["rock"][1])), block(g["rock"][0]))
    # strata: on 2+ block steps, the top and the exposed face below it take the strata block of their Y row
    strata, i = [], 0
    while i < len(g["strata"]):    # one condition per bed, not per row
        j = i
        while j + 1 < len(g["strata"]) and g["strata"][j + 1] == g["strata"][i]: j += 1
        strata.append(cond({"type": "elysium_atlas:y_band", "period": len(g["strata"]), "from": i, "to": j}, block(g["strata"][i])))
        i = j + 1
    strata = seq(*strata) if strata else None
    riser = {"type": "elysium_atlas:rise", "min": 2, "max": 4096}
    top = []
    if g["banks"]:       # river beds and banks (inside the channel counts)
        bb = g["banks"]["blocks"]
        top.append(cond({"type": "elysium_atlas:near_channel", "distance": g["banks"]["distance"]},
                        block(bb[0]) if len(bb) == 1 else seq(cond(noise("rock_mix", 0.5), block(bb[1])), block(bb[0]))))
    if strata: top.append(cond(riser, strata))
    if rock:
        top.append(cond({"type": "minecraft:steep"}, rock))
        if g["ledges"]:  # 1-block rises keep rock on one Y row in `every`, broken by noise: bedded ledges
            L = g["ledges"]
            top.append(cond({"type": "elysium_atlas:rise", "min": 1, "max": 1}, cond({"type": "elysium_atlas:y_band", "period": L["every"], "from": 0, "to": 0},
                       cond(noise("ledge", L["keep"]), rock) if L["keep"] < 1 else rock)))
        if g["outcrops"] > 0: top.append(cond(noise("fragment" if g["small_outcrops"] else "outcrop", g["outcrops"]), rock))
    for i, (b, share) in enumerate(list(g["soil"].items())[:3]):
        if share > 0: top.append(cond(noise(f"soil_{i}", share), block(b)))
    if g.get("top"): top.append(block(g["top"]))        # everything else (deserts: bare soil instead of grass)
    if not top and not g["subsoil"] and not strata: return None
    floor = {"type": "minecraft:stone_depth", "offset": 0, "add_surface_depth": False, "secondary_depth_range": 0, "surface_type": "floor"}
    under = {"type": "minecraft:stone_depth", "offset": 0, "add_surface_depth": True, "secondary_depth_range": 0, "surface_type": "floor"}
    dry = {"type": "minecraft:water", "offset": -1, "surface_depth_multiplier": 0, "add_stone_depth": False}
    # strata_depth paints the beds that far into the ground, so tall cliff faces show them and not bare stone
    deep = {"type": "minecraft:stone_depth", "offset": g.get("strata_depth", 0), "add_surface_depth": False, "secondary_depth_range": 0, "surface_type": "floor"}
    faces = cond({"type": "minecraft:not", "invert": floor}, cond(deep, cond(riser, strata))) if strata and g.get("strata_depth") else None
    return cond({"type": "minecraft:biome", "biome_is": sorted(vids)}, cond({"type": "minecraft:above_preliminary_surface"}, seq(
        cond(floor, cond(dry, seq(*top))) if top else None, faces,
        cond({"type": "minecraft:not", "invert": floor}, cond(under, seq(cond(riser, strata) if strata else None,
                                                                        block(g["subsoil"]) if g["subsoil"] else None))) if g["subsoil"] or strata else None)))


def between(name, lo, hi):
    """Noise test for the share band [lo, hi) of positions (shares counted from the top of the noise)."""
    t = lambda s: 1e6 if s <= 0 else (-1e6 if s >= 1 else above(s))
    return {"type": "minecraft:noise_threshold", "noise": f"elysium:surface/{name}", "min_threshold": t(hi), "max_threshold": t(lo)}


COAST_SKIP = re.compile(r"ocean|river|lake")


def coast_rule(vids, coast, types):
    """Coast bands for one ecoregion: by distance from the atlas sea, one coast type per stretch of shore."""
    by_type, c = [], 0.0
    for t, share in coast.items():
        spec = types[t]; bands, d = [], 0.0
        for w, mix in spec["bands"]:
            tot = sum(mix.values()); picks, m = [], 0.0
            for b, x in mix.items():
                lo, m = m, m + x / tot
                if b != "grass": picks.append(cond(between("coast_mix", lo, m), block(b)) if (lo, m) != (0.0, 1.0) else block(b))
            if picks: bands.append(cond({"type": "elysium_atlas:sea_distance", "min": d, "max": d + w}, seq(*picks)))
            d += w
        rule = seq(*bands)
        if spec["low"] is not None:
            rule = cond({"type": "minecraft:not", "invert": {"type": "minecraft:y_above", "anchor": {"absolute": 63 + spec["low"]},
                                                             "surface_depth_multiplier": 0, "add_stone_depth": False}}, rule)
        lo, c = c, c + share
        by_type.append(cond(between("coast", lo, c), rule) if len(coast) > 1 else rule)
    floor = {"type": "minecraft:stone_depth", "offset": 0, "add_surface_depth": False, "secondary_depth_range": 0, "surface_type": "floor"}
    dry = {"type": "minecraft:water", "offset": -1, "surface_depth_multiplier": 0, "add_stone_depth": False}
    near = {"type": "elysium_atlas:sea_distance", "min": 0, "max": max(sum(w for w, _ in types[t]["bands"]) for t in coast)}
    return cond({"type": "minecraft:biome", "biome_is": sorted(vids)}, cond({"type": "minecraft:above_preliminary_surface"},
                cond(floor, cond(dry, cond(near, seq(*by_type))))))


def nest(rules, group=16):
    """The ecoregion rules behind one biome test for all of them, then in groups of `group` behind one test each:
    every surface block outside the variants passes one test instead of one per ecoregion (the regional rule is
    prepended, so it runs for every block of the overworld)."""
    if not rules: return seq()
    ids = lambda rs: sorted({v for r in rs for v in r["if_true"]["biome_is"]})
    groups = [rules[i:i + group] for i in range(0, len(rules), group)]
    return cond({"type": "minecraft:biome", "biome_is": ids(rules)}, seq(*(cond({"type": "minecraft:biome", "biome_is": ids(g)}, seq(*g)) for g in groups)))


# Ground plants: NO_LEAVES so they land on the forest floor, not on the canopy (MOTION_BLOCKING counts leaves).
def scatter(count, tries, spread, heightmap="MOTION_BLOCKING_NO_LEAVES", extra=None):
    p = [{"type": "minecraft:count", "count": count_of(count)}] if count != 1 else []
    return p + [{"type": "minecraft:in_square"}, {"type": "minecraft:heightmap", "heightmap": heightmap}, {"type": "minecraft:biome"},
                {"type": "minecraft:count", "count": tries},
                {"type": "minecraft:random_offset", "xz_spread": {"type": "minecraft:trapezoid", "min": -spread, "max": spread, "plateau": 0},
                 "y_spread": {"type": "minecraft:trapezoid", "min": -3, "max": 3, "plateau": 0}},
                {"type": "minecraft:block_predicate_filter", "predicate": extra or {"type": "minecraft:matching_block_tag", "tag": "minecraft:air"}}]


class Flora:
    """Writes the configured and placed features of ecoregion plant lists."""
    def __init__(self): self.files = {}; self.plant_ids = {}

    def plant(self, name, move=None):
        """A plant's configured feature; move = (leaf block, replacement) writes a copy on another leaf block."""
        kind, feat, sapling, _ = PLANTS[name]
        if kind == "ref": return feat, sapling
        if move:
            feat = json.loads(json.dumps(feat).replace(f'"Name": "{move[0]}"', f'"Name": "{move[1]}"'))
            name = f"{name}__{move[1].split(':')[1]}"
        cid = f"elysium:plant/{name}"
        self.files[f"data/elysium/worldgen/configured_feature/plant/{name}.json"] = feat
        return cid, sapling

    def trees(self, eco, layer, plants, niches, clumps, patches, n, moves={}, zoned=None):
        # zoned layers keep their mean almost exact: rounding it to a level would scale every zone's cover with it
        mean = round((zoned.n * n) * 20) / 20 if zoned else n
        key = f"flora/{eco}/{layer}_" + (f"z{round(mean * 100)}" if zoned else f"{level(mean)}")
        if f"data/elysium/worldgen/placed_feature/{key}.json" not in self.files:
            items = []
            for p, w in plants.items():
                cid, sap = self.plant(p, moves.get(p))
                items.append(({"feature": cid, "placement": [survive(sap)]}, w, niches.get(p), clump_json(clumps.get(p), p)))
            pt = None if zoned else patches.get(layer)
            self.files[f"data/elysium/worldgen/configured_feature/flora/{eco}/{layer}.json"] = niche_selector(items, clump_json(pt, f"{eco}/{layer}"), zoned and zoned.json)
            self.files[f"data/elysium/worldgen/placed_feature/{key}.json"] = {"feature": f"elysium:flora/{eco}/{layer}", "placement": [
                {"type": "minecraft:count", "count": count_of(mean if zoned else LEVELS[level(mean)])}, *scaled(zoned.gain if zoned else patch_gain(pt)), {"type": "minecraft:in_square"},
                {"type": "minecraft:surface_water_depth_filter", "max_water_depth": 0},
                # Shrubs go under the canopy (NO_LEAVES); trees stay on OCEAN_FLOOR so they don't sprout inside other crowns.
                {"type": "minecraft:heightmap", "heightmap": "MOTION_BLOCKING_NO_LEAVES" if layer == "shrubs" else "OCEAN_FLOOR"}, {"type": "minecraft:biome"}]}
        return f"elysium:{key}"

    def windfall(self, eco, prof, land):
        """Fallen trunks inside the blowdowns: the densest kind's `logs` per chunk, nothing outside."""
        peak = max((k["logs"] for k in spot_kinds(land)), default=0)
        if not peak or not prof.get("trees"): return None
        key = f"flora/{eco}/windfall"
        if f"data/elysium/worldgen/placed_feature/{key}.json" not in self.files:
            sort = wood(prof)
            zone = {"size": land["size"][0], "size_max": land["size"][1], "key": f"{eco}/landscape",
                    "zones": [{"share": 1.0, "density": 0.0}], "stands": stands_json(land["stands"], [k["logs"] / peak for k in spot_kinds(land)])}
            log = {"feature": f"minecraft:fallen_{sort}_tree", "placement": [survive(f"minecraft:{sort}_sapling")]}
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = niche_selector([(log, 1, None, None)], None, zone)
            self.files[f"data/elysium/worldgen/placed_feature/{key}.json"] = {"feature": f"elysium:{key}", "placement": [
                {"type": "minecraft:count", "count": count_of(peak)}, {"type": "minecraft:in_square"},
                {"type": "minecraft:heightmap", "heightmap": "OCEAN_FLOOR"}, {"type": "minecraft:biome"}]}
        return f"elysium:{key}"

    def blocks(self, eco, layer, plants, niches, clumps, patches, n, tries, spread, zoned=None):
        mean = round((zoned.n * n) * 20) / 20 if zoned else n
        key = f"flora/{eco}/{layer}_" + (f"z{round(mean * 100)}" if zoned else f"{level(mean)}")
        if f"data/elysium/worldgen/placed_feature/{key}.json" not in self.files:
            items = [({"feature": PLANTS[p][1], "placement": []}, w, niches.get(p), clump_json(clumps.get(p), p)) for p, w in plants.items()]
            pt = None if zoned else patches.get(layer)
            self.files[f"data/elysium/worldgen/configured_feature/flora/{eco}/{layer}.json"] = niche_selector(items, clump_json(pt, f"{eco}/{layer}"), zoned and zoned.json)
            self.files[f"data/elysium/worldgen/placed_feature/{key}.json"] = {"feature": f"elysium:flora/{eco}/{layer}",
                                                                               "placement": scatter((mean if zoned else LEVELS[level(mean)]) * (zoned.gain if zoned else patch_gain(pt)), tries, spread)}
        return f"elysium:{key}"

    def micro(self, eco, prof, kind, share):
        """Small terrain features at a coverage share of the ground (profile key micro: {boulders, fallen_logs, trails}).
        Boulders: groups of 1-3 block blobs of the region's rock (micro_rock overrides; mossy cobblestone where wooded).
        Fallen logs: vanilla fallen trees matched to the region's main tree. Trails: elysium_atlas:trail worn lines."""
        key = f"micro/{eco}/{kind}"
        if f"data/elysium/worldgen/placed_feature/{key}.json" in self.files: return f"elysium:{key}"
        place = lambda n: ([{"type": "minecraft:count", "count": count_of(n)}] if n >= 1 else [{"type": "minecraft:rarity_filter", "chance": max(1, round(1 / max(n, 1e-6)))}])
        tail = [{"type": "minecraft:in_square"}, {"type": "minecraft:heightmap", "heightmap": "MOTION_BLOCKING_NO_LEAVES"}, {"type": "minecraft:biome"}]
        if kind == "boulders":
            rocks = (db.surface(prof) or {}).get("rock") or []
            stone = prof.get("micro_rock") or ("minecraft:mossy_cobblestone" if prof.get("tree_cover", 0) >= 0.5 else (rocks[0] if rocks else "minecraft:stone"))
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "minecraft:block_blob", "config": {
                "state": {"Name": stone}, "can_place_on": {"type": "minecraft:matching_block_tag", "tag": "minecraft:forest_rock_can_place_on"}}}
            groups = share * 256 / 8              # measured ~8 ground columns covered per group (blobs overlap, some fail)
            pl = place(groups) + tail[:1] + [{"type": "minecraft:count", "count": {"type": "minecraft:uniform", "min_inclusive": 1, "max_inclusive": 3}},
                  {"type": "minecraft:random_offset", "xz_spread": {"type": "minecraft:uniform", "min_inclusive": -3, "max_inclusive": 3}, "y_spread": 0}] + tail[1:]
            feat = f"elysium:{key}"
        elif kind == "fallen_logs":
            sort = wood(prof)
            pl = place(share * 256 / 6) + tail; feat = f"minecraft:fallen_{sort}_tree"
            main = max((prof.get("trees") or {"": 1}).items(), key=lambda kv: kv[1])[0]
            logs = db.plants().get(main, {}).get("fallen_log")       # the main tree's own fallen wood: {block: weight}
            own = woods.of(db.plants().get(main, {}).get("latin"))
            if not logs and own and not own["log"].startswith("minecraft:"): logs = {own["log"]: 1}
            if logs:
                self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "minecraft:fallen_tree", "config": {
                    "log_decorators": [], "stump_decorators": [], "log_length": {"type": "minecraft:uniform", "min_inclusive": 5, "max_inclusive": 12},
                    "trunk_provider": {"type": "minecraft:weighted_state_provider", "entries": [
                        {"data": {"Name": b, "Properties": {"axis": "y"}}, "weight": w} for b, w in logs.items()]}}}
                feat = f"elysium:{key}"
        elif kind == "walls":       # tumbled fieldstone walls: a nearly straight run one block high, with gaps
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "elysium_atlas:trail", "config": {
                "state": {"Name": prof.get("wall_block", "minecraft:mossy_cobblestone")}, "length": 22, "raise": True}}
            pl = place(share * 256 / 18) + tail; feat = f"elysium:{key}"
        elif kind == "trails":
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "elysium_atlas:trail", "config": {
                "state": {"Name": prof.get("trail_block", "minecraft:coarse_dirt")}, "length": 24}}
            pl = place(share * 256 / 20) + tail; feat = f"elysium:{key}"
        elif kind == "ponds" and prof.get("pond_shape") == "soft":    # rounded outline, shores level with the ground
            lo, hi = prof.get("pond_radius", [3, 7])
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "elysium_atlas:pond", "config": {
                "bed": {"Name": prof.get("pond_bed", "minecraft:mud")}, "min_radius": lo, "max_radius": hi}}
            pl = place(share * 256 / 80) + [{"type": "minecraft:in_square"}, {"type": "minecraft:heightmap", "heightmap": "WORLD_SURFACE_WG"},
                                            {"type": "minecraft:biome"}]
            feat = f"elysium:{key}"
        elif kind == "ponds":       # shallow standing water in flat ground (vanilla's lush-cave clay pool, with the region's bed)
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "minecraft:waterlogged_vegetation_patch", "config": {
                "depth": 1, "extra_bottom_block_chance": 0.3, "extra_edge_column_chance": 0.5, "surface": "floor", "vertical_range": 3,
                "ground_state": {"type": "minecraft:simple_state_provider", "state": {"Name": prof.get("pond_bed", "minecraft:mud")}},
                "replaceable": "#minecraft:lush_ground_replaceable", "vegetation_chance": 0.12,
                "vegetation_feature": {"feature": "minecraft:seagrass_short", "placement": []},
                "xz_radius": {"type": "minecraft:uniform", "min_inclusive": prof.get("pond_radius", [3, 7])[0], "max_inclusive": prof.get("pond_radius", [3, 7])[1]}}}
            pl = place(share * 256 / 80) + [{"type": "minecraft:in_square"}, {"type": "minecraft:heightmap", "heightmap": "WORLD_SURFACE_WG"},
                                            {"type": "minecraft:random_offset", "xz_spread": 0, "y_spread": -1}, {"type": "minecraft:biome"}]
            feat = f"elysium:{key}"
        elif kind == "reeds":       # cattails and bulrush on any ground beside water, the ponds' own shores included
            self.files[f"data/elysium/worldgen/configured_feature/{key}.json"] = {"type": "minecraft:simple_block", "config": {
                "to_place": {"type": "minecraft:weighted_state_provider", "entries": [{"weight": w, "data": {"Name": b, "Properties": {"half": "lower"}}}
                             for b, w in (("biomesoplenty:cattail", 2), ("biomesoplenty:reed", 2), ("minecraft:tall_grass", 1))]}}}
            wet = {"type": "minecraft:any_of", "predicates": [{"type": "minecraft:matching_fluids", "offset": [x, -1, z], "fluids": "minecraft:water"}
                                                             for x, z in ((1, 0), (-1, 0), (0, 1), (0, -1), (2, 0), (-2, 0), (0, 2), (0, -2))]}
            pl = [{"type": "minecraft:count", "count": count_of(min(16, share * 256))}, {"type": "minecraft:in_square"},
                  {"type": "minecraft:heightmap", "heightmap": "MOTION_BLOCKING_NO_LEAVES"},
                  {"type": "minecraft:count", "count": 12}, {"type": "minecraft:random_offset", "xz_spread": {"type": "minecraft:uniform", "min_inclusive": -4, "max_inclusive": 4}, "y_spread": 0},
                  {"type": "minecraft:block_predicate_filter", "predicate": {"type": "minecraft:all_of", "predicates": [
                      {"type": "minecraft:matching_block_tag", "tag": "minecraft:air"}, wet,
                      {"type": "minecraft:would_survive", "state": {"Name": "minecraft:tall_grass", "Properties": {"half": "lower"}}}]}},
                  {"type": "minecraft:biome"}]
            feat = f"elysium:{key}"
        else:
            raise ValueError(f"ecoregion {eco}: unknown micro feature {kind}")
        self.files[f"data/elysium/worldgen/placed_feature/{key}.json"] = {"feature": feat, "placement": pl}
        return f"elysium:{key}"

    def cactus(self, eco, plants, n):
        key = f"flora/{eco}/cactus_{level(n)}"
        if f"data/elysium/worldgen/placed_feature/{key}.json" not in self.files:
            items = [({"feature": self.plant_inline(p), "placement": [{"type": "minecraft:block_predicate_filter", "predicate": {
                "type": "minecraft:would_survive", "state": base_state(p)}}]}, w) for p, w in plants.items()]
            self.files[f"data/elysium/worldgen/configured_feature/flora/{eco}/cactus.json"] = selector(items)
            self.files[f"data/elysium/worldgen/placed_feature/{key}.json"] = {"feature": f"elysium:flora/{eco}/cactus",
                "placement": scatter(LEVELS[level(n)], 6, 7, extra={"type": "minecraft:matching_block_tag", "tag": "minecraft:air"})}
        return f"elysium:{key}"

    def plant_inline(self, name):
        cid = f"elysium:plant/{name}"; self.files[f"data/elysium/worldgen/configured_feature/plant/{name}.json"] = PLANTS[name][1]; return cid


def base_state(name):
    """The block a cactus-layer plant puts on the ground, for its survival check."""
    kind, feat = PLANTS[name][:2]
    if kind == "cactus": return {"Name": "minecraft:cactus", "Properties": {"age": "0"}}
    return feat["config"]["to_place"]["entries"][0]["data"]


# ---------------------------------------------------------------- fallbacks
# A region gets variants only for the atlas biomes that cover a share of it in the globe bake (MIN_SHARE). Other bakes
# (the 15 m windows, finer detail levels) place biomes there that the globe bake rarely does, and those came out as the
# bare mod biome with its own colours and trees (Lausanne showed Terralith shrubland, tan and brown, in a beech region).
# So every placeable biome without a variant in a region is mapped to the region's variant whose atlas biome has the
# nearest niche, if one is near enough and of the same kind of ground.
TRAITS = os.path.join(HERE, "..", "bake", "data", "biome_traits.json")
TAG_THETA = {"c:is_snowy": 0.10, "c:is_icy": 0.08, "c:is_cold": 0.30, "c:is_temperate": 0.60, "c:is_hot": 0.92}   # as bake/placement.py
LANDFORM_KIND = {"flat": 0, "hill": 0, "highland": 0, "mesa": 1, "mountain": 2, "peak": 3, "cliff": 3}
NO_FALLBACK = re.compile(r"ocean|river|beach|shore|coast|frozen|ice|snow|badlands|desert|dunes|mushroom|cave|deep_dark|void")
FALLBACK_MAX = 25.0                  # niche distance in squared placement widths (S_T, S_M, S_C): 5 widths


def _interp(x, xs, ys):
    if x <= xs[0]: return ys[0]
    for i in range(1, len(xs)):
        if x <= xs[i]: return ys[i - 1] + (ys[i] - ys[i - 1]) * (x - xs[i - 1]) / (xs[i] - xs[i - 1])
    return ys[-1]


def niche(tr):
    """(theta, mu, cover, landform kind, snow, wet) of a biome, as bake/placement.py Niche computes them."""
    tags = set(tr["tags"]); has = lambda t: t in tags or t + "/overworld" in tags
    th = _interp(tr["temperature"], [-0.7, 0.0, 0.25, 0.7, 0.95, 1.2, 2.0], [0.02, 0.12, 0.30, 0.55, 0.75, 0.85, 0.95])
    anchors = [v for k, v in TAG_THETA.items() if has(k)]
    if anchors:
        a = sum(anchors) / len(anchors); th = a + max(-0.08, min(0.08, 0.25 * (th - a)))
    a = 0.9 if has("c:is_wet") else 0.2 if has("c:is_dry") else 0.55
    if tags & {"c:is_desert", "c:is_sandy", "c:is_badlands"}: a = 0.05
    mu = a + 0.3 * (min(max(tr["downfall"], 0.0), 1.0) - a) + (0.1 if "c:is_lush" in tags else 0)
    cv = min(math.log1p(tr["trees"]) / math.log1p(20.0), 1.0) - 0.1 * has("c:is_sparse_vegetation") + 0.1 * has("c:is_dense_vegetation")
    return th, min(max(mu, 0.0), 1.0), min(max(cv, 0.0), 1.0), LANDFORM_KIND[tr["terrain"]], tr["temperature"] < 0.15 or tr["frozen"], tr["wet"]


def fallbacks(claims, units):
    """{unit: {atlas biome: variant}} for placeable biomes with no variant in a region that has variants."""
    traits = json.load(open(TRAITS)); N = {b: niche(t) for b, t in traits.items() if not t.get("profile_only")}
    by_unit = {}
    for (u, a), vid in claims.items(): by_unit.setdefault(u, {})[a] = vid
    out = {}
    for u in units:
        have = by_unit.get(u)
        if not have: continue
        m = {}
        for b, nb in N.items():
            if b in have or NO_FALLBACK.search(b): continue
            best = None
            for a, vid in have.items():
                na = N.get(a)
                if na is None or na[3:] != nb[3:]: continue          # same kind of ground, snow and wetness
                d = ((na[0] - nb[0]) / 0.10) ** 2 + ((na[1] - nb[1]) / 0.16) ** 2 + ((na[2] - nb[2]) / 0.22) ** 2
                if d <= FALLBACK_MAX and (best is None or d < best[0]): best = (d, vid)
            if best: m[b] = best[1]
        if m: out[u] = dict(sorted(m.items()))
    return out


# ---------------------------------------------------------------- generation
def title(ident):
    return " ".join(w.capitalize() for w in ident.split(":")[1].replace("/", " ").split("_"))


def generate(src, check=False):
    woods.check(src)
    flora_db = db.ecoregions(); leaves_of = leaf_blocks(src); P = db.plants(); species_db = {}; surfaces = {}
    data = os.path.join(HERE, "data")
    unit_biomes = json.load(open(os.path.join(data, "unit_biomes.json")))
    ecos = json.load(open(os.path.join(data, "ecoregions.json")))
    plants = Plants(src); flora = Flora(); biome_cache = {}

    def biome(ident):
        if ident not in biome_cache: biome_cache[ident] = src.get("biome", ident)
        return biome_cache[ident]

    @functools.cache
    def parents(ident): return src.versions("biome", ident)

    out = {}; placed = {}; lang = {}; table = {}; claims = {}; palettes = {}; season_out = {}
    leaf_table = json.load(open(os.path.join(RES, "elysium_atlas", "leaf_tints.json")))["leaves"]

    def claim(vid, unit, atlas_biome):
        k = (unit, atlas_biome)
        if k in claims: raise SystemExit(f"{vid} and {claims[k]} both replace {atlas_biome} in {unit}")
        claims[k] = vid

    # ---- hand-written
    for name, v in VARIANTS.items():
        vid = f"elysium:{name}"; parent = biome(v["parent"])
        units = [u for r in v["regions"] for u in unit_names(r)]
        for u in units:
            for a in v.get("replaces", [v["parent"]]): claim(vid, u, a)
        present = {f for s in parent["features"] for f in s}
        for f in v.get("remove", []):
            if f not in present: raise SystemExit(f"{vid}: parent {v['parent']} has no feature {f} to remove")
        b = dict(parent)
        b["effects"] = {**parent.get("effects", {}), **v.get("effects", {})}
        if b["effects"].get("grass_color_modifier") == "none": del b["effects"]["grass_color_modifier"]
        if "attributes_from" in v: b["attributes"] = biome(v["attributes_from"]).get("attributes", {})
        out[f"data/elysium/worldgen/biome/{name}.json"] = b
        add = {}
        for step, ids in v.get("add", {}).items():
            add[step] = []
            for f in ids:
                placed[f"data/elysium/worldgen/placed_feature/variant/{f.split(':')[0]}/{f.split(':')[1]}.json"] = src.get("placed_feature", f)
                add[step].append(wrapped(f))
        table[vid] = {"parent": v["parent"], "regions": units, "add_features": add, "remove_features": v.get("remove", []), "why": v["why"]}
        if "replaces" in v: table[vid]["replaces"] = v["replaces"]
        lang[f"biome.elysium.{name}"] = v["name"]

    # ---- generated
    n_flora = 0
    # a split group added after the last globe bake has no biome counts of its own yet: borrow its ecoregion's
    for g, r in REGIONS.items():
        for e in r["eco"] if "as" in r else []:
            if f"eco:{e}" in unit_biomes: unit_biomes.setdefault(f"eco:{e}:{g}", unit_biomes[f"eco:{e}"])
    # islands too small for a globe cell (Bermuda, Clipperton) have no counts: their profile's `also` names their biomes
    for e, p in flora_db.items():
        if p.get("also") and str(e) in ecos: unit_biomes.setdefault(f"eco:{e}", {})
    for unit, counts in unit_biomes.items():
        eid = profile_id(unit); prof = flora_db.get(int(eid))
        if not prof: continue
        total = sum(counts.values()); habitat = ecos.get(eid, {}).get("biome_num", 4)
        spal, tropical, moves, (g_hex, f_hex, leaf_hex), evergreen = two_ages(int(eid), prof, leaves_of)
        if eid not in season_out:
            season_out[eid] = {"tropical": tropical, **({"wet_from": seasons.wet_from(int(eid))} if tropical else {}),
                               "blocks": {b: [-1 if c == "bare" else int(c[1:], 16) for c in v]
                                          for b, v in spal.items() if b == "grass" or b in leaf_table}}
        if prof.get("lighten"):          # the shader reads the humid Southeast darker than its photos
            k = 1 + prof["lighten"]; up = lambda h: hexc(tuple(min(255, round(c * k)) for c in rgb(h)))
            g_hex, f_hex, leaf_hex = up(g_hex), up(f_hex), {b: up(h) for b, h in leaf_hex.items()}
            spal = {b: [v if v == "bare" else up(v) for v in vs] for b, vs in spal.items()}
        niches = db.niches(prof); clumps = db.clumps(prof); patches = db.patches(prof)
        g2 = [s for s in (db.surface(prof), db.surface(prof, "ground_surface_north")) if s]
        if g2: surfaces[eid] = g2
        grass, foliage = rgb(g_hex), rgb(f_hex)
        species_db[eid] = {"name": prof["name"], "resolve": prof.get("resolve"), "grass": g_hex, "foliage": f_hex, "leaves": leaf_hex,
                           **{L: {P[p]["name"]: w for p, w in (prof.get(L) or {}).items()} for L in db.LAYERS if prof.get(L)},
                           "latin": {P[p]["name"]: P[p]["latin"] for L in db.LAYERS for p in (prof.get(L) or {}) if "latin" in P[p]}}
        pick = [(a, n) for a, n in counts.items() if (unit, a) not in claims and "ocean" not in a and n >= MIN_CELLS and n / total >= MIN_SHARE]
        # "also": atlas biomes too rare in the global L0 count to make the cut, but common in places at full detail
        pick += [(a, max(counts.get(a, 0), MIN_CELLS)) for a in prof.get("also", []) if (unit, a) not in claims and all(a != p for p, _ in pick)]
        bare = {} if habitat == DESERT else BARE_OUTSIDE_DESERT
        pick += [(a, max(counts[a], MIN_CELLS)) for a in bare if counts.get(a) and (unit, a) not in claims and all(a != p for p, _ in pick)]
        if not pick: continue
        # plant list: tree counts follow the profile's cover, varied between atlas biomes by their own tree counts
        rebase = {**bare, **prof.get("rebase", {})}
        tcount = {a: plants.of_biome(biome(a))[1] for a, _ in pick}
        tmean = sum(tcount[a] * n for a, n in pick) / sum(n for _, n in pick)
        tree_cover = prof.get("tree_cover", TREE_COVER.get(habitat, 0.3))
        shrub_cover = prof.get("shrub_cover", SHRUB_COVER.get(habitat, 0.03))
        open_cover = max(0.0, 1.0 - tree_cover)
        main = max(pick, key=lambda an: an[1])[0]
        land = db.landscape(prof, tree_cover)
        def zoned(layer, base_n):
            if not land or not prof.get(layer): return None
            if layer == "trees": return zoned_trees(eid, land, prof["trees"], patches.get("trees"), prof.get("tree_density", 1.0))
            return zoned_amount(eid, land, layer, patches.get(layer), base_n)
        shrub_n = (1.0 + 12 * shrub_cover) * prof.get("shrub_density", 1.0)
        ground_n = (1 + 6 * open_cover) * prof.get("ground_density", 1.0); flower_n = prof.get("flower_density", 1.0)
        z_trees, z_shrubs = zoned("trees", None), zoned("shrubs", shrub_n)
        z_ground, z_flowers = zoned("ground", ground_n), zoned("flowers", flower_n)
        # per atlas biome factor on the tree count, rescaled so its area-weighted mean is 1: the ecoregion's cover
        # sets its mean density, the atlas biomes only vary it (a few dense parents no longer thin the rest)
        raw = {a: max(0.25, min(1.6, ((tcount[a] + 0.5) / (tmean + 0.5)) ** 0.5)) for a, _ in pick}
        norm = sum(raw[a] * n for a, n in pick) / sum(n for _, n in pick)
        for a, n in pick:
            base_id = rebase.get(a, a); base = biome(base_id); atlas = biome(a)
            m = raw[a] / norm
            vid = f"elysium:eco/{eid}/{base_id.split(':')[1] if base_id.startswith('minecraft:') else base_id.replace(':', '_')}"
            if a != base_id: vid += f"_from_{a.split(':')[1]}"
            if vid in table and table[vid].get("replaces", [base_id]) != [a]:     # two mods' biomes with one name
                vid += "_" + a.split(":")[0]
            claim(vid, unit, a)
            if vid in table:          # an ecoregion split into several units (regions.py groups) shares one variant
                table[vid]["regions"].append(unit); continue
            # Each jar's version of the parent counts, not only Terralith's: Matcha's datapack puts vanilla's lists back
            # into forest, jungle and others, and vanilla's oaks and birches then stood in every wood built on them.
            versions = parents(base_id)
            drop = prof.get("remove_features", [])      # parent features that don't belong here (e.g. surface lava on limestone)
            remove = list(dict.fromkeys([f for v in versions for f in plants.of_biome(v)[0]]
                                        + [f for v in versions for step in v.get("features", []) for f in step if f in drop]))
            add = []
            under = min(1.5, m ** 0.5); tuft = max(0.5, min(1.5, 1.5 - 0.5 * m))
            if prof.get("trees"):
                n = m if z_trees else trees_per_chunk(prof["trees"], tree_cover, patches.get("trees")) * m * prof.get("tree_density", 1.0)
                add.append(flora.trees(eid, "trees", prof["trees"], niches, clumps, patches, n, moves, z_trees))
            if prof.get("shrubs"):
                add.append(flora.trees(eid, "shrubs", prof["shrubs"], niches, clumps, patches, under if z_shrubs else shrub_n * under, moves, z_shrubs))
            if prof.get("ground"):
                add.append(flora.blocks(eid, "ground", prof["ground"], niches, clumps, patches, tuft if z_ground else ground_n * tuft, 32, 7, z_ground))
            if prof.get("flowers"):
                add.append(flora.blocks(eid, "flowers", prof["flowers"], niches, clumps, patches, 1.0 if z_flowers else flower_n, 24, 6, z_flowers))
            fallen = land and z_trees and flora.windfall(eid, prof, land)
            if fallen: add.append(fallen)
            if prof.get("cactus"):
                add.append(flora.cactus(eid, prof["cactus"], prof.get("cactus_density", 0.5)))
            local = [flora.micro(eid, prof, k, v) for k, v in (prof.get("micro") or {}).items() if k != "fallen_logs" and v > 0]
            add += [flora.micro(eid, prof, "fallen_logs", prof["micro"]["fallen_logs"])] if (prof.get("micro") or {}).get("fallen_logs", 0) > 0 else []
            b = dict(base)
            for k in CLIMATE:
                if k in atlas: b[k] = atlas[k]
                else: b.pop(k, None)
            if SEASONAL_SNOW.search(a) and (seasons._load()["climate"].get(int(eid)) or {}).get("winter") == "snow":
                b["temperature"] = max(b.get("temperature", 0.0), SEASONAL_TEMP); b.pop("temperature_modifier", None)
            if "min_temperature" in prof:   # high plateaus: snowline above the terrain in summer
                b["temperature"] = max(b.get("temperature", 0.0), prof["min_temperature"]); b.pop("temperature_modifier", None)
            if "min_temperature" in prof:   # high plateaus: snowline above the terrain in summer
                b["temperature"] = max(b.get("temperature", 0.0), prof["min_temperature"]); b.pop("temperature_modifier", None)
            eff = dict(base.get("effects", {}))
            eff["grass_color"] = hexc(shade(grass, 1.0 - 0.06 * (m - 1))); eff["foliage_color"] = hexc(foliage)
            if eff.get("grass_color_modifier") == "swamp" and a != base_id: eff.pop("grass_color_modifier")
            b["effects"] = eff
            path = vid.split(":")[1]
            out[f"data/elysium/worldgen/biome/{path}.json"] = b
            table[vid] = {"parent": base_id, "regions": [unit], "add_features": {"vegetal_decoration": add, **({"local_modifications": local} if local else {})}, "remove_features": remove,
                          "why": prof["why"]}
            if a != base_id: table[vid]["replaces"] = [a]
            if prof.get("fauna") and not WATER_PARENT.search(base_id): table[vid]["fauna"] = fauna_json(prof["fauna"], eid)
            lang[f"biome.elysium.{path.replace('/', '.')}"] = prof["name"] if a == main else f"{prof['name']} ({title(a)})"
            palettes[vid] = palette(f_hex, leaf_hex, leaf_table, evergreen)
            n_flora += 1
    # Terrestria builds its dune surface in code for terrestria:dunes only, so variants of it came out as grass
    dunes = [v for v, t in table.items() if t["parent"] == "terrestria:dunes"]
    rules = [surface_rule(dunes, {"rock": [], "outcrops": 0, "soil": {}, "top": "sand", "subsoil": "sand", "strata": [], "strata_depth": 0, "ledges": None, "banks": None, "small_outcrops": False})] if dunes else []
    coasts, ctypes = db.coasts(), db.coast_types()
    for eid in sorted(coasts):   # coast bands first: near the sea they win over the region's rock and soil
        vids = [v for v, t in table.items() if v.startswith(f"elysium:eco/{eid}/") and not COAST_SKIP.search(t["parent"])]
        if vids: rules.append(coast_rule(vids, coasts[eid]["coast"], ctypes))
    for eid, g in ((e, g) for e, gs in surfaces.items() for g in gs):
        vids = [v for v, t in table.items() if v.startswith(f"elysium:eco/{eid}/") and not NO_SURFACE.search(t["parent"])]
        r = surface_rule(vids, g) if vids else None
        if r and g.get("latitude"):   # inside the biome test, which nest() groups by
            r = cond(r["if_true"], cond({"type": "elysium_atlas:latitude", "min": g["latitude"][0], "max": g["latitude"][1]}, r["then_run"]))
        if r: rules.append(r)
    surface_files = {f"data/elysium/worldgen/noise/surface/{n}.json": {"firstOctave": o, "amplitudes": a} for n, (o, a) in SURFACE_NOISES.items()}
    surface_files["data/elysium_atlas/lithostitched/worldgen_modifier/regional_surface.json"] = {
        "type": "lithostitched:add_surface_rule", "levels": ["minecraft:overworld"], "injection_type": "prepend",
        "surface_rule": nest(rules)}
    files = {**out, **placed, **flora.files, **surface_files,
             "assets/elysium/lang/en_us.json": lang,
             "elysium_atlas/variants.json": {"format": 2, "generated_by": "variants/biome_variants.py", "variants": table,
                                             "fallbacks": fallbacks(claims, unit_biomes)},
             "elysium_atlas/leaf_palettes.json": {"generated_by": "variants/biome_variants.py (leaf colours of each ecoregion's species)", "palettes": palettes},
             "elysium_atlas/season_palettes.json": {"generated_by": "variants/seasons.py via biome_variants.py (art direction ask 20)",
                 "bare": BARE, "temperate": seasons.SUB, "tropical": seasons.TROP, "regions": season_out},
             "elysium_atlas/ecoregions.json": {"generated_by": "variants/biome_variants.py from variants/db", "ecoregions": species_db},
             "elysium_atlas/terrain.json": {"generated_by": "variants/biome_variants.py (profile key terrain)", "ecoregions": terrain_table(db.ecoregions())}}
    if check:
        stale = [p for p, d in files.items() if not os.path.exists(os.path.join(RES, p)) or json.load(open(os.path.join(RES, p))) != d]
        extra = [p for g in GENERATED_DIRS for p in glob.glob(os.path.join(RES, g, "**", "*.json"), recursive=True)
                 if os.path.relpath(p, RES) not in files]
        print("stale:" if stale or extra else "up to date", *stale[:20], *extra[:20]); return not stale and not extra
    for g in GENERATED_DIRS: shutil.rmtree(os.path.join(RES, g), ignore_errors=True)
    for p, d in files.items():
        f = os.path.join(RES, p); os.makedirs(os.path.dirname(f), exist_ok=True)
        with open(f, "w") as fh: json.dump(d, fh, indent=1 if p.endswith("variants.json") or "lang" in p else None, separators=None if "lang" in p or p.endswith("variants.json") else (",", ":")); fh.write("\n")
    print(f"{len(VARIANTS)} hand-written, {n_flora} from {len(flora_db)} ecoregion profiles; "
          f"{len(table)} variants ({len(palettes)} with leaf palettes), {len(placed) + len(flora.files)} feature files")
    return True


if __name__ == "__main__":
    a = [x for x in sys.argv[1:] if not x.startswith("--")]
    ok = generate(Sources(*a), check="--check" in sys.argv)
    sys.exit(0 if ok else 1)
