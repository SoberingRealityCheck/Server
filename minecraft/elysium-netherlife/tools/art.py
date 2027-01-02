#!/usr/bin/env python3
"""Fetch the creatures' models, skins and voices and lay them out for the mod: art.py OUT

They are other people's work, and some may not be passed on, so they are not in this public repository. This takes them from the
authors' own repositories, at fixed commits, while the jar is built.
  warped toad, dropbear, crimson mosquito   Alex's Mobs (Alexthe666)
  glowsilk moth                             Infernal Expansion (Infernal Studios)
"""
import hashlib, json, pathlib, subprocess, sys
import javageo

AM = "AlexModGuy/AlexsMobs/09755dade2cfbdf14839e026d3af446f9d3ff843/src/main/"
IE = "infernalstudios/Infernal-Expansion/5d9ecd72b51de70efea7b6550752fc58c6322c6f/src/main/"
AMA, IEA = AM + "resources/assets/alexsmobs/", IE + "resources/assets/infernalexp/"
MODELS = {"toad": AM + "java/com/github/alexthe666/alexsmobs/client/model/ModelWarpedToad.java",
          "dropbear": AM + "java/com/github/alexthe666/alexsmobs/client/model/ModelDropBear.java",
          "mosquito": AM + "java/com/github/alexthe666/alexsmobs/client/model/ModelCrimsonMosquito.java",
          "moth": IE + "java/org/infernalstudios/infernalexp/client/entity/model/GlowsilkMothModel.java"}
SKINS = {"toad": AMA + "textures/entity/warped_toad", "toad_glow": AMA + "textures/entity/warped_toad_glow",
         "dropbear": AMA + "textures/entity/dropbear", "dropbear_glow": AMA + "textures/entity/dropbear_eyes",
         "mosquito": AMA + "textures/entity/crimson_mosquito", "mosquito_blood": AMA + "textures/entity/crimson_mosquito_blood",
         "moth": IEA + "textures/entity/glowsilk_moth", "moth_glow": IEA + "textures/entity/glowsilk_moth_glow"}
VOICES = {f"toad.{k}": [AMA + f"sounds/warped_toad_{k}_{i}" for i in range(3)] for k in ("idle", "hurt")}
VOICES |= {"dropbear.idle": [AMA + f"sounds/dropbear_idle_{i}" for i in range(3)], "dropbear.hurt": [AMA + f"sounds/dropbear_hurt_{i}" for i in range(2)],
           "mosquito.loop": [AMA + "sounds/mosquito_loop"], "mosquito.hurt": [AMA + f"sounds/mosquito_hurt_{i}" for i in range(2)],
           "mosquito.die": [AMA + f"sounds/mosquito_die_{i}" for i in range(2)]}
VOICES |= {f"moth.{k}": [IEA + f"sounds/entity/glowsilk_moth/glowsilk_moth_{k}"] for k in ("ambient", "hurt", "death")}

out = pathlib.Path(sys.argv[1]) / "assets/elysium_netherlife"
cache = pathlib.Path(sys.argv[1]).parent / "art"
cache.mkdir(parents=True, exist_ok=True)


def get(path):
    have = cache / (hashlib.sha1(path.encode()).hexdigest()[:16] + "_" + path.rsplit("/", 1)[1])
    if not have.exists():
        subprocess.run(["curl", "-sfL", "--retry", "3", "-o", str(have), "https://raw.githubusercontent.com/" + path], check=True)
    return have.read_bytes()


def put(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


for name, src in MODELS.items(): put(out / f"geo/{name}.json", json.dumps(javageo.shape(get(src).decode())).encode())
for name, src in SKINS.items(): put(out / f"textures/entity/{name}.png", get(src + ".png"))
sounds = {}
for event, files in VOICES.items():
    for i, src in enumerate(files): put(out / f"sounds/{event.replace('.', '/')}{i}.ogg", get(src + ".ogg"))
    sounds[event] = {"subtitle": "subtitles.elysium_netherlife." + event, "sounds": [f"elysium_netherlife:{event.replace('.', '/')}{i}" for i in range(len(files))]}
put(out / "sounds.json", json.dumps(sounds).encode())
