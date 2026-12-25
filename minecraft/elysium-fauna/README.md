# Elysium Fauna: regional animal skins

The same animal looks different by region, painted after the real species or subspecies that lives there.

| File | What it is |
|---|---|
| `skins.yaml` | which skin appears in which ecoregion, and how often |
| `make_skins.py` | paints `textures/` over Naturalist's own textures: `make_skins.py NATURALIST_JAR` |
| `build.py` | writes `../overrides/mods/elysium_fauna.jar` (data and textures only) |

Add a skin: write its painter in `make_skins.py`, list it in `skins.yaml`, run both scripts.

Which animals spawn in a region, and how often, is the region's `fauna` list in
`elysium-atlas/variants/db/ecoregions/*.yaml`. A skin only changes what that animal looks like.

Works for species with Naturalist's data-driven variants (deer, turkey, vulture, snake, lizard, alligator,
boar, duck, bear and more). Vanilla rabbit, fox and armadillo have none and would need another method.

A skin is chosen when the animal spawns and saved with it, so animals already in a world keep their look.
Textures derived from Naturalist (MIT per its `fabric.mod.json`).

## For other mods (the guidebook)

- A live animal's variant: `((DataDrivenVariantAnimal) entity).getVariantString()`, synced to the client
  (NBT key `Variant`). Ours are `elysium_fauna:<skin>/<ecoregion>`; anything else is Naturalist's own look.
- `data/elysium_fauna/species.json` in the jar: `elysium_fauna:<species>/<skin>` -> entity, name, latin,
  texture, `regions` (ecoregion id -> weight) and `variants`. Match an animal through the `variants` list.
