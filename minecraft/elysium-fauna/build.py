#!/usr/bin/env python3
"""Regional animal skins: build ../overrides/mods/elysium_fauna.jar from skins.yaml and textures/.

usage: build.py   (needs PyYAML; run again after adding region biomes to elysium-atlas)

A data-only mod using Naturalist's data-driven variants. Naturalist picks one when an animal spawns: those
whose `biomes` hold the biome, by weight, and the pick is saved with the animal. A variant file has one weight,
so each (skin, ecoregion) pair gets its own file and tag: `elysium_fauna:<skin>/<ecoregion>`, an id that does
not change when a weight does. data/elysium_fauna/species.json in the jar lists every skin for other mods. Naturalist's default variant has no `biomes` and so only
applies where no skin of ours does. A skin with `replaced_by` keeps its files, so that saved animals still load, but
never spawns.
"""
import json, sys, zipfile
from pathlib import Path
import yaml

NS = "elysium_fauna"
HERE = Path(__file__).resolve().parent
BIOMES = HERE.parent / "elysium-atlas/src/main/resources/elysium_atlas/variants.json"
TEX = HERE / "textures"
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
        "schemaVersion": 1, "id": NS, "version": "0.4.0", "name": "Elysium Fauna",
        "description": "Regional animal skins (data and textures only).", "environment": "*",
        "depends": {"fabricloader": ">=0.19.0", "fabric-api": "*", "naturalist": "*", "minecraft": "~26.2"}}}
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
            for eco, w in s["range"].items():
                eco = str(eco)
                ids = sorted(b for b in biomes if b.startswith(f"elysium:eco/{eco}/"))
                if not ids: raise ValueError(f"{species}/{skin}: no biomes for ecoregion {eco}")
                name = f"{skin}/{eco}"
                # Naturalist only rattles and envenoms a snake whose id path is exactly "rattlesnake"
                vid = f"{NS}.{skin}.{eco}:rattlesnake" if s.get("rattles") else f"{NS}:{name}"
                vns, vpath = vid.split(":")
                files[f"data/{NS}/tags/worldgen/biome/skins/{species}/{name}.json"] = {
                    "values": [] if "replaced_by" in s else [{"id": i, "required": False} for i in ids]}
                v = {"texture": adult, "biomes": f"#{NS}:skins/{species}/{name}", "weight": int(w)}
                if baby: v["baby_texture"] = baby
                if species in OVERRIDE: v["priority"] = 1
                files[f"data/{vns}/naturalist/{species}_variant/{vpath}.json"] = v
                if species == "lizard":  # the dropped tail looks up the lizard's id in its own registry
                    files[f"data/{vns}/naturalist/lizard_tail_variant/{vpath}.json"] = {
                        "texture": texture(files, f"{tex}_tail")}
                entry["regions"][eco] = int(w)
                entry["variants"].append(vid)
    files["data/minecraft/tags/worldgen/biome/spawns_snow_foxes.json"] = {"values": [
        {"id": b, "required": False} for b in sorted(biomes) if b.split("/")[1] in TUNDRA]}
    files[f"data/{NS}/species.json"] = index
    return files


def main():
    skins = yaml.safe_load((HERE / "skins.yaml").read_text())
    files = build(skins, json.loads(BIOMES.read_text())["variants"])
    with zipfile.ZipFile(OUT, "w") as z:
        for name, data in sorted(files.items()):
            info = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))  # fixed time: same input, same jar
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, data if isinstance(data, bytes) else json.dumps(data, indent=1) + "\n")
    print(f"wrote {OUT} ({OUT.stat().st_size // 1024} KB, {len(files)} files)")


if __name__ == "__main__":
    main()
