# Slag terraces (the old works' dumping ground)

Benched heaps of slag on Nether ground with the lava in reach. Biome `elysium_atlas:slag_terraces`.
Near Austin: Nether x -716 z -207 (ridge), x -1886 z -172 (cones), x -3672 z -982 (pit). Seed `elysium`, North America atlas.

## What is in it
- `nether/SlagFields`: placement from position only. One field per 576 block cell at most, never touching another.
- `nether/SlagLayout`: from the world seed, no Minecraft types. One of three works (tipping ridge, conical bings,
  stepped casting pit), uneven benches, slumps to climb, pours hot and cold, the tipping rail, ladle cars
  (upright, tipped, sunk), stacks standing and fallen, vents, burnt-out hollows.
- `nether/SlagFeature`: writes it, column by column.
- `nether/SlagBlocks`: slag, clinker, rust and glassy slag, glowing slag (burns unless sneaking), slag crust
  (gives way unless sneaking), seamed slag (iron, copper, gold), rusted plate, slag vent (updraft; sneak to drop out).
- Textures and block data: `bake/bake_slag_textures.py`. Chest loot: `loot_table/chests/slag_terraces.json`.

## Tested (2026-12-25, own container, without shaders)
- Three fields, one of each layout, generated and photographed.
- Survival player: a stack's draught lifted 39 to 73 (the gallery); a tread vent lifted 43 to 63; crust broke and
  dropped the player 40 to 34.
- 200 seeds of `SlagLayout`, walking with one-block steps: 63 to 82% of the high ground is reachable on foot, the
  top bench in 58% of fields. The rest needs a vent, the rail or a few placed blocks.

## Weak points
- No creature of its own. Sounds are vanilla basalt delta ones.
- Under a hanging city or across the frozen line the field is cut: the line runs in its own cutting with its own
  blue air, and a vent or ladle that fell in the cutting is simply absent.
- Bricks and fog are both warm brown, so stacks lose contrast at distance.

## Not tested
Illuminate, frame rate, chest contents, spawns over time, playing it by hand.

## Pictures and scripts
Project folder `nether/slag/`: in-game sheet, 12 layout maps, the headless harnesses.

## Before merging
`server-overrides/mods/elysium_atlas.jar` is not rebuilt and the version is not bumped. Great Roots and the spore
fields also add to `NetherBiomeSource`: keep the order star cavern, great_roots, spore_field, slag_terraces, BOP,
and have `SlagFields.find` skip their ground as it skips the star caverns. New worlds only.
