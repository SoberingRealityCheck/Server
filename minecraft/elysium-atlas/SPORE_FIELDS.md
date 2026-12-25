# Spore fields (the Nether's mushroom fields)

A high vault over mycelium, filled with giant mushrooms grown from the world seed. Biome `elysium_atlas:spore_field`.
Near Austin: Nether x -4413 z -723. Seed `elysium`, Texas/North America atlas.

## What is in it
- `nether/SporeFields`: placement (inland, clear of star caverns), from position only.
- `nether/SporeLayout`: from the world seed. Each field has a favourite shape and colour. An elder with a hollow
  foot and two chests, groves of four shapes (parasol, dome, bell, shelf), young ones, rings of launch puffs,
  spring buttons, mooshroom herds, glowing threads from foot to foot.
- `nether/SporeFieldFeature`: vault, floor, mushrooms, bracket ledges to climb, mooshrooms.
- `nether/SporeBlocks`: Spring Cap, Launch Puff, Glow Gill, Mycelial Thread. All drop themselves.
- No hostile spawns listed.

## Tested (2026-12-25, own container, no shaders)
- Launch puff: a survival player rose about 13 blocks and drifted down unhurt.
- Spring cap: a 13 block fall bounced about 6 and did no damage.
- Mooshrooms are present in game. Three seeds give different layouts from the same cameras.

## Not tested
The big jump off a spring cap, climbing the ledges to a crown, chest contents, spawns over time, frame rate,
Illuminate.

## Weak points
The ground is only gently rolling. Gills look striped up close. No sound of its own. No Field Guide page.
Player builds were not studied.

## Before merging
The jar in `server-overrides/mods` is not rebuilt and the version is not bumped. Great Roots (branch
`claude/project-thread-j53051`) shares the Nether biome source: check order star cavern, great_roots, spore_field,
BOP. Whoever merges second keeps both fields, takes the next version and rebuilds the jar. New worlds only.

## Test install
Fabric Loader 0.20.1, mods from `overrides/mods` minus `elysium-dh-emissive.jar`.
