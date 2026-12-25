#!/usr/bin/env python3
"""Write the resource pack (built into elysium_atlas) that mixes Rain World music into the base music.

    python3 tools/rain_world_mix.py <minecraft assets dir> <mods dir>

The Rain World Music Pack marks every event "replace": true. This pack sits
above it, replaces those same events again, and lists the base tracks plus the
Rain World ones, with each side getting half of the event's weight. The .ogg
files still come from the original zip, which stays untouched.

Loudness: a Rain World track louder than the median base track of its event
(file loudness plus the volume setting, from music_loudness.json) is turned down
to that median. Base volumes are left as they are.

The game weighs a nested event reference by the referenced event's total
weight, so weights are kept small and references stay 50/50 on their own.

<assets dir> has indexes/ and objects/; <mods dir> holds the Wilder Wild and
Biomes O' Plenty jars. Run again when either mod or Minecraft is updated.
"""
import json
import math
import statistics
import sys
import zipfile
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "elysium-atlas/src/main/resources/resourcepacks/rain_world_mix"

# Rain World tracks per event, from the pack's sounds.json, minus the ones it
# lists but does not ship (grubs, reactor_core, arpish).
FOREST = "garbage_worms lovely_arps sky_sprite"
JUNGLE = "wandering_cut metal_canopy proxima garbage_city_shuffle"
DRY = "bio-engineering onto_a_new_dawn ambient_arp rain urban_jungle wind_chimes"
SNOW = "trusted_component chilblain_grace sheer_ice_torrent"
RAIN_WORLD = {
    "menu": "sundown",
    "creative": "kayava rooftops",
    "credits": "deep_ghosts",
    "dragon": "threat-metropolis_night",
    "end": "past_echoes underhang fading_light skywhale_ride stargazer ponder",
    "game": "freq_shift big_moth lovely_arps wind_chimes light_beams",
    "under_water": "the_captain",
    "overworld.meadow": "downpour lantern_mice silicon the_coast lonesound",
    "overworld.forest": FOREST,
    "overworld.flower_forest": FOREST,
    "overworld.grove": FOREST,
    "overworld.jungle": JUNGLE,
    "overworld.sparse_jungle": JUNGLE,
    "overworld.bamboo_jungle": JUNGLE,
    "overworld.swamp": "all_thats_left nest_in_metal bell_of_gesture bio_bop cup_and_handle",
    "overworld.old_growth_taiga": "swaying_fronds the_wet_moist cup_and_handle",
    "overworld.desert": DRY,
    "overworld.badlands": DRY,
    "overworld.cherry_grove": "raindeer_ride crystalline evening_at_peace come_and_go",
    "overworld.frozen_peaks": SNOW,
    "overworld.snowy_slopes": SNOW,
    "overworld.jagged_peaks": "stargazer",
    "overworld.stony_peaks": "stargazer",
    "overworld.deep_dark": "dustcloud ancient flicker sparking_pendulum distance light_of_hope",
    "overworld.dripstone_caves": "lack_of_comfort mud_pits mist_engine afterhours",
    "overworld.sulfur_caves": "lack_of_comfort freq_shift mud_pits mist_engine",
    "overworld.lush_caves": "the_wet_moist emotion_thread maze_of_soil",
    "nether.nether_wastes": "white_lizard black_moonlight eyes_of_iron random_fate grumblebum",
    "nether.soul_sand_valley": "floes fading_light bloom",
    "nether.basalt_deltas": "underhang stone_heads efflorescence light_of_hope",
    "nether.crimson_forest": "ferrous_forest deep_energy orange_lizard",
    "nether.warped_forest": "dark_sus albino old_growth lost_city",
}


LOUDNESS = json.loads((Path(__file__).resolve().parent / "music_loudness.json").read_text())


def loudness(sound):
    """LUFS as played, or None if the file was not measured (another mod's)."""
    s = {"name": sound} if isinstance(sound, str) else sound
    lufs = LOUDNESS.get(s["name"].split(":")[-1])
    return None if lufs is None else lufs + 20 * math.log10(s.get("volume", 1))


def rain_world(track, target):
    """A Rain World sound entry, turned down to target LUFS if it is louder. Never turned up."""
    name = f"rainworld/{track}"
    if name not in LOUDNESS:
        sys.exit(f"{name} has no loudness: run tools/music_loudness.py")
    entry = {"name": f"minecraft:{name}", "stream": True}
    if target is not None and LOUDNESS[name] > target:
        entry["volume"] = round(10 ** ((target - LOUDNESS[name]) / 20), 3)
    return entry


def median_loudness(sounds):
    levels = [l for s in sounds if not is_event(s) for l in [loudness(s)] if l is not None]
    return statistics.median(levels) if levels else None


def weight(sound):
    return 1 if isinstance(sound, str) else sound.get("weight", 1)


def is_event(sound):
    return isinstance(sound, dict) and sound.get("type") == "event"


def mix(base, tracks, target=None):
    """base file entries plus Rain World tracks of equal total weight.

    target (LUFS) is for events whose base is only references to other events.
    """
    target = median_loudness(base) or target
    files = [s for s in base if not is_event(s)]
    total = sum(map(weight, files))
    if not total:  # vanilla has no warped forest music
        return base + [rain_world(t, target) for t in tracks]
    k = math.ceil(len(tracks) / total)  # every track needs weight >= 1
    out = []
    for s in base:
        if not is_event(s) and k > 1:
            s = {**({"name": s} if isinstance(s, str) else s), "weight": k * weight(s)}
        out.append(s)
    each, extra = divmod(k * total, len(tracks))
    for n, t in enumerate(tracks):
        out.append({**rain_world(t, target), "weight": each + (n < extra)})
    return out


def write(rel, obj):
    path = OUT / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n")


def jar_json(mods, pattern, member):
    jar = next(mods.glob(pattern))
    with zipfile.ZipFile(jar) as z:
        return json.loads(z.read(member))


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    assets, mods = Path(sys.argv[1]), Path(sys.argv[2])
    index = json.loads(max(assets.glob("indexes/*.json")).read_text())["objects"]
    digest = index["minecraft/sounds.json"]["hash"]
    vanilla = json.loads((assets / "objects" / digest[:2] / digest).read_text())
    # Wilder Wild's "extra music" pack appends to two vanilla events.
    wilder = jar_json(mods, "WilderWild-*.jar", "resourcepacks/wilder_extra_music/assets/minecraft/sounds.json")

    events = {}
    game = median_loudness(vanilla["music.game"]["sounds"])
    for name, tracks in RAIN_WORLD.items():
        key = f"music.{name}"
        base = vanilla[key]["sounds"] + wilder.get(key, {}).get("sounds", [])
        events[key] = {"replace": True, "sounds": mix(base, tracks.split(), game)}
    write("assets/minecraft/sounds.json", events)

    # Biomes O' Plenty's own event: append only, so its tracks stay.
    key = "music.overworld.nostalgic"
    bop = jar_json(mods, "BiomesOPlenty-*.jar", "assets/biomesoplenty/sounds.json")[key]["sounds"]
    added = mix(bop, FOREST.split(), game)[len(bop):]
    write("assets/biomesoplenty/sounds.json", {key: {"sounds": added}})

    write("pack.mcmeta", {"pack": {"description": "Rain World music mixed into the base music",
                                   "min_format": 75, "max_format": 99}})


if __name__ == "__main__":
    main()
