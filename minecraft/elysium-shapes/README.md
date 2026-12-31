# Elysium Shapes

Stairs, slabs and walls of the blocks Elysium's own mods add: `elysium_shapes:<block>_<stairs|slab|wall>`. Fabric, MC 26.2, on both sides.

`src/main/resources/elysium_shapes/families.json` lists the blocks:

| Family | Shapes | Stonecutter |
|---|---|---|
| rock: red rock, granites, asphalts, slags, rusted plate | stairs, slab, wall | yes |
| earth: desert earths, salt crust, regional moss, mycelial thread | stairs, slab | no |
| fungus: spring cap, glow gill | stairs, slab | no |
| fireproof wood: great root and its heartwood | stairs, slab | no |

To give another block its shapes, add its id there and run `build.sh`. **Never remove or rename an entry:** worlds hold these blocks.

- `tools/gen_assets.py` derives models, drops, tags, recipes and names from the full block's own files. Random texture variants, tints and mining tools carry over, so a repainted block repaints its shapes.
- A shape copies its block's hardness, sound, light and slipperiness, and acts like it underfoot: hot slag burns, spring caps break a fall.
- Seamed slag (an ore), slag crust (it collapses) and the painted sky have no shapes.
- Recipes are vanilla's: 6 blocks make 4 stairs or 6 walls, 3 make 6 slabs.

`test/run.sh` starts a server with the whole pack and checks, for every shape, that its crafting pattern matches exactly one recipe in the pack, that it drops itself, and that it behaves like its block. It also lists any `elysium*` block that silk touch does not bring home.
