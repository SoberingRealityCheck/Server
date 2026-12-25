# Elysium Fauna: regional animal skins

The same animal looks different by region, painted after the real species, subspecies or breed that lives there.

| File | What it is |
|---|---|
| `skins.yaml` | which skin appears in which ecoregion, and how often |
| `make_skins.py` | paints `textures/`: `make_skins.py NATURALIST_JAR MINECRAFT_CLIENT_JAR` |
| `build.py` | writes `../overrides/mods/elysium_fauna.jar` (data and textures only) |

## Add a region or a skin

- Region, existing animal: add its ecoregion id under a skin's `range` in `skins.yaml`, run `build.py`.
- New skin: write its painter in `make_skins.py`, list it in `skins.yaml`, run both scripts.
- A new species needs a line in `DEFAULT` or `VANILLA` in `build.py`.

Which animals spawn in a region, and how often, is the region's `fauna` list in
`elysium-atlas/variants/db/ecoregions/*.yaml`. A skin only changes what an animal looks like.

Exaggerate differences until they read at play distance, but keep them true to the animal.

## How each animal is swapped

| Animals | Method | Weights | Chosen |
|---|---|---|---|
| Naturalist: deer, turkey, vulture, black bear, boar (also snake, lizard, alligator, duck, bear) | Naturalist's data-driven variants | yes | at spawn, saved |
| Cow, pig, wolf (also chicken, cat, frog) | Minecraft's data-driven variants | no, equal chance | at spawn, saved |
| Rabbit (also fox, sheep, armadillo) | Entity Texture Features, client side | not used | from the biome it is seen in |

Animals already in a world keep their saved look (rabbits excepted).

## For other mods (the guidebook)

- Naturalist animals: `((DataDrivenVariantAnimal) entity).getVariantString()`, synced to the client
  (NBT key `Variant`). Ours are `elysium_fauna:<skin>/<ecoregion>`.
- Cow, pig, wolf: the vanilla variant id, `elysium_fauna:<skin>`.
- Rabbit: no saved variant. Use the species and the ecoregion it is seen in.
- `data/elysium_fauna/species.json` in the jar: `elysium_fauna:<species>/<skin>` -> entity, name, latin,
  texture, `regions` (ecoregion id -> weight) and `variants`.

Textures are derived from Naturalist (MIT per its `fabric.mod.json`) and Minecraft. The pack stays private.
