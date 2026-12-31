#!/usr/bin/env python3
"""Makes the halberds: pictures, models, recipes. usage: halberds.py

Colours: 1-5 metal dark to light, e f the flat of the axe, w W o shaft light to dark, b B d grip.
The numbers in HALBERDS must match Jab.STATS.
"""
import json
from pathlib import Path

from PIL import Image, ImageOps

RES = Path(__file__).resolve().parents[1] / "src/main/resources"
ID = "elysium_combat"
# from Matcha's spears of the same alloy
SHAKUDO = {"1": "30212c", "2": "453040", "3": "73475a", "4": "965773", "5": "c887a3", "w": "734543", "W": "603432", "o": "231012", "b": "80654a", "B": "b29477", "d": "514539", "e": "73475a", "f": "563849"}
HEPATIZON = {"1": "472927", "2": "553836", "3": "7f5c46", "4": "ac7b5c", "5": "c69d6e", "w": "734543", "W": "603432", "o": "231012", "b": "80654a", "B": "b29477", "d": "514539", "e": "7f5c46", "f": "6a483e"}
ELECTRUM = {"1": "604f37", "2": "7e6848", "3": "b19a67", "4": "e1d38f", "5": "fff8c3", "w": "67442d", "W": "523809", "o": "2a1a09", "b": "907a56", "B": "ceb277", "d": "422a0f", "e": "b19a67", "f": "907a56"}

COPPER = dict(base="minecraft:copper_spear", item="minecraft:stone_spear", wear=1500, repair="minecraft:copper_block")
# the alloys that have no claymore. Each keeps what its Matcha spear has: enchantments, and hepatizon's quicker step
HALBERDS = {
    "shakudo": dict(COPPER, colours=SHAKUDO, alloy="minecraft:shulker_shell", damage=8, speed=0.8, name="#c96691", enchantments={"matcha:shakudo_weapon": 1}),
    "hepatizon": dict(COPPER, colours=HEPATIZON, alloy="minecraft:phantom_membrane", damage=8, speed=0.9, name="#ac7b5c", enchantments={"minecraft:lunge": 3}, step=0.0105),
    "electrum": dict(colours=ELECTRUM, base="minecraft:diamond_spear", alloy="minecraft:heart_of_the_sea", item="minecraft:netherite_spear", damage=9, speed=0.9, wear=3000,
                     repair="minecraft:diamond_block", name="yellow", enchantments={"minecraft:smite": 4, "minecraft:looting": 2, "matcha:warding_2": 1}),
}


def put(path, data):
    path = RES / path
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def paint(size, colours, half, middle, blade, narrow, flare, spike, beak, grip, butt):
    """A shaft along the diagonal, point at the top right. half: of the shaft. The axe sits `middle` px down from the point, stands
    out `blade` px, `narrow` px to a side at the shaft and `flare` more at its edge; opposite it a beak."""
    metal = {}
    for y in range(size):
        for x in range(size):
            down, out = (size - 1 - x + y) / 2 ** 0.5, (size - 1 - x - y) / 2 ** 0.5     # along the shaft; towards the axe's edge
            at, far = down - middle, out / blade
            width = narrow + flare * max(far, 0) ** 1.7
            bow = 1 - 0.13 * (at / (narrow + flare)) ** 2               # the edge is a shallow curve
            if 0 < far <= bow and abs(at) <= width:
                metal[x, y] = "5" if far > bow - 1.1 / blade else "4" if far > bow - 2.2 / blade else "e" if at < 0 else "f"
            elif 0 < -out <= beak and abs(at) <= narrow * (1 + out / beak) + 0.35:
                metal[x, y] = "3" if at < 0 else "2"
            elif down < spike and abs(out) <= half * min(1, 0.4 + down / spike):
                metal[x, y] = "5" if out > 0.3 else "4" if out > -0.3 else "2"
            elif abs(out) <= half and down >= spike - 1:
                long = down / (size * 2 ** 0.5)
                metal[x, y] = ("342" if long > butt else "bBd" if grip[0] < long < grip[1] else "wWo")[0 if out > 0.3 else 1 if out > -0.3 else 2]
    img = Image.new("RGBA", (size, size))
    for (x, y), c in metal.items():
        # the axe's rim, away from the light, is dark
        if c in "ef" and any((x + i, y + j) not in metal for i, j in ((1, 0), (0, 1), (-1, 0), (0, -1))):
            c = "1" if c == "f" else "2"
        img.putpixel((x, y), tuple(bytes.fromhex(colours[c])) + (255,))
    return img


def line(key, *words, colour="dark_gray"):
    return {"translate": key, **({"with": list(words)} if words else {}), "color": colour, "italic": False}


def main():
    art = RES / f"assets/{ID}/textures/item"
    art.mkdir(parents=True, exist_ok=True)
    for metal, h in HALBERDS.items():
        name = f"{metal}_halberd"
        paint(16, h["colours"], 0.8, 6.8, 6.2, 1.3, 2.9, 3.9, 3.4, (0.55, 0.72), 0.88).save(art / f"{name}.png")
        ImageOps.mirror(paint(32, h["colours"], 0.8, 11.5, 8.6, 1.7, 4.4, 6.5, 5, (0.45, 0.62), 0.93)).save(art / f"{name}_in_hand.png")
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
                "minecraft:custom_data": {f"{ID}:halberd": True, "has_intrinsic_enchants": 1, "version": 1}, "minecraft:stored_enchantments": h["enchantments"]}}})


if __name__ == "__main__":
    main()
