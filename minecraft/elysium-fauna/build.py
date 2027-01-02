#!/usr/bin/env python3
"""Regional animals: build ../overrides/mods/elysium_fauna.jar from skins.yaml, textures/, species/, regions/, homes.yaml and src/.

usage: build.py   (needs PyYAML, Java 25 and MC_CP like elysium-guide/build.sh; run again after adding region biomes to elysium-atlas)

forms.json in the jar holds every region's animals, each with its coat, name and text (species/README.md): the mod's code paints
them and the Field Guide has a page for each. The looks of skins.yaml use Naturalist's data-driven variants. Naturalist picks one when an animal spawns: those
whose `biomes` hold the biome, by weight, and the pick is saved with the animal. A variant file has one weight,
so each (skin, ecoregion) pair gets its own file and tag: `elysium_fauna:<skin>/<ecoregion>`, an id that does
not change when a weight does. data/elysium_fauna/species.json in the jar lists every skin for other mods. Naturalist's default variant has no `biomes` and so only
applies where no skin of ours does. A skin with `replaced_by` keeps its files, so that saved animals still load, but
never spawns. So do the regions of `left`, where a skin no longer appears.
"""
import re, json, os, subprocess, sys, tempfile, zipfile
from pathlib import Path
import yaml
import arrivals

NS = "elysium_fauna"
HERE = Path(__file__).resolve().parent
BIOMES = HERE.parent / "elysium-atlas/src/main/resources/elysium_atlas/variants.json"
TEX = HERE / "textures"
RULES = HERE.parent / "overrides/config/elysium-seasonal-spawns"
CLIMATE = HERE.parent / "seasonal-spawns/res/elysium_seasonal_spawns/climate.txt"
WINTRY = 13  # the coldest month's mean below which seasonal-spawns gives a region four seasons
OUT = HERE.parent / "overrides/mods/elysium_fauna.jar"
DEFAULT = {"deer": ("naturalist:entity/deer/deer", "naturalist:entity/deer/deer_baby"),
           "turkey": ("naturalist:entity/turkey", None),
           "vulture": ("naturalist:entity/vulture", "naturalist:entity/vulture/vulture_baby"),
           "black_bear": ("naturalist:entity/black_bear/black_bear", "naturalist:entity/black_bear/black_bear_baby"),
           "boar": ("naturalist:entity/boar", "naturalist:entity/boar_baby"),
           "snake": ("naturalist:entity/snake/green_snake", None),
           "lizard": ("naturalist:entity/lizard/brown", None),
           "duck": ("naturalist:entity/duck/duck", "naturalist:entity/duck/duck_baby")}
# Naturalist has its own biome picks for these (rattlesnake, coral snake, gecko); priority 1 replaces them
OVERRIDE = {"snake", "lizard"}
VANILLA = {"cow", "pig", "wolf"}  # Minecraft's own data-driven variants: by biome, no weights
# rabbits have no variants in the game, so Entity Texture Features swaps their textures by biome
TUNDRA = {str(e) for e in (404, 405, 407, 408, 409, 410, 411, 412, 413, 414, 415, 416, 417, 419, 421)}  # arctic foxes
WINTER = "0-3 18-23"  # early November to early April
RABBIT_BASES = ["brown", "salt", "black", "white", "white_splotched", "gold", "toast"]


def tag(files, path, ecos, biomes, skin):
    ids = []
    for eco in ecos:
        found = sorted(b for b in biomes if b.startswith(f"elysium:eco/{eco}/"))
        if not found: raise ValueError(f"{skin}: no biomes for ecoregion {eco}")
        ids += found
    files[f"data/{NS}/tags/worldgen/biome/{path}.json"] = {"values": [{"id": i, "required": False} for i in ids]}
    return ids


def texture(files, name):
    """Copy textures/<name>.png into the jar and return its asset id."""
    f = TEX / f"{name}.png"
    if not f.is_file(): raise ValueError(f"no texture {name}.png")
    files[f"assets/{NS}/textures/entity/skins/{name}.png"] = f.read_bytes()
    return f"{NS}:entity/skins/{name}"


def vanilla_variant(files, species, skin, s, biomes):
    tag(files, f"skins/{species}/{skin}", [str(e) for e in s["range"]], biomes, skin)
    # priority 2 beats Minecraft's own picks (0 and 1); the bison (10) still wins where it lives
    when = [{"priority": 2, "condition": {"type": "minecraft:biome", "biomes": f"#{NS}:skins/{species}/{skin}"}}]
    name = s["texture"]
    if species == "wolf":
        v = {"assets": {k: texture(files, name + x) for k, x in (("wild", ""), ("tame", "_tame"), ("angry", "_angry"))},
             "baby_assets": {k: texture(files, name + x + "_baby") for k, x in (("wild", ""), ("tame", "_tame"), ("angry", "_angry"))}}
    else:
        v = {"asset_id": texture(files, name), "baby_asset_id": texture(files, name + "_baby")}
    v["spawn_conditions"] = when
    files[f"data/{NS}/{species}_variant/{skin}.json"] = v


def rabbit_rules(files, entries, biomes):
    """One properties file per rabbit texture. Rules go from first to last and the first that fits wins, so regions with
    the same skins and weights share a rule. A skin with `winter` turns white for half of the year, or all of it in the
    regions of `white`: elysiumTerm is the solar term (0 is early February), a rule elysium-north adds to Entity Texture Features."""
    numbers = {}  # texture -> its number in the file names, 2 and up (1 is the texture itself)
    groups = {}   # ((texture, weight), ...) by season -> biomes
    for eco in sorted({int(e) for s in entries.values() for e in s["range"]}):
        found = sorted(b for b in biomes if b.startswith(f"elysium:eco/{eco}/"))
        if not found: raise ValueError(f"rabbit: no biomes for ecoregion {eco}")
        here = [(s, int(s["range"][eco])) for s in entries.values() if eco in s["range"]]
        look = lambda cold: tuple((s["winter"] if "winter" in s and (cold or eco in s.get("white", [])) else s["texture"], w) for s, w in here)
        if look(True) != look(False): groups.setdefault((WINTER, look(True)), []).extend(found)
        groups.setdefault((None, look(False)), []).extend(found)
    rules = []
    for n, ((when, look), ids) in enumerate(sorted(groups.items(), key=lambda g: g[0][0] is None), 1):
        for t, _ in look: numbers.setdefault(t, len(numbers) + 2)
        rules.append(f"textures.{n}={' '.join(str(numbers[t]) for t, _ in look)}\n"
                     f"weights.{n}={' '.join(str(w) for _, w in look)}\nbiomes.{n}={' '.join(ids)}\n"
                     + (f"elysiumTerm.{n}={when}\n" if when else ""))
    root = "assets/minecraft/optifine/random/entity/rabbit"
    for t in numbers:
        for age in ("", "_baby"): texture(files, t + age)
    for base in RABBIT_BASES:
        for age in ("", "_baby"):
            files[f"{root}/rabbit_{base}{age}.properties"] = "".join(rules).encode()
            for t, n in numbers.items():
                files[f"{root}/rabbit_{base}{age}{n}.png"] = (TEX / f"{t}{age}.png").read_bytes()


def build(skins, biomes):
    """{path in the jar: json or bytes}. biomes: ids of every regional variant biome."""
    files = {"fabric.mod.json": {
        "schemaVersion": 1, "id": NS, "version": "0.7.2", "name": "Elysium Fauna",
        "description": "Every region's own animals: looks, coats and who lives where.", "environment": "*",
        "entrypoints": {"main": ["dev.elysium.fauna.ElysiumFauna"], "client": ["dev.elysium.fauna.client.ElysiumFaunaClient"]},
        "mixins": ["elysium_fauna.mixins.json"],
        "depends": {"fabricloader": ">=0.19.0", "fabric-api": "*", "naturalist": "*", "elysium_guide": ">=0.11.7", "minecraft": "~26.2"}}}
    index = {}
    for species, entries in skins.items():
        if species == "rabbit" or species in VANILLA:
            if species == "rabbit": rabbit_rules(files, entries, biomes)
            for skin, s in entries.items():
                if species in VANILLA: vanilla_variant(files, species, skin, s, biomes)
                index[f"{NS}:{species}/{skin}"] = {
                    "entity": f"minecraft:{species}", "name": s["name"], "latin": s["latin"],
                    "texture": f"{NS}:textures/entity/skins/{s['texture']}.png",
                    "regions": {str(e): int(w) for e, w in s["range"].items()},
                    # empty for rabbits: there is no saved variant, only the region
                    "variants": [f"{NS}:{skin}"] if species in VANILLA else []}
            continue
        if species not in DEFAULT: raise ValueError(f"unknown species {species}")
        for skin, s in entries.items():
            tex = s.get("texture")
            if tex and tex.startswith("naturalist:"):  # one of Naturalist's own, by name
                adult, baby = tex, None
            elif tex:
                if not (TEX / f"{tex}.png").is_file(): raise ValueError(f"{species}/{skin}: no texture {tex}.png")
                adult = f"{NS}:entity/skins/{tex}"
                for f in (f"{tex}.png", f"{tex}_baby.png"):
                    if (TEX / f).is_file(): files[f"assets/{NS}/textures/entity/skins/{f}"] = (TEX / f).read_bytes()
                baby = f"{adult}_baby" if (TEX / f"{tex}_baby.png").is_file() else DEFAULT[species][1]
            else:
                adult, baby = DEFAULT[species]
            entry = index[f"{NS}:{species}/{skin}"] = {
                "entity": f"naturalist:{species}", "name": s["name"], "latin": s["latin"],
                "texture": adult.replace(":", ":textures/") + ".png", "regions": {}, "variants": []}
            for eco, w in {**s["range"], **{e: 1 for e in s.get("left", [])}}.items():
                left = eco in s.get("left", [])
                eco = str(eco)
                ids = sorted(b for b in biomes if b.startswith(f"elysium:eco/{eco}/"))
                if not ids: raise ValueError(f"{species}/{skin}: no biomes for ecoregion {eco}")
                name = f"{skin}/{eco}"
                # Naturalist only rattles and envenoms a snake whose id path is exactly "rattlesnake"
                vid = f"{NS}.{skin}.{eco}:rattlesnake" if s.get("rattles") else f"{NS}:{name}"
                vns, vpath = vid.split(":")
                files[f"data/{NS}/tags/worldgen/biome/skins/{species}/{name}.json"] = {
                    "values": [] if left or "replaced_by" in s else [{"id": i, "required": False} for i in ids]}
                v = {"texture": adult, "biomes": f"#{NS}:skins/{species}/{name}", "weight": int(w)}
                if baby: v["baby_texture"] = baby
                if species in OVERRIDE: v["priority"] = 1
                files[f"data/{vns}/naturalist/{species}_variant/{vpath}.json"] = v
                if species == "lizard":  # the dropped tail looks up the lizard's id in its own registry
                    files[f"data/{vns}/naturalist/lizard_tail_variant/{vpath}.json"] = {
                        "texture": texture(files, f"{tex}_tail")}
                if left: continue
                entry["regions"][eco] = int(w)
                entry["variants"].append(vid)
    files["data/minecraft/tags/worldgen/biome/spawns_snow_foxes.json"] = {"values": [
        {"id": b, "required": False} for b in sorted(biomes) if b.split("/")[1] in TUNDRA]}
    files[f"data/{NS}/species.json"] = index
    return files


def color(c):
    c = str(c).lstrip("#")
    return int("".join(x * 2 for x in c) if len(c) == 3 else c, 16)


def coat(s):
    """A species' coat as the mod reads it: see species/README.md."""
    out = {"paint": {k: [color(v)] for k, v in s.get("parts", {}).items()}}
    if "ramp" in s: out["paint"]["ramp"] = [color(c) for c in s["ramp"]]
    if "swaps" in s: out["swaps"] = [[color(a), color(b), near] for a, b, near in s["swaps"]]
    for k in ("texture", "winter"):
        if k in s: out[k] = s[k]
    return out


def library(batch=None):
    """Every species of species/, by slug. batch: only the shared files and species/new/<batch>.yaml, while several people write."""
    out = {}
    new = [HERE / f"species/new/{batch}.yaml"] if batch else sorted((HERE / "species/new").glob("*.yaml"))
    for f in sorted((HERE / "species").glob("*.yaml")) + [n for n in new if n.exists()]:
        for slug, s in yaml.safe_load(f.read_text()).items():
            if slug in out: raise ValueError(f"{slug} is in species/ twice")
            s["entity"] = [s["entity"]] if isinstance(s["entity"], str) else s["entity"]
            out[slug] = s
    return out


HABITATS = ["wood", "grass", "scrub", "rock", "marsh", "stream", "deep"]  # in the order of Home.java's bits


def habitats(species):
    """The ground each species lives on, by species, as bits for Home.java; 0 is anywhere. From habitats.yaml."""
    h = yaml.safe_load((HERE / "habitats.yaml").read_text())
    bits = lambda words: sum(1 << HABITATS.index(w) for w in words.split())
    own, entities = {}, {e for s in species.values() for e in s["entity"]}
    for words, slugs in h["species"].items():
        for slug in slugs.split():
            if slug not in species: raise ValueError(f"habitats.yaml: no species {slug}")
            if slug in own: raise ValueError(f"habitats.yaml: {slug} is there twice")
            own[slug] = bits(words)
    for e in h["creatures"]:
        if e not in entities: raise ValueError(f"habitats.yaml: no species is a {e}")
    return {k: own.get(k, bits(h["creatures"].get(s["entity"][0], ""))) for k, s in species.items()}


def seasons():
    """Entity -> how much of it is about in spring, summer, autumn and winter, its best season 1: the rows for any biome of
    ../seasonal-spawns' rules. The Field Guide draws its ring of the year from them."""
    out = {}
    for f in sorted(RULES.glob("*.rules")):
        for part in re.split(r"(?m)^\[", f.read_text())[1:]:
            part = re.sub(r"(?m)^#.*\n", "", part)
            animals = re.search(r"(?m)^animals\s*=(.*(?:\n[ \t]+\S.*)*)", part)
            row = re.search(r"(?m)^any\s*=\s*([\d.]+)\s+([\d.]+)\s+([\d.]+)\s+([\d.]+)\s*(?:#.*)?$", part)
            if not animals or not row: continue
            year = [float(x) for x in row.groups()]
            if max(year) > 0:
                for a in animals[1].split(): out[a] = [round(x / max(year), 2) for x in year]
    return out


def forms(index, only=None, batch=None):
    """forms.json: each region's animals, one of its own for every species that lives there. index: species.json."""
    species, regions, names, texts, used = library(batch), {}, {}, {}, {}
    home = habitats(species)
    for f in sorted((HERE / "regions").glob("*.yaml")):
        eco = f.stem
        if only and eco not in only: continue
        r = yaml.safe_load(f.read_text())
        here = []
        shorts = [species[s].get("short", species[s]["name"]) for s in r["animals"] if s in species]
        for slug, a in r["animals"].items():
            if slug not in species: raise ValueError(f"{eco}: no species {slug}")
            s = species[slug]
            skin = s.get("skin")
            if skin and eco not in index[f"{NS}:{skin}"]["regions"]: raise ValueError(f"{eco}: {slug} wears {skin}, which skins.yaml doesn't have there")
            kind = s["entity"][0].split(":")[1]
            short = s.get("short", s["name"])
            if shorts.count(short) > 1: short = s["name"]  # two chickadees in one region: both by their full names
            form = {"id": f"{NS}:{kind}/{slug}/{eco}", "species": slug, "entities": s["entity"], "weight": a["weight"],
                    "name": a.get("name") or f"{r['place']} {short}", "latin": a.get("latin", s["latin"]), "text": a["text"]}
            if skin: form["skin"] = skin
            if home[slug]: form["home"] = home[slug]
            if skin or "old" in s: form["like"] = skin or s["old"]
            if "dusty" in a: form["dusty"] = a["dusty"]
            for what, seen in ((form["name"], names), (form["text"], texts)):
                if what in seen: raise ValueError(f"{form['id']} and {seen[what]} both have: {what}")
                seen[what] = form["id"]
            here.append(form)
            used[slug] = s
        worn = {k[len(NS) + 1:] for k, v in index.items() if eco in v["regions"]}
        entities = {e for x in here for e in x["entities"]}
        for w in sorted(worn - {x.get("like") for x in here}):
            if index[f"{NS}:{w}"]["entity"] in entities: raise ValueError(f"{eco}: skins.yaml puts {w} here, but the region has no animal for it")
        regions[eco] = {"place": r["place"], "stray": r["stray"], "drawn": r["drawn"],
                        "cast": {**r["cast"], "dust": color(r["cast"]["dust"])}, "forms": here}
    birds = [(f, int(eco)) for eco, r in regions.items() for f in r["forms"] if arrivals.is_bird(species[f["species"]])]
    if not only:
        lives = {}
        for f, eco in birds: lives.setdefault(f["species"], []).append(eco)
        when = arrivals.calendar(lives)
        for f, eco in birds: f.update({k: v for k, v in (when[f["species"], eco] or {}).items() if k != "when"})
    rules, winters = seasons(), {int(e): float(cold) for e, cold, _ in map(str.split, CLIMATE.read_text().splitlines())}
    for eco, r in regions.items():
        # Where winter is mild the year is wet and dry instead, and differs from biome to biome.
        if winters.get(int(eco), 99) < WINTRY:
            for f in r["forms"]:
                if "turns" not in f: f["seasons"] = rules.get(f["entities"][0], [1, 1, 1, 1])
    # The cranes come and go by the terms of their scene.
    crane = json.loads((HERE.parent / "elysium-moments/src/main/resources/elysium_moments/moments.json").read_text())["crane"]
    for eco, r in regions.items():
        for f in r["forms"]:
            if f["entities"] == ["elysium_moments:crane"]:
                first, last = crane["meadows"].get(eco, (min(crane["terms"]), max(crane["terms"])))
                f["seasons"] = [int(first <= term <= last) for term in range(24)]
    homes = yaml.safe_load((HERE / "homes.yaml").read_text())
    return {"species": {k: coat(s) for k, s in used.items()}, "shore": homes["shore"], "scene": sorted(homes["scene"]), "regions": regions}


def classes(files):
    """Compile src/ into the jar."""
    cp = os.environ.get("MC_CP")
    if not cp: sys.exit("set MC_CP to the client compile classpath (elysium-guide/build.sh)")
    mods = HERE.parent / "overrides/mods"
    with tempfile.TemporaryDirectory() as out:
        cp = ":".join([cp, str(mods / "elysium_guide.jar"), str(mods / "elysium-seasonal-spawns.jar"), str(HERE.parent / "server-overrides/mods/elysium_atlas.jar")])
        done = subprocess.run([os.environ.get("JAVA_HOME", "") and os.environ["JAVA_HOME"] + "/bin/javac" or "javac", "--release", "25", "-proc:none",
                        "-Xlint:-classfile", "-d", out, "-cp", cp, *map(str, (HERE / "src/main/java").rglob("*.java"))])
        if done.returncode: sys.exit("src/ does not compile")
        for c in Path(out).rglob("*.class"): files[str(c.relative_to(out))] = c.read_bytes()
    for f in (HERE / "src/main/resources").rglob("*.*"): files[str(f.relative_to(HERE / "src/main/resources"))] = f.read_bytes()


def main():
    skins = yaml.safe_load((HERE / "skins.yaml").read_text())
    files = build(skins, json.loads(BIOMES.read_text())["variants"])
    files[f"data/{NS}/forms.json"] = forms(files[f"data/{NS}/species.json"])
    classes(files)
    with zipfile.ZipFile(OUT, "w") as z:
        for name, data in sorted(files.items()):
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))  # fixed time: same input, same jar
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, data if isinstance(data, bytes) else json.dumps(data, indent=1) + "\n")
    print(f"wrote {OUT} ({OUT.stat().st_size // 1024} KB, {len(files)} files)")


if __name__ == "__main__":
    main()
