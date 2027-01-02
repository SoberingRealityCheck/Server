#!/usr/bin/env python3
"""Makes the halberds: pictures, models, recipes. usage: halberds.py

The pictures come from halberd_art.py. The numbers in HALBERDS must match Jab.STATS.
"""
import json
from pathlib import Path

from halberd_art import draw

RES = Path(__file__).resolve().parents[1] / "src/main/resources"
ID = "elysium_combat"
COPPER = dict(base="minecraft:copper_spear", item="minecraft:stone_spear", wear=1500, repair="minecraft:copper_block")
# the alloys that have no claymore. Each keeps what its Matcha spear has: enchantments, and hepatizon's quicker step
HALBERDS = {
    "shakudo": dict(COPPER, alloy="minecraft:shulker_shell", damage=8, speed=0.8, name="#c96691", enchantments={"matcha:shakudo_weapon": 1}),
    "hepatizon": dict(COPPER, alloy="minecraft:phantom_membrane", damage=8, speed=0.9, name="#ac7b5c", enchantments={"minecraft:lunge": 3}, step=0.0105),
    "electrum": dict(base="minecraft:diamond_spear", alloy="minecraft:heart_of_the_sea", item="minecraft:netherite_spear", damage=9, speed=0.9, wear=3000,
                     repair="minecraft:diamond_block", name="yellow", enchantments={"minecraft:smite": 4, "minecraft:looting": 2, "matcha:warding_2": 1}),
}


def put(path, data):
    path = RES / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def line(key, *words, colour="dark_gray"):
    return {"translate": key, **({"with": list(words)} if words else {}), "color": colour, "italic": False}


def main():
    # names their wide cut; Intrinsic.java puts it on. No cost, and in no tag, so no table, trader or chest has it
    nothing = {"base": 0, "per_level_above_first": 0}
    put(f"data/{ID}/enchantment/reaping.json", {"description": {"translate": f"enchantment.{ID}.reaping"}, "supported_items": sorted({h["item"] for h in HALBERDS.values()}),
        "weight": 1, "max_level": 1, "min_cost": nothing, "max_cost": nothing, "anvil_cost": 0, "slots": ["mainhand"]})
    art = RES / f"assets/{ID}/textures/item"
    art.mkdir(parents=True, exist_ok=True)
    for metal, h in HALBERDS.items():
        name = f"{metal}_halberd"
        draw(metal, 16).save(art / f"{name}.png")
        draw(metal, 32).save(art / f"{name}_in_hand.png")
        model = lambda n: {"type": "minecraft:model", "model": f"{ID}:item/{n}"}
        put(f"assets/{ID}/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"{ID}:item/{name}"}})
        put(f"assets/{ID}/models/item/{name}_in_hand.json", {"parent": "minecraft:item/spear_in_hand", "textures": {"layer0": f"{ID}:item/{name}_in_hand"}})
        put(f"assets/{ID}/items/{name}.json", {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
            "cases": [{"when": ["gui", "ground", "fixed", "on_shelf"], "model": model(name)}], "fallback": model(f"{name}_in_hand")}, "swap_animation_scale": 1.95})
        modifier = lambda what, much: {"type": f"minecraft:{what}", "id": what, "amount": round(much, 2), "operation": "add_value", "slot": "mainhand"}
        step = h.get("step")
        # as Matcha makes its claymores: a base-metal weapon, an alloy and the template
        put(f"data/{ID}/recipe/{name}.json", {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
            "base": h["base"], "addition": h["alloy"], "result": {"id": h["item"], "components": {
                "minecraft:max_damage": h["wear"], "minecraft:item_name": {"translate": f"item.{ID}.{name}", "color": h["name"]}, "minecraft:item_model": f"{ID}:{name}",
                "minecraft:attribute_modifiers": [modifier("attack_damage", h["damage"] - 1), modifier("attack_speed", h["speed"] - 4),
                                                  *([{**modifier("movement_speed", 0), "id": name, "amount": step}] if step else [])],
                "minecraft:lore": [line("desc.kleispack.attack_damage", str(h["damage"]), colour="dark_green"), line("desc.kleispack.cooldown", str(h["speed"]), colour="dark_green"),
                                   *([line("desc.kleispack.speed_attribute", "+0.01", colour="dark_green")] if step else []),
                                   line("desc.kleispack.repaired_with", colour="gray"), line("block." + h["repair"].replace(":", "."))],
                "minecraft:tooltip_display": {"hidden_components": ["minecraft:attribute_modifiers"]}, "minecraft:repairable": {"items": [h["repair"]]},
                "minecraft:enchantment_glint_override": False,
                # no shove of its own: that goes the way you face, and would pull those behind you through you
                "minecraft:piercing_weapon": {"deals_knockback": False, "dismounts": True, "sound": "minecraft:item.spear.attack", "hit_sound": "minecraft:item.spear.hit"},
                "minecraft:custom_data": {f"{ID}:halberd": True, "has_intrinsic_enchants": 1, "version": 1}, "minecraft:stored_enchantments": h["enchantments"] | {f"{ID}:reaping": 1}}}})


if __name__ == "__main__":
    main()
