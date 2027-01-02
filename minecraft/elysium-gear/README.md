# elysium-gear: old world tech

Two materials and what they make. Needed on client and server. Built jar: `../overrides/mods/elysium_gear.jar`.

| Item | How to get it | What it does |
|---|---|---|
| Carbon Fiber | 25% from a robot you kill (+5% per Looting); city stashes | material, and repairs the hook and pet drone |
| Thinking Machine | city prize stashes only | rare material |
| Carbon Upgrade Template (id `glider_upgrade_template`) | city prize stashes; copy with 4 carbon fiber + phantom membrane (gives 2) | smithing template |
| Carbon Fiber Glider | smithing: template + glider + carbon fiber | level speed x2, sharper dives (`elysium-thermal`) |
| Carbon Leather, 4 pieces | smithing: template + Tattered Leather piece + carbon fiber | late leather set, see below |
| Grappling Hook | carbon fiber, tripwire hook, string (diagonal) | 56 blocks. At the cursor, one dot shows where you aim and a second appears under it when the hook would reach; out of reach, using it does nothing at all. Looking at something a click would use, Dynamic Crosshair's own crosshair shows instead. Titanfall 2 style: swings, keeps momentum. Move keys and your view push you, incoming speed carries in, jump slings off, sneak drops, climbs over a lip. 400 uses |
| Force Shield book | book, thinking machine, 2 carbon fiber | chestplate: soaks one hit (and the rest of that second's burst), recharges in 60 s with a chime |
| Longshot book | book, 3 carbon fiber, string | crossbow: bolts 1.5x faster and further, same damage |
| EMP book | book, thinking machine, carbon fiber, redstone | crossbow: drones, phantoms, vexes, ghasts, blazes and breezes drop and stop for 1-2 s. Never players |

Each power is named by a built-in enchantment, as on Matcha's gear, and explained nowhere: Fathom (mask), Cliffhanger (pauldron), Undertow (trousers), Sidewinder and Ricochet (boots). These do nothing themselves;
`Intrinsic.java` keeps them on the pieces players carry, and off everything else.

**Carbon Leather** keeps the piece's dye, wear, trim and enchantments. Armor 14 in all (Sturdy Leather 12, iron 15), 12 blocks of
safer falls, 1000 uses and Unbreaking II (as Matcha's Adamant), repaired with carbon fiber. It has all that the matching Sturdy Leather piece has, by
the same names: Projectile Protection III, IV, III, II from mask to boots, and on the boots Feather Falling II, Trailblaze I and one block more step.
Where the piece already has one of these, the higher level counts, as on Matcha's gear; a grindstone takes them off for good. Sturdy Leather itself can't be upgraded.
Pieces made by an older recipe are brought up to the current one while carried (`VERSION` in `Intrinsic.java` and `gen_data.py`); wear, dye and enchantments stay.

| Piece | Armor | Does |
|---|---|---|
| Mask | 2 | breath lasts four times as long underwater |
| Pauldron | 6 | sneak in the air by a wall: grip it and slide down at about 5 blocks a second, with no fall damage |
| Trousers | 4 | wade and swim faster (as Depth Strider II) |
| Boots | 2 | wallrun: sprint beside a wall in the air, holding forward and the left or right key into it; let go and you drop off. About 17 blocks at 10 blocks a second (sprint-jumping is 7), rising a little and then sinking, over one-block windows; only a kick or footing gives a fresh run. A jump off a run throws you onward, about 16 blocks a second at first. Jump in the air by a wall: kick off it, about 1.6 blocks up. Never the same wall twice in a row, so an alley can be climbed and a lone wall can't. Not after falling about 12 blocks: grip first |

`client/Lean.java` tips the runner's body away from the wall. `RunPoseMixin` puts the near hand up on the wall and steps the feet along it; armor and cloaks follow. Their own first-person view tips 5 degrees on a slow, even swing (a quick tilt was disorienting; the game's Damage Tilt setting scales it) and widens a little (FOV Effects scales that), so you can tell you're on the wall.

Knobs: `LEATHER` in `tools/gen_data.py`; the numbers at the top of `client/Walls.java`; `CarbonLeather.java` is the server's side.
`elysium-armor` draws it worn (`tools/v13.py`); without that mod it looks like plain leather.

The pet drone uses these materials and lives in `elysium-sentry`.

- The carbon glider is Reliable Gliders' own item with `custom_data {elysium_carbon: true}`, so dye, damage,
  enchantments and the chest slot keep working. Its look is a built-in resource pack (`resourcepacks/carbon_glider`).
- The rope has no hang timer: you stick to a wall for a moment, then slide off.
- A carbon glider can't be upgraded twice (`SmithingMixin`).
- The stashes come from `elysium-atlas`: this mod only adds items to its `old_world_*` tags.
- Knobs: `GrapplingHookItem.RANGE`/`COOLDOWN`, the movement numbers at the top of `client/Reel.java`, `Enchantments.RECHARGE`/`BOLT_SPEED`, stun
  length in `Enchantments.stun`, drop chance in `ElysiumGear`, recipes in `tools/gen_data.py`.
- `tools/gen_data.py` writes recipes, enchantments, tags and names; `tools/gen_art.py GLIDER_JAR` draws the rope and worn glider;
  `../tools/item_sprites.py` draws the inventory icons.
- Build with `build.sh`.
