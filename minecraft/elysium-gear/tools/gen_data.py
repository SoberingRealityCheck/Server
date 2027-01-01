#!/usr/bin/env python3
"""Writes the recipes, enchantments, tags, names and item definitions. Edit the numbers here and re-run."""
import json
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "src/main/resources"
GEAR = "elysium_gear:"
FIBER, MACHINE, TEMPLATE = GEAR + "carbon_fiber", GEAR + "thinking_machine", GEAR + "glider_upgrade_template"


def write(path, data):
    p = RES / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(data, indent=2) + "\n")


def data(path, value):
    write(f"data/elysium_gear/{path}.json", value)


# glider upgrade: the same item with new components, so Reliable Gliders still treats it as its glider
data("recipe/carbon_glider", {
    "type": "minecraft:smithing_transform",
    "template": TEMPLATE, "base": "reliable_gliders:glider", "addition": FIBER,
    "result": {"id": "reliable_gliders:glider", "components": {
        "minecraft:item_name": {"translate": "item.elysium_gear.carbon_glider"},
        "minecraft:custom_data": {"elysium_carbon": True},
        "minecraft:custom_model_data": {"strings": ["carbon"]},
        "minecraft:rarity": "rare",
    }},
})
# Carbon Leather: Tattered Leather with the same template. Only the components change, so dye, wear, trim and enchantments
# stay. Its name differs from Matcha's, which keeps Matcha's own item updates away from it.
# piece: item, slot, armor (Sturdy Leather has 2 5 3 2, iron 2 6 5 2), name, attribute, the enchantments that name its power (Intrinsic.java puts them on)
LEATHER = {
    "mask": ("helmet", "head", 2, "Carbon Leather Mask", ("oxygen_bonus", 3), ["Fathom"]),
    "pauldron": ("chestplate", "chest", 6, "Carbon Leather Pauldron", None, ["Cliffhanger"]),
    "trousers": ("leggings", "legs", 4, "Carbon Leather Trousers", ("water_movement_efficiency", 0.66), ["Undertow"]),
    "boots": ("boots", "feet", 2, "Carbon Leather Boots", None, ["Sidewinder", "Ricochet"]),
}
SAFE_FALL, WEAR = 3, 1000     # wear as Matcha's Steel, Adamant and Electrum armor
VERSION = 2                   # raise with Intrinsic.VERSION when a number here changes: the pieces players own follow
# what Sturdy Leather has, by the same names and as strong (matcha/loot_table/equipment/sturdy_leather)
STURDY = {"mask": {"minecraft:projectile_protection": 3}, "pauldron": {"minecraft:projectile_protection": 4}, "trousers": {"minecraft:projectile_protection": 3},
          "boots": {"minecraft:projectile_protection": 2, "minecraft:feather_falling": 2, "matcha:traversal": 1}}
STEP = {"boots": 1}
ENDGAME = {"minecraft:unbreaking": 2}     # as Matcha's Adamant armor
LEATHER_NAMES = {}
for piece, (item, slot, armor, name, extra, powers) in LEATHER.items():
    key = f"item.elysium_gear.carbon_leather_{piece}"
    LEATHER_NAMES |= {key: name} | {f"enchantment.elysium_gear.{p.lower()}": p for p in powers}
    stats = [("armor", armor), ("safe_fall_distance", SAFE_FALL)] + ([extra] if extra else []) + ([("step_height", STEP[piece])] if piece in STEP else [])
    plain = {"italic": False}
    data(f"recipe/carbon_leather_{piece}", {
        "type": "minecraft:smithing_transform",
        "template": TEMPLATE, "base": f"minecraft:leather_{item}", "addition": FIBER,
        "result": {"id": f"minecraft:leather_{item}", "components": {
            "minecraft:item_name": {"translate": key},
            "minecraft:item_model": f"{GEAR}carbon_leather_{piece}",
            "minecraft:equippable": {"slot": slot, "asset_id": GEAR + "carbon_leather"},
            "minecraft:custom_data": {"elysium_carbon": True, "elysium_version": VERSION},
            # waiting here, so that the base's own enchantments stay: Intrinsic.java adds them
            "minecraft:stored_enchantments": STURDY[piece] | ENDGAME | {GEAR + p.lower(): 1 for p in powers},
            "minecraft:rarity": "uncommon",     # the game raises it one step for the enchantment
            "minecraft:enchantment_glint_override": False,
            "minecraft:max_damage": WEAR,
            "minecraft:repairable": {"items": FIBER},
            "minecraft:attribute_modifiers": [
                {"type": f"minecraft:{stat}", "id": f"elysium_gear:carbon_leather_{piece}", "amount": amount,
                 "operation": "add_value", "slot": slot} for stat, amount in stats],
            "minecraft:tooltip_display": {"hidden_components": ["minecraft:attribute_modifiers"]},
            # Matcha's own lines, with its icons
            "minecraft:lore": [
                {"translate": "desc.kleispack.armour", "with": [str(armor)], "color": "dark_green", **plain},
                {"translate": "desc.kleispack.fall_height_attribute", "with": [str(SAFE_FALL)], "color": "dark_green", **plain},
                *([{"translate": "desc.kleispack.step_height", "with": [str(STEP[piece])], "color": "dark_green", **plain}] if piece in STEP else []),
            ],
        }},
    })
    tint = [{"type": "minecraft:dye", "default": -6265536}]
    write(f"assets/elysium_gear/items/carbon_leather_{piece}.json",
          {"model": {"type": "minecraft:model", "model": f"elysium_gear:item/carbon_leather_{piece}", "tints": tint}})
    # Matcha's own leather under our carbon; the mask is ours, as in elysium-armor
    under = {"mask": ["elysium_gear:item/carbon_leather_mask_base"], "boots": ["minecraft:item/leather_boots"]}.get(
        piece, [f"minecraft:item/leather_{item}", f"minecraft:item/leather_{item}_overlay"])
    write(f"assets/elysium_gear/models/item/carbon_leather_{piece}.json", {"parent": "minecraft:item/generated",
          "textures": {f"layer{i}": t for i, t in enumerate([*under, f"elysium_gear:item/carbon_leather_{piece}"])}})
# worn without elysium-armor, or by a child: plain leather
look = [{"texture": "minecraft:leather", "dyeable": {"color_when_undyed": -6265536}}, {"texture": "minecraft:leather_overlay"}]
write("assets/elysium_gear/equipment/carbon_leather.json", {"layers": {"humanoid": look, "humanoid_leggings": look}})

# templates copy like vanilla ones, so one find is enough for a group of friends
data("recipe/glider_upgrade_template_copy", {
    "type": "minecraft:crafting_shaped", "category": "misc",
    "key": {"C": FIBER, "T": TEMPLATE, "M": "minecraft:phantom_membrane"},
    "pattern": ["CTC", "CMC"],
    "result": {"id": TEMPLATE, "count": 2},
})
data("recipe/grappling_hook", {
    "type": "minecraft:crafting_shaped", "category": "equipment",
    "key": {"C": FIBER, "H": "minecraft:tripwire_hook", "S": "minecraft:string"},
    "pattern": [" CH", " SC", "S  "],
    "result": {"id": GEAR + "grappling_hook"},
})


def unlock(recipe, item, ns="elysium_gear"):
    """Shows a recipe in the recipe book once you have held its telling ingredient."""
    data(f"advancement/recipes/{recipe}", {
        "parent": "minecraft:recipes/root",
        "criteria": {
            "has": {"trigger": "minecraft:inventory_changed", "conditions": {"items": [{"items": item}]}},
            "known": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": f"{ns}:{recipe}"}},
        },
        "requirements": [["has", "known"]],
        "rewards": {"recipes": [f"{ns}:{recipe}"]},
    })


unlock("carbon_glider", TEMPLATE)
for piece in LEATHER:
    unlock(f"carbon_leather_{piece}", TEMPLATE)
unlock("glider_upgrade_template_copy", TEMPLATE)
unlock("grappling_hook", FIBER)
unlock("longshot_book", FIBER)
unlock("force_shield_book", MACHINE)
unlock("emp_book", MACHINE)


def book(name, ingredients):
    data(f"recipe/{name}_book", {
        "type": "minecraft:crafting_shapeless", "category": "misc",
        "ingredients": ["minecraft:book", *ingredients],
        "result": {"id": "minecraft:enchanted_book",
                   "components": {
            "minecraft:stored_enchantments": {GEAR + name: 1},
            "minecraft:lore": [{"translate": f"enchantment.elysium_gear.{name}.icons", "color": "white", "italic": False}, ""],
        }},
    })


book("force_shield", [MACHINE, FIBER, FIBER])
book("longshot", [FIBER, FIBER, FIBER, "minecraft:string"])
book("emp", [MACHINE, FIBER, "minecraft:redstone"])


def enchantment(name, items, slot):
    data(f"enchantment/{name}", {
        "description": {"translate": f"enchantment.elysium_gear.{name}"},
        "supported_items": items, "weight": 1, "max_level": 1,
        "min_cost": {"base": 25, "per_level_above_first": 0},
        "max_cost": {"base": 50, "per_level_above_first": 0},
        "anvil_cost": 2, "slots": [slot],
    })


def intrinsic(name, item, slot):
    """As Matcha's built-in ones: no cost, and in no tag, so no table, trader or chest has it."""
    data(f"enchantment/{name}", {
        "description": {"translate": f"enchantment.elysium_gear.{name}"},
        "supported_items": item, "weight": 1, "max_level": 1,
        "min_cost": {"base": 0, "per_level_above_first": 0},
        "max_cost": {"base": 0, "per_level_above_first": 0},
        "anvil_cost": 0, "slots": [slot],
    })


for item, slot, *_, powers in LEATHER.values():
    for power in powers:
        intrinsic(power.lower(), f"minecraft:leather_{item}", slot)
enchantment("force_shield", "#minecraft:enchantable/chest_armor", "chest")
enchantment("longshot", "#minecraft:enchantable/crossbow", "mainhand")
enchantment("emp", "#minecraft:enchantable/crossbow", "mainhand")

data("tags/entity_type/emp_targets", {"values": [
    {"id": "elysium_sentry:drone", "required": False},
    "minecraft:phantom", "minecraft:vex", "minecraft:ghast", "minecraft:blaze", "minecraft:breeze",
]})

write("assets/elysium_gear/lang/en_us.json", {
    "item.elysium_gear.carbon_fiber": "Carbon Fiber",
    "item.elysium_gear.thinking_machine": "Thinking Machine",
    "item.elysium_gear.glider_upgrade_template": "Carbon Upgrade Template",
    "item.elysium_gear.glider_upgrade_template.applies_to": "Glider, Tattered Leather",
    "item.elysium_gear.glider_upgrade_template.ingredients": "Carbon Fiber",
    "item.elysium_gear.glider_upgrade_template.base_slot": "Add a glider or a Tattered Leather piece",
    "item.elysium_gear.glider_upgrade_template.addition_slot": "Add carbon fiber",
    "item.elysium_gear.carbon_glider": "Carbon Fiber Glider",
    "item.elysium_gear.grappling_hook": "Grappling Hook",
    "entity.elysium_gear.hook": "Grappling Hook",
    "enchantment.elysium_gear.force_shield": "Force Shield",
    "enchantment.elysium_gear.longshot": "Longshot",
    "enchantment.elysium_gear.emp": "EMP",
    "enchantment.elysium_gear.force_shield.icons": "\u00a7f\uEF0A \uEF08",
    "enchantment.elysium_gear.longshot.icons": "\u00a7f\uEF0B \uEF02",
    "enchantment.elysium_gear.emp.icons": "\u00a7f\uEF0B \uEF0D",
    **LEATHER_NAMES,
    # pieces and books made earlier still carry these lines
    **{f"item.elysium_gear.carbon_leather_{line}": "" for line in ("mask.lore1", "trousers.lore1", "pauldron.lore1", "pauldron.lore2",
       "boots.lore1", "boots.lore2", "boots.lore3", "boots.lore4")},
    **{f"enchantment.elysium_gear.{name}.lore": "" for name in ("force_shield", "longshot", "emp")},
})

for name in ("carbon_fiber", "thinking_machine", "glider_upgrade_template", "grappling_hook"):
    write(f"assets/elysium_gear/items/{name}.json",
          {"model": {"type": "minecraft:model", "model": f"elysium_gear:item/{name}"}})
    parent = "minecraft:item/handheld" if name == "grappling_hook" else "minecraft:item/generated"
    write(f"assets/elysium_gear/models/item/{name}.json",
          {"parent": parent, "textures": {"layer0": f"elysium_gear:item/{name}"}})

# The glider's two item definitions, replaced: a "carbon" string picks our look, anything else keeps theirs.
# They sit in a built-in pack because a plain mod resource would lose to Reliable Gliders' own files.
PACK = "resourcepacks/carbon_glider"
write(f"{PACK}/pack.mcmeta", {"pack": {"description": "Carbon fiber glider look", "min_format": 88, "max_format": 999}})
for name, theirs in (("glider", "glider_gui"), ("glider_active", "glider_3d")):
    def model(path):
        return {"type": "minecraft:model", "model": path, "tints": [{"type": "minecraft:dye", "default": -1}]}
    write(f"{PACK}/assets/reliable_gliders/items/{name}.json", {"model": {
        "type": "minecraft:select", "property": "minecraft:custom_model_data",
        "cases": [{"when": "carbon", "model": model(f"elysium_gear:item/carbon_{theirs}")}],
        "fallback": model(f"reliable_gliders:item/{theirs}"),
    }})

# the city stashes (elysium-atlas) draw from these tags, which it declares empty
for tag, name in (("old_world_common", "carbon_fiber"), ("old_world_rare", "thinking_machine"),
                  ("old_world_template", "glider_upgrade_template")):
    write(f"data/elysium_atlas/tags/item/{tag}.json", {"replace": False, "values": [GEAR + name]})
