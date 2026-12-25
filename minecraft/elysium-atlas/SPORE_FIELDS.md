# Spore fields (the Nether's mushroom fields)

A high vault over mycelium, filled with giant mushrooms grown from the world seed. Biome `elysium_atlas:spore_field`.
Near Austin: Nether x -4413 z -723. Seed `elysium`, Texas/North America atlas.

## What is in it
- `nether/SporeFields`: placement (inland, clear of star caverns), from position only.
- `nether/SporeLayout`: from the world seed. Each field has a favourite shape and colour. An elder with a hollow
  foot and two chests, groves of four shapes (parasol, dome, bell, shelf), young ones, rings of launch puffs,
  spring buttons, mooshroom herds, glowing threads from foot to foot.
- `nether/SporeFieldFeature`: vault, floor, sinkholes crossed by fallen trunks, mounds, roots, mushrooms (some in
  clusters), bracket ledges to climb, mooshrooms.
- Sounds: `bake/bake_spore_sounds.py` (synthesised). Field Guide chapter: `elysium-guide/text/9001.yaml`.
- `nether/SporeBlocks`: Spring Cap, Launch Puff, Glow Gill, Mycelial Thread. All drop themselves.
- No hostile spawns listed.

## Tested (2026-12-25, own container)
- A survival player climbed all 53 ledges of the elder in 47 s.
- Launch puff: rose about 13 blocks and drifted down unhurt. Spring cap: a 13 block fall bounced about 6, no damage.
- Mooshrooms present. Three seeds gave different layouts. Rendered with Illuminate 0.6.1 and without.

## Not tested
Sounds by ear (no audio device), the Field Guide page opening in game, the big jump off a spring cap, chest
contents, spawns over time, frame rate.

## Weak points
Shelf mushrooms and ledges make busy rings. Caps use vanilla textures. Player builds were only seen through a few
mod gallery pictures: image sites are blocked from the container.

## Before merging
The jars (`server-overrides/mods/elysium_atlas.jar`, `overrides/mods/elysium_guide.jar`) are not rebuilt and the
version is not bumped. Great Roots (branch
`claude/project-thread-j53051`) shares the Nether biome source: check order star cavern, great_roots, spore_field,
BOP. Whoever merges second keeps both fields, takes the next version and rebuilds the jar. New worlds only.

## Test install
Fabric Loader 0.20.1, mods from `overrides/mods` minus `elysium-dh-emissive.jar`.
