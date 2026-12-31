#!/usr/bin/env python3
"""Makes the two halberds: pictures, models, recipes. usage: halberds.py

Colours: 1-5 metal dark to light, e f the flat of the axe, w W o shaft light to dark, b B d grip.
The numbers in HALBERDS must match Jab.STATS.
"""
import json
from pathlib import Path

from PIL import Image, ImageOps

RES = Path(__file__).resolve().parents[1] / "src/main/resources"
ID = "elysium_combat"
STEEL = {"1": "322933", "2": "4c424c", "3": "7c7b7c", "4": "a4a2a4", "5": "f7f3f9", "w": "6e4023", "W": "4d2919", "o": "28190a", "b": "3a506c", "B": "487c96", "d": "2d3e54", "e": "7c7b7c", "f": "5b565b"}
ADAMANT = {"1": "752802", "2": "9a550a", "3": "e9b115", "4": "fad64a", "5": "ffffff", "w": "3b393b", "W": "31292a", "o": "111111", "b": "9a550a", "B": "e9b115", "d": "752802", "e": "4d494d", "f": "31292a"}

HALBERDS = {
    "steel": dict(colours=STEEL, base="minecraft:iron_spear", alloy="minecraft:resin_brick", item="minecraft:stone_spear", damage=6, speed=0.7, wear=2000,
                  repair=["minecraft:iron_ingot"], extra={}, name={}),
    "adamant": dict(colours=ADAMANT, base="minecraft:diamond_spear", alloy="minecraft:netherite_ingot", item="minecraft:netherite_spear", damage=7, speed=0.9, wear=4000,
                    repair=["minecraft:diamond_block", "minecraft:netherite_scrap"], name={"color": "gold"},
                    extra={"minecraft:stored_enchantments": {"minecraft:sharpness": 1, "minecraft:unbreaking": 2, "matcha:adamant_weapon": 1}}),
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
        repair = [line(("item." if "block" not in r else "block.") + r.replace(":", ".")) for r in h["repair"]]
        # as Matcha makes its claymores: a base-metal weapon, an alloy and the template
        put(f"data/{ID}/recipe/{name}.json", {"type": "minecraft:smithing_transform", "template": "minecraft:netherite_upgrade_smithing_template",
            "base": h["base"], "addition": h["alloy"], "result": {"id": h["item"], "components": {
                "minecraft:max_damage": h["wear"], "minecraft:item_name": {"translate": f"item.{ID}.{name}", **h["name"]}, "minecraft:item_model": f"{ID}:{name}",
                "minecraft:attribute_modifiers": [modifier("attack_damage", h["damage"] - 1), modifier("attack_speed", h["speed"] - 4)],
                "minecraft:lore": [line("desc.kleispack.attack_damage", str(h["damage"]), colour="dark_green"), line("desc.kleispack.cooldown", str(h["speed"]), colour="dark_green"),
                                   line("desc.kleispack.repaired_with", colour="gray"), *repair],
                "minecraft:tooltip_display": {"hidden_components": ["minecraft:attribute_modifiers"]}, "minecraft:repairable": {"items": h["repair"]},
                "minecraft:enchantment_glint_override": False,
                # no shove of its own: that goes the way you face, and would pull those behind you through you
                "minecraft:piercing_weapon": {"deals_knockback": False, "dismounts": True, "sound": "minecraft:entity.player.attack.sweep", "hit_sound": "minecraft:item.spear.hit"},
                "minecraft:custom_data": {f"{ID}:halberd": True, **({"has_intrinsic_enchants": 1, "version": 1} if h["extra"] else {})}, **h["extra"]}}})


if __name__ == "__main__":
    main()
