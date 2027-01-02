#!/usr/bin/env python3
"""Fetch the creatures' models, skins and voices and lay them out for the mod: art.py OUT

They are other people's work, and some may not be passed on, so they are not in this public repository. This takes them from the
authors' own repositories, at fixed commits, while the jar is built.
  Alex's Mobs (Alexthe666)                  warped toad, dropbear, crimson mosquito, soul vulture, froststalker, bone serpent, rocky roller, spectre; the rhinoceros's voice
  Infernal Expansion (Infernal Studios)     glowsilk moth, voline, pyrno, blackstone dwarf, basalt giant, cerobeetle, warpbeetle, glowsquito, blindsight, embody, shroomloin
  Jaden's Nether Expansion (Jaden and team) vessel, banshee, carcass, stampede, warphopper
  Dungeons Mobs (Infamous Misadventures)    whisperer and its vines, dyed here for the crimson and warped forests
"""
import concurrent.futures, hashlib, json, pathlib, subprocess, sys
import dye
import javageo

AM = "AlexModGuy/AlexsMobs/09755dade2cfbdf14839e026d3af446f9d3ff843/src/main/"
IE = "infernalstudios/Infernal-Expansion/5d9ecd72b51de70efea7b6550752fc58c6322c6f/src/main/"
JNE = "ThatJadenXgamer/Jadens-Nether-Expansion/94128a47c8b0f6200b2ad8f0e270bb641c794871/"
DM = "Infamous-Misadventures/Dungeons-Mobs/f04b11e7b3672776599fd15ad98a61c53f63b182/src/main/resources/assets/dungeons_mobs/"
AMM, IEM, JNM = AM + "java/com/github/alexthe666/alexsmobs/client/model/Model", IE + "java/org/infernalstudios/infernalexp/client/entity/model/", JNE + "frontend/netherexp_mobs/"
AMA, IEA, JNA = AM + "resources/assets/alexsmobs/", IE + "resources/assets/infernalexp/", JNE + "src/main/resources/assets/netherexp/"
AMT, IET, JNT, DMT = AMA + "textures/entity/", IEA + "textures/entity/", JNA + "textures/entity/", DM + "textures/entity/jungle/"

MODELS = {name: AMM + f + ".java" for name, f in {"toad": "WarpedToad", "dropbear": "DropBear", "mosquito": "CrimsonMosquito", "vulture": "SoulVulture", "froststalker": "Froststalker",
                                                  "serpent": "BoneSerpentHead", "serpent_body": "BoneSerpentTail", "roller": "RockyRoller", "spectre": "Spectre"}.items()}
MODELS |= {name: IEM + f + "Model.java" for name, f in {"moth": "GlowsilkMoth", "voline": "Voline", "pyrno": "Pyrno", "dwarf": "BlackstoneDwarf", "giant": "BasaltGiant", "cerobeetle": "Cerobeetle",
                                                        "warpbeetle": "Warpbeetle", "glowsquito": "Glowsquito", "blindsight": "Blindsight", "embody": "Embody", "shroomloin": "Shroomloin"}.items()}
MODELS |= {"vessel": JNM + "VesselModel.java", "banshee": JNM + "BansheeModel.java", "carcass": JNM + "CarcassModel.java", "stampede": JNM + "stampede/StampedeModel.java",
           "warphopper": JNM + "warphopper/warphopper.geo.json", "whisperer": DM + "geo/whisperer.geo.json", "vine": DM + "geo/quick_growing_vine.geo.json"}
# parts of a model that are not the creature: armour it might wear, and so on
SPARE = {"whisperer": ("armor", "bipedCape", "bipedPotionSlot")}
SKINS = {"toad": AMT + "warped_toad", "toad_glow": AMT + "warped_toad_glow", "dropbear": AMT + "dropbear", "dropbear_glow": AMT + "dropbear_eyes",
         "mosquito": AMT + "crimson_mosquito", "mosquito_blood": AMT + "crimson_mosquito_blood", "moth": IET + "glowsilk_moth", "moth_glow": IET + "glowsilk_moth_glow",
         "vulture": AMT + "soul_vulture/soul_vulture", "vulture_glow": AMT + "soul_vulture/soul_vulture_glow", "froststalker": AMT + "froststalker",
         "serpent": AMT + "bone_serpent_head", "serpent_body": AMT + "bone_serpent_mid", "serpent_tail": AMT + "bone_serpent_tail", "roller": AMT + "rocky_roller", "roller_angry": AMT + "rocky_roller_angry",
         "spectre": AMT + "spectre", "spectre_glow": AMT + "spectre_glow", "spectre_lead": AMT + "spectre_lead",
         "voline": IET + "voline", "voline_glow": IET + "voline_glow", "voline_tired": IET + "voline_tired", "voline_tired_glow": IET + "voline_tired_glow", "pyrno": IET + "pyrno",
         "dwarf": IET + "blackstone_dwarf", "dwarf_glow": IET + "blackstone_dwarf_glow", "giant": IET + "basalt_giant", "giant_glow": IET + "basalt_giant_glow", "cerobeetle": IET + "cerobeetle",
         "warpbeetle": IET + "warpbeetle/warpbeetle", "glowsquito": IET + "glowsquitoid", "glowsquito_glow": IET + "glowsquitoid_glow", "blindsight": IET + "blindsight", "blindsight_glow": IET + "blindsight_glow",
         "embody": IET + "embody", "embody_glow": IET + "embody_glow",
         "vessel": JNT + "vessel", "vessel_glow": JNT + "vessel_glow", "banshee": JNT + "banshee", "carcass": JNT + "carcass/carcass", "carcass_glow": JNT + "carcass/carcass_glow",
         "carcass_risen": JNT + "carcass/carcass_reanimated", "stampede": JNT + "stampede/stampede", "stampede_glow": JNT + "stampede/stampede_glow", "warphopper": JNT + "warphopper"}
SKINS |= {f"shroomloin_{k}{g}": IET + f"shroomloin/{k}{g}" for k in ("crimson", "warped", "red", "brown") for g in ("", "_glow")}
# grown in our forests: the jungle's green becomes the crimson's or the warped's own color
DYED = {f"{name}_{wood}": (DMT + src, wood) for name, src in (("whisperer", "whisperer"), ("vine", "quick_growing_vine")) for wood in ("crimson", "warped")}
DYES = {"crimson": ((38, 8, 18), (120, 24, 34), (206, 62, 48)), "warped": ((10, 34, 40), (16, 104, 98), (62, 196, 168))}


def numbered(where, n, first=0): return [f"{where}{i}" for i in range(first, first + n)]


AS, IS, JS, DS = AMA + "sounds/", IEA + "sounds/entity/", JNA + "sounds/mob/", DM + "sounds/entities/"
VOICES = {f"toad.{k}": numbered(AS + f"warped_toad_{k}_", 3) for k in ("idle", "hurt")}
VOICES |= {"dropbear.idle": numbered(AS + "dropbear_idle_", 3), "dropbear.hurt": numbered(AS + "dropbear_hurt_", 2), "mosquito.loop": [AS + "mosquito_loop"],
           "mosquito.hurt": numbered(AS + "mosquito_hurt_", 2), "mosquito.die": numbered(AS + "mosquito_die_", 2)}
VOICES |= {f"moth.{k}": [IS + f"glowsilk_moth/glowsilk_moth_{k}"] for k in ("ambient", "hurt", "death")}
VOICES |= {f"{name}.{k}": numbered(AS + f"{src}_{k}_", n) for name, src, idle, hurt in (("vulture", "soul_vulture", 3, 2), ("froststalker", "froststalker", 5, 2), ("serpent", "bone_serpent", 4, 3),
           ("roller", "rocky_roller", 4, 2), ("spectre", "spectre", 5, 3), ("pyrno", "rhinoceros", 3, 2)) for k, n in (("idle", idle), ("hurt", hurt))}
VOICES |= {"roller.roll": numbered(AS + "rocky_roller_earthquake_", 3)}
VOICES |= {f"{name}.{k}": [IS + f"{src}/{src}_{f}"] for name, src in (("voline", "voline"), ("giant", "basalt_giant"), ("cerobeetle", "cerobeetle"), ("warpbeetle", "warpbeetle"), ("embody", "embody"), ("shroomloin", "shroomloin"))
           for k, f in (("idle", "ambient"), ("hurt", "hurt"), ("die", "death")) if (name, k) != ("voline", "die")}
VOICES |= {"glowsquito.idle": numbered(IS + "glowsquito/loop", 4, 1), "glowsquito.hurt": numbered(IS + "glowsquito/hit", 4, 1), "glowsquito.die": [IS + "glowsquito/death1"],
           "blindsight.idle": numbered(IS + "blindsight/blindsight_ambient_", 3, 1), **{f"blindsight.{k}": [IS + f"blindsight/blindsight_{f}"] for k, f in (("hurt", "hurt"), ("die", "death"), ("leap", "leap"))}}
VOICES |= {"vessel.idle": numbered(JS + "vessel/idle", 3, 1), "vessel.hurt": numbered(JS + "vessel/hurt", 4, 1), "vessel.die": [JS + "vessel/death1"], "vessel.warn": [JS + "vessel/warn"],
           "banshee.idle": numbered(JS + "banshee/idle", 4, 1), "banshee.hurt": numbered(JS + "banshee/hurt", 3, 1), "banshee.die": [JS + "banshee/death"], "banshee.scream": [JS + "banshee/shoot"], "banshee.stun": [JS + "banshee/stun"],
           "carcass.idle": [JS + "carcass/hurt2"], "carcass.hurt": numbered(JS + "carcass/hurt", 3, 1), "carcass.die": [JS + "carcass/death"], "carcass.rise": [JS + "carcass/reanimate"],
           "stampede.idle": numbered(JS + "stampede/idle", 6, 1), "stampede.hurt": numbered(JS + "stampede/hurt", 3, 1), "stampede.die": numbered(JS + "stampede/death", 3, 1), "stampede.hungry": [JS + "stampede/hungry"],
           "warphopper.idle": numbered(JS + "warphopper/idle", 4, 1), "warphopper.hurt": numbered(JS + "warphopper/hurt", 3, 1), "warphopper.die": [JS + "warphopper/death"]}
VOICES |= {"whisperer.idle": numbered(DS + "whisperer/idle_vocal", 3, 1), "whisperer.hurt": numbered(DS + "whisperer/hurt_vocal", 3, 1), "whisperer.call": [DS + "whisperer/summon_qgv_vocal"],
           "vine.burst": numbered(DS + "quick_growing_vine/burst", 3, 1), "vine.down": numbered(DS + "quick_growing_vine/burst_down", 3, 1), "vine.hurt": numbered(DS + "quick_growing_vine/hurt", 3, 1), "vine.die": numbered(DS + "quick_growing_vine/death", 3, 1)}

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


def model(name, src):
    text = get(src).decode()
    shape = javageo.bedrock(json.loads(text)) if src.endswith(".json") else javageo.shape(text)
    def keep(parts): return [dict(p, parts=keep(p["parts"])) for p in parts if not p["name"].startswith(SPARE.get(name, ("\0",)))]
    return dict(shape, parts=keep(shape["parts"]))


with concurrent.futures.ThreadPoolExecutor(12) as pool:
    list(pool.map(get, [*MODELS.values(), *(s + ".png" for s in SKINS.values()), *{s + ".png" for s, _ in DYED.values()}, *(f + ".ogg" for v in VOICES.values() for f in v)]))
for name, src in MODELS.items(): put(out / f"geo/{name}.json", json.dumps(model(name, src)).encode())
for name, src in SKINS.items(): put(out / f"textures/entity/{name}.png", get(src + ".png"))
for name, (src, wood) in DYED.items(): put(out / f"textures/entity/{name}.png", dye.dye(get(src + ".png"), DYES[wood]))
sounds = {}
for event, files in VOICES.items():
    for i, src in enumerate(files): put(out / f"sounds/{event.replace('.', '/')}{i}.ogg", get(src + ".ogg"))
    sounds[event] = {"subtitle": "subtitles.elysium_netherlife." + event, "sounds": [f"elysium_netherlife:{event.replace('.', '/')}{i}" for i in range(len(files))]}
put(out / "sounds.json", json.dumps(sounds).encode())
