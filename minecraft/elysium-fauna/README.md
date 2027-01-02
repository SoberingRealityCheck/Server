# Elysium Fauna: each region's own animals

Every animal a player can record in a North American region is that region's own: a real species that lives there, with a
name ("Canyon Country raven"), a coat and a Field Guide page that no other region shares.

| File | What it is |
|---|---|
| `species/*.yaml` | real species, one entry each: the creature that stands for it and its coat (`species/README.md`) |
| `regions/<ecoregion>.yaml` | who lives there, how common each is among those that share a creature, and its text; the region's light and dust (`cast`) |
| `skins.yaml`, `make_skins.py` | older hand-painted looks with a saved id; `make_skins.py NATURALIST_JAR MINECRAFT_CLIENT_JAR` paints `textures/` |
| `birds.yaml`, `arrivals.py` | when each bird is in each of its regions; `arrivals.py BIRD ...` prints the dates worked out |
| `homes.yaml` | the animals of the water's edge, and those that only come in a rare scene |
| `habitats.yaml` | the ground each species lives on: wood, grass, scrub, rock, marsh; stream or deep water for fish |
| `build.py` | checks all of it and writes `../overrides/mods/elysium_fauna.jar` |
| `tools/sightings.py` | holds `birds.yaml` against real sightings by month (GBIF) and prints where they contradict |
| `tools/check.py` | fails when a region has a gap, or two of its animals look the same; `--written` passes over regions nobody wrote |
| `tools/sheet.sh` | paints a region's textures, plain and ours side by side, without the game |

How it works: an animal gets its form from the region it is born in and keeps it for life (`ElysiumFauna.settle`, saved with
the animal). The client paints the creature's own texture: first the species' colors, then the region's cast, in four shades so
that a herd isn't one color. What was there before keeps its plain look.

## What spawns

A region's file is the only list of its animals: the Field Guide prints it as the chapter, and the game spawns from it
(`ElysiumFauna.here`). The biomes only say in which habitats an animal lives and how common it is:

- An animal that some of the region's habitats list stays in those. One that none of them lists goes to the habitats of a
  kind that lists it in other regions, or anywhere on land if there are none.
- Animals of the water's edge (`shore` in `homes.yaml`) live within 30 blocks of a river or lake and don't come in herds.
  Within that strip, the region's other small animals live too.
- Each species has its full share on its own kind of ground and an eighth of it elsewhere (`habitats.yaml`, `Home.java`). The
  ground is what the real land cover map and the slope say of the very spot, so bighorn stand on the cliffs and bison on the
  grass beside them. This changes who spawns, not how many. Where no map tile is there, all ground counts as everyone's.
- Among species that share a creature, none falls below 0.6 of an even share (`Forms.floor`).
- Season, time of day and herds still decide when and how many: see `../seasonal-spawns`.
- Fish make do with two blocks of water (`ElysiumFauna.suits`).

At every start the server goes through all regions and logs "5584 regional animals, and each can appear in its region", or an
error that names those that can't. In the game, `WildTest` (`../../experiments/playable`) checks at given places that every
animal finds ground to stand on, that it is there in its season and gone outside it, that herds stand where they are due, and
that bats live in the caves.

Form ids are `elysium_fauna:<creature>/<species>/<ecoregion>`. Players' records hold them: never rename a species' slug, its
creature or its region once released. The guide carries older records over to the matching form when a player joins
(`Locals.carry` in `../elysium-guide`). Where a region turns out to have a close relative instead, its entry keeps the slug and gives
a `name` and `latin` of its own, and the guide takes the article `<slug>/<region>` if there is one: see the snakes of 429.

Sea animals have no regional forms. Regions outside North America aren't written.

## Migration

`birds.yaml` says for every bird whether it lives in a region all year, comes for the summer or the winter, or passes through twice,
with real dates by region or by latitude. `build.py` stops if a bird or one of its regions is missing there. In the game:

- `Calendar` gives the share of a species that is there today. It changes over three weeks, and each year a species is up to six
  days early or late. Spawning draws by it, and when most birds of a region are away fewer come in all (`ElysiumFauna.comes`).
- `Migration` lets birds that are in the world already go when their time is up: they rise and fly off, or are gone when nobody
  looks. Birds that are named, tamed, led or fed stay, and so do birds under a roof or aboard a ship. A crow
  that owes a player a gift pays first.
- While species are on the move, flocks of them pass overhead by day, south in autumn and north in spring (`Passage`, one entity
  that every player's game draws the birds of). Seen through a spyglass they count for the Field Guide. `/migration` sends one.
- The Field Guide draws the dates as a wheel of the year on a bird's page (`Locals.year`, `Wheel`), and a missing bird that is
  away fainter than the others. It doesn't write them out.

`experiments/playable/run.py` with `-Dearthtest.birds=NAME,x,z` plays a year of it (`BirdTest`).

## Add an animal

If its creature's usual ground in `habitats.yaml` is wrong for it, give it a line there.

Add its species if it is new, and its line to the region's file with a text that could only be about this region. A bird
also needs its dates in `birds.yaml`. Run `tools/check.py --written`, then `build.py`.

## Hand-painted looks (`skins.yaml`)


- Region, existing animal: add its ecoregion id under a skin's `range` in `skins.yaml`, run `build.py`.
- New skin: write its painter in `make_skins.py`, list it in `skins.yaml`, run both scripts.
- A new species needs a line in `DEFAULT` or `VANILLA` in `build.py`.

How often an animal spawns comes from the region's `fauna` list in
`elysium-atlas/variants/db/ecoregions/*.yaml`, where it has a line there. A skin only changes what an animal looks like.

Exaggerate differences until they read at play distance, but keep them true to the animal.

## How each animal is swapped

| Animals | Method | Weights | Chosen |
|---|---|---|---|
| Naturalist: deer, turkey, vulture, black bear, boar, snake, lizard, duck (also alligator, bear) | Naturalist's data-driven variants | yes | at spawn, saved |
| Cow, pig, wolf (also chicken, cat, frog) | Minecraft's data-driven variants | no, equal chance | at spawn, saved |
| Rabbit (also fox, sheep, armadillo) | Entity Texture Features, client side | not used | from the biome it is seen in |

Animals already in a world keep their saved look (rabbits excepted).

Snakes and lizards: Naturalist picks rattlesnakes and others by its own biome tags, so ours use priority 1 to
replace them. It only rattles and envenoms a snake whose id path is exactly `rattlesnake`, so a skin with
`rattles: true` gets the id `elysium_fauna.<skin>.<ecoregion>:rattlesnake`. A lizard's dropped tail looks up
the same id in `lizard_tail_variant`, so each lizard needs a `_tail` texture.

## Left out of `skins.yaml`

- Fish, songbirds and insects: painted from `species/` instead.
- Friends & Foes (licence forbids derivatives; fantasy), capybara, penguin and other animals with no
  North American regional form.

## For other mods (the guidebook)

- Naturalist animals: `((DataDrivenVariantAnimal) entity).getVariantString()`, synced to the client
  (NBT key `Variant`). Ours are `elysium_fauna:<skin>/<ecoregion>`, except
  rattlesnakes (see above). Match against `variants` in species.json.
- Cow, pig, wolf: the vanilla variant id, `elysium_fauna:<skin>`.
- Rabbit: no saved variant. Use the species and the ecoregion it is seen in.
- `data/elysium_fauna/species.json` in the jar: `elysium_fauna:<species>/<skin>` -> entity, name, latin,
  texture, `regions` (ecoregion id -> weight) and `variants`.

Textures are derived from Naturalist (MIT per its `fabric.mod.json`) and Minecraft. The pack stays private.
