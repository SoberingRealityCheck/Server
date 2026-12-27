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

# two worn pieces of leather armor make one better piece (PatchUpRecipe); Matcha turns vanilla's repair off
data("recipe/patch_up", {"type": GEAR + "patch_up"})
data("tags/item/patch_up", {"values": [f"minecraft:leather_{p}" for p in ("helmet", "chestplate", "leggings", "boots")]})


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
            "minecraft:lore": [{"translate": f"enchantment.elysium_gear.{name}.lore", "color": "gray", "italic": False}],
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
    "item.elysium_gear.glider_upgrade_template": "Glider Upgrade Template",
    "item.elysium_gear.glider_upgrade_template.applies_to": "Glider",
    "item.elysium_gear.glider_upgrade_template.ingredients": "Carbon Fiber",
    "item.elysium_gear.glider_upgrade_template.base_slot": "Add a glider",
    "item.elysium_gear.glider_upgrade_template.addition_slot": "Add carbon fiber",
    "item.elysium_gear.carbon_glider": "Carbon Fiber Glider",
    "item.elysium_gear.grappling_hook": "Grappling Hook",
    "entity.elysium_gear.hook": "Grappling Hook",
    "enchantment.elysium_gear.force_shield": "Force Shield",
    "enchantment.elysium_gear.longshot": "Longshot",
    "enchantment.elysium_gear.emp": "EMP",
    "enchantment.elysium_gear.force_shield.lore": "Chestplate. Stops one hit, then recharges for a minute.",
    "enchantment.elysium_gear.longshot.lore": "Crossbow. Faster bolts that carry further.",
    "enchantment.elysium_gear.emp.lore": "Crossbow. Drops flying machines and beasts for a moment.",
    "item.elysium_gear.grappling_hook.lore1": "Swing: your view and move keys push you.",
    "item.elysium_gear.grappling_hook.lore2": "Jump to sling off. Sneak to drop.",
    "item.elysium_gear.carbon_fiber.lore1": "Old world weave. City stashes and downed robots.",
    "item.elysium_gear.thinking_machine.lore1": "It still hums. Found deep in city stashes.",
    "message.elysium_gear.shield_down": "Force shield spent",
    "message.elysium_gear.shield_ready": "Force shield ready",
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
