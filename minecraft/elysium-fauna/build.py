#!/usr/bin/env python3
"""Regional animal skins: build ../overrides/mods/elysium_fauna.jar from skins.yaml and textures/.

usage: build.py   (needs PyYAML; run again after adding region biomes to elysium-atlas)

A data-only mod using Naturalist's data-driven variants. Naturalist picks one when an animal spawns: those
whose `biomes` hold the biome, by weight, and the pick is saved with the animal. A variant file has one weight,
so each (skin, ecoregion) pair gets its own file and tag: `elysium_fauna:<skin>/<ecoregion>`, an id that does
not change when a weight does. data/elysium_fauna/species.json in the jar lists every skin for other mods. Naturalist's default variant has no `biomes` and so only
applies where no skin of ours does.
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
           "vulture": ("naturalist:entity/vulture", "naturalist:entity/vulture/vulture_baby")}


def build(skins, biomes):
    """{path in the jar: json or bytes}. biomes: ids of every regional variant biome."""
    files = {"fabric.mod.json": {
        "schemaVersion": 1, "id": NS, "version": "0.1.0", "name": "Elysium Fauna",
        "description": "Regional animal skins (data and textures only).", "environment": "*",
        "depends": {"fabricloader": ">=0.19.0", "fabric-api": "*", "naturalist": "*", "minecraft": "~26.2"}}}
    index = {}
    for species, entries in skins.items():
        if species not in DEFAULT: raise ValueError(f"unknown species {species}")
        for skin, s in entries.items():
            tex = s.get("texture")
            if tex:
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
                files[f"data/{NS}/tags/worldgen/biome/skins/{species}/{name}.json"] = {
                    "values": [{"id": i, "required": False} for i in ids]}
                v = {"texture": adult, "biomes": f"#{NS}:skins/{species}/{name}", "weight": int(w)}
                if baby: v["baby_texture"] = baby
                files[f"data/{NS}/naturalist/{species}_variant/{name}.json"] = v
                entry["regions"][eco] = int(w)
                entry["variants"].append(f"{NS}:{name}")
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
