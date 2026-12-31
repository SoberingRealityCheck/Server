#!/usr/bin/env python3
"""Fetch the art of the northern animals and lay it out for the mod: art.py OUT [--from DIR]

The models, coats and voices are other people's work, and two of the three may not be passed on, so they are not in this public
repository. This takes them from the released mods, checked by hash, while the jar is built. --from DIR reads jars already there.
  moose               Naturalist 2.1.2 (Starfish Studios, crispytwig). Its shape is code under the MIT licence: geo/moose*.json here
  caribou, musk ox    Biodiverse 2.1
"""
import argparse, hashlib, io, json, pathlib, re, subprocess, zipfile

JARS = {
    "naturalist": ("https://cdn.modrinth.com/data/F8BQNPWX/versions/FA2DESX9/naturalist-2.1.2-fabric-26.3.jar", 
                   "9808cd08a773241c83938d91725ab164ae6b53dfac9599274846518c66754cfd50d7d327f3bb47a07c490893a6182e7ed0bc3b674f2c7ad9eb54b80bede900fe"),
    "biodiverse": ("https://cdn.modrinth.com/data/iah6MV6u/versions/3R8ftmXs/Biodiverse-2.1.jar", 
                   "0c6e75695afbdab000fc2d81f3486ecb11b5444a6de302b218972db01630ffe939829638bafc4563b514126262889338253b46012aef23d4090ab3a6b1e734a2"),
}
COATS = {"naturalist": {"moose/moose": "moose", "moose/moose_baby": "moose_calf"},
         "biodiverse": {"caribou": "caribou", "cariboubaby": "caribou_calf", "muskox": "musk_ox", "muskox2": "musk_ox_shedding"}}
# Bone names of Biodiverse's models: ours. None leaves the bone out but keeps what hangs from it.
BONES = {"neck": "head", "leg": "leg_fr", "leg2": "leg_fl", "leg3": "leg_br", "leg4": "leg_bl"}

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("out", type=pathlib.Path)
ap.add_argument("--from", dest="have", type=pathlib.Path)
a = ap.parse_args()
assets = a.out / "assets/elysium_north"
cache = a.have or a.out.parent / "art"
cache.mkdir(parents=True, exist_ok=True)


def jar(name):
    url, sha = JARS[name]
    path = cache / url.rsplit("/", 1)[1]
    if not path.exists():
        subprocess.run(["curl", "-sfL", "-o", str(path), url], check=True)
    if hashlib.sha512(path.read_bytes()).hexdigest() != sha:
        raise SystemExit(f"{path} is not the file this was made with")
    return zipfile.ZipFile(path)


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def box(c, pivot):
    """A Bedrock cube as one of ours: u, v, corner from the pivot, whole-pixel size, how far it is drawn out each way."""
    o, s, i = c["origin"], c["size"], c.get("inflate", 0)
    uv = c["uv"]
    if isinstance(uv, dict):        # face by face, but always laid out as the usual box
        size = [uv["north"]["uv_size"][0], uv["north"]["uv_size"][1], uv["east"]["uv_size"][0]]
        at = [uv["east"]["uv"][0], uv["up"]["uv"][1]]
    else:
        size, at = [int(v) for v in s], uv
    grow = [(s[k] - size[k]) / 2 + i for k in range(3)]
    x, y, z = pivot[0] - o[0] - s[0], pivot[1] - o[1] - s[1], o[2] - pivot[2]
    return [*at, *(round(v + (s[k] - size[k]) / 2, 5) for k, v in enumerate((x, y, z))), *size, *(round(g, 5) for g in grow)]


def shape(raw):
    g = json.loads(raw)["minecraft:geometry"][0]
    made, top = {}, []
    for b in g["bones"]:
        px, py, pz = b["pivot"]
        cubes = b.get("cubes", [])
        name = BONES.get(b["name"], b["name"])
        up = made.get(b.get("parent"))
        at = [up["pivot"][0] - px, up["pivot"][1] - py, pz - up["pivot"][2]] if up else [-px, 24 - py, pz]
        turn = [round(v * 3.14159265 / 180, 5) for v in b.get("rotation", [0, 0, 0])]
        part = {"name": name, "at": [round(v, 5) for v in at], "turn": turn, "boxes": [], "parts": []}
        antlers = [c for c in cubes if name == "head" and b["name"] == "neck" and c["origin"][1] > 31.3 and c["size"][0] in (2, 14)]
        part["boxes"] = [box(c, b["pivot"]) for c in cubes if c not in antlers]
        if antlers:
            part["parts"].append({"name": "antlers", "at": [0, 0, 0], "turn": [0, 0, 0], "boxes": [box(c, b["pivot"]) for c in antlers]})
        # both models hold a part called head inside another; ours is the one that has the skull
        if b["name"] == "head" and not cubes: part["name"] = "head_root"
        (up["part"]["parts"] if up else top).append(part)
        made[b["name"]] = {"pivot": b["pivot"], "part": part}
    d = g["description"]
    return json.dumps({"size": [d["texture_width"], d["texture_height"]], "parts": top}, indent=1).encode()


nat, bio = jar("naturalist"), jar("biodiverse")
for have, z, folder in (("naturalist", nat, "assets/naturalist/textures/entity"), ("biodiverse", bio, "assets/biodiverse/textures/entities")):
    for src, name in COATS[have].items():
        put(assets / f"textures/entity/{name}.png", z.read(f"{folder}/{src}.png"))
put(assets / "geo/caribou.json", shape(bio.read("assets/biodiverse/geo/caribou.geo.json")))
put(assets / "geo/musk_ox.json", shape(bio.read("assets/biodiverse/geo/muskox.geo.json")))

sounds = {}
def sound(event, name, data):
    put(assets / f"sounds/{name}.ogg", data)
    sounds.setdefault(event, {"subtitle": "subtitles.elysium_north." + event, "sounds": []})["sounds"].append("elysium_north:" + name)

for n in sorted(nat.namelist()):
    if m := re.fullmatch(r"assets/naturalist/sounds/mob/moose/(baby/)?([a-z]+)(\d)\.ogg", n):
        calf, what, i = m.groups()
        sound(f"moose.{'calf_' if calf else ''}{what}", f"moose/{'calf_' if calf else ''}{what}{i}", nat.read(n))
for event, files in {"musk_ox.idle": ("musk_ox1", "musk_ox2", "musk_ox3"), "musk_ox.hurt": ("musk_oxhurt",),
                     "caribou.idle": ("reindeer_1", "reindeer_2"), "caribou.hurt": ("reindeer_hurt",)}.items():
    for f in files:
        sound(event, f"{event.split('.')[0]}/{f}", bio.read(f"assets/biodiverse/sounds/{f}.ogg"))
put(assets / "sounds.json", json.dumps(sounds, indent=1).encode())
print("art for", assets)
