# elysium-gear: old world tech

Two materials and what they make. Needed on client and server. Built jar: `../overrides/mods/elysium_gear.jar`.

| Item | How to get it | What it does |
|---|---|---|
| Carbon Fiber | 25% from a robot you kill (+5% per Looting); city stashes | material, and repairs the hook and pet drone |
| Thinking Machine | city prize stashes only | rare material |
| Glider Upgrade Template | city prize stashes; copy with 4 carbon fiber + phantom membrane (gives 2) | smithing template |
| Carbon Fiber Glider | smithing: template + glider + carbon fiber | level speed x2, sharper dives (`elysium-thermal`) |
| Grappling Hook | carbon fiber, tripwire hook, string (diagonal) | 56 blocks. At the cursor, one dot shows where you aim and a second appears under it when the hook would reach; out of reach, using it does nothing at all. Looking at something a click would use, Dynamic Crosshair's own crosshair shows instead. Titanfall 2 style: swings, keeps momentum. Move keys and your view push you, incoming speed carries in, jump slings off, sneak drops, climbs over a lip. 400 uses |
| Force Shield book | book, thinking machine, 2 carbon fiber | chestplate: soaks one hit (and the rest of that second's burst), recharges in 60 s with a chime |
| Longshot book | book, 3 carbon fiber, string | crossbow: bolts 1.5x faster and further, same damage |
| EMP book | book, thinking machine, carbon fiber, redstone | crossbow: drones, phantoms, vexes, ghasts, blazes and breezes drop and stop for 1-2 s. Never players |

Leather repair: two worn leather pieces of the same kind combine in a crafting grid, as in vanilla. Matcha's `pack.mcmeta` turns vanilla's
`repair_item` off for every item, since it would strip Matcha's stats. Ours (`PatchUpRecipe`) keeps stats, look and dye. The tag
`elysium_gear:patch_up` lists what it works on; add items there to widen it.

The pet drone uses these materials and lives in `elysium-sentry`.

- The carbon glider is Reliable Gliders' own item with `custom_data {elysium_carbon: true}`, so dye, damage,
  enchantments and the chest slot keep working. Its look is a built-in resource pack (`resourcepacks/carbon_glider`).
- The rope has no hang timer: you stick to a wall for a moment, then slide off.
- A carbon glider can't be upgraded twice (`SmithingMixin`).
- The stashes come from `elysium-atlas`: this mod only adds items to its `old_world_*` tags.
- Knobs: `GrapplingHookItem.RANGE`/`COOLDOWN`, the movement numbers at the top of `client/Reel.java`, `Enchantments.RECHARGE`/`BOLT_SPEED`, stun
  length in `Enchantments.stun`, drop chance in `ElysiumGear`, recipes in `tools/gen_data.py`.
- `tools/gen_data.py` writes recipes, enchantments, tags and names; `tools/gen_art.py GLIDER_JAR` draws textures.
- Build with `build.sh`.
