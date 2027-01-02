# Elysium Forage

Some wild plants have a use the game doesn't mention. Animals feed on them, and a player who watches one feed through the
spyglass gets the plant's recipe in the recipe book and a line on the animal's Field Guide page. The recipes work all along
for anyone who guesses them.

## Plants

| Plant | Watched | Makes |
| --- | --- | --- |
| Oak acorns | deer, turkey, black bear, feral hog | 3 acorns and a water bucket: Matcha's flour |
| Pinyon cones | Merriam's turkey, cinnamon bear | roasted in a furnace or on a campfire: 2 pinyon nuts, 1 heart each |
| Prickly pear | javelina | with sugar and a bottle: jelly, 2 hearts and a spare heart for 1:30 |
| Cattails | duck | 3 cattails: Matcha's flour |
| Aspen (birch) bark | elk | a log and a water bottle: bark tea, 3 hearts over 15 seconds |

| The parts that shears cut | see below | teas |
| Juniper berries, wild grain | | cooking: [Elysium Kitchen](../elysium-kitchen/README.md); 3 grain: flour |

With Create, washing an acorn in a fan's stream gives flour half the time.

- **Feeding.** About every 45 seconds in the plant's season, and every four minutes otherwise, an animal within 12 blocks
  of its plant walks over and feeds for 4 to 11 seconds. The plant is not used up. Two seconds of watching are enough.
- **Drops.** Oak leaves drop acorns, pinyon needles cones and juniper leaves berries, 5% each; seed-bearing grasses drop grain, 12%.
  Species share blocks, so one with `species` in `plants.json` only counts where the Field Guide's chapter lists that species
  for that block. Pinyon also keeps to 1,300 to 2,600 m at 1:1.
- **Data.** `plants.json` has the plants, seasons, regions, drops and recipes. Which animal teaches which plant is the
  `doing` word in the Field Guide's `studies.json`, or a word of its `also`: other plants it feeds on, a bonus on its page.
- **Hidden recipes.** They sit in the `minecraft` namespace under an advancement nobody can earn. The atlas mod gives away
  any other recipe for picking up its ingredient (`RecipeUnlocks`).
- `/forage` (operators) has animals feed, and ravens play with their coins, whenever they can, for a test.

## What the tool decides

| Tool | Wild plant |
| --- | --- |
| Shears | its useful part, if the species has one; otherwise what shears gave before |
| Silk touch | the plant itself, any plant, once for a tall one |
| Anything else | unchanged |

| Part | From, for example | Use | Taught by |
| --- | --- | --- | --- |
| Tea leaves | fireweed, yaupon, Mormon tea | 2 and a water bottle: Trail Tea, Speed 3:00 | deer, elk |
| Aromatic sprig | sagebrush, lavender | 2: Sage Tea, 2 hearts and an end to harmful effects | rabbit |
| Medicine root | coneflower, balsamroot | 1: Root Tea, Resistance 2:00 | elk, rabbit |
| Wild berries | huckleberry, bilberry | half a heart raw; 3: Berry Tea, Night Vision 3:00 | bears, fox |
| Cooling pulp | agave, yucca, aloe, mallow | 2: Cooling Draught, Fire Resistance 1:30 | javelina, hog, goat |
| Fern spores | ferns | 2: Fernseed Tea, Invisibility 1:00 | turkey |
| Hollow reed | reeds, and canes near water | breathed through: Water Breathing 0:45 | nobody: it is used as it is |
| Wild petals | paintbrush, dahlia, cornflower | cooking | nobody |
| Plant down | milkweed, dandelion clocks | blown: Slow Falling 0:08; 4: white wool | nobody |

- **Rules, not plants.** `tools/uses.yaml` gives each part a list of genera. `tools/uses.py` runs it over the plant database and
  writes `uses.json`: for each ecoregion and block, which species the block stands for and how often. Run it after a region's
  plants change; `--report` prints what each region has. The same plant in the ground is always the same species.
- The item is named for its species, with the Latin name under it. Recipes only look at the kind of part.
- Plain grass is left out, so shears still cut grass. Crops, leaves and berry bushes keep their own rules.

## Ravens

A raven takes an Obol (Matcha's emerald) that a player throws down in the open, or holds out to it while sneaking up. It
flies off, and 15 to 45 seconds later it comes back and drops something it has found at the player's feet. After that it is
content for about a day and leaves Obols alone; other ravens of the flock may still want one.

- **Gifts.** A flower, cutting, sapling or nut that grows in this ecoregion, a keepsake (feathers, bones, shed antler), something
  shiny, or a small thing of the old world. One in 25 is better: a music disc, a diamond, a spyglass, carbon fiber.
- **Taste.** Each raven leans to its own kinds of gift, drawn from its id. Odds and saplings are in `ravens.json`, the
  tables under `loot_table/gameplay/raven` are written by `tools/data.py`.
- **Learning it.** On the ground a raven now and then turns over a coin that glints and clinks. Seen through the spyglass, that
  writes the trade into its Field Guide page.
- A raven that owes a gift remembers it across a restart, waits until the player is within 96 blocks, and drops what it carries if killed.
- The raven is the one from Birds and Flocks. Where ravens live is `elysium-atlas/variants/db/birds.yaml`.
- **Its look** is ours, not Birds and Flocks'. `tools/raven.py` holds the shape and paints the texture; run it after a change, with
  `--preview OUT.png` for a sheet of poses. `client/RavenModel.java` moves the parts. Wings fold on the ground and spread in flight.
  The Obol, and later the gift, show in its bill.

## Prickly pears and sweet berry bushes

Wilder Wild's prickly pear and the game's sweet berry bush stopped whatever touched them dead on every tick, like a cobweb, and
hurt it twice a second while it was stuck. `Thorns.java` (through a mixin for each) replaces that:

- A ridden animal goes through at full speed. Anyone on foot, and animals left alone, are slowed by about a tenth for each plant touched, and
  not in the air.
- A scratch is a quarter of a heart, at most one every two seconds and only while moving. The rider is not scratched. It neither
  makes a horse rear nor sends the player's game the server's idea of the speed: both stopped a horse short among the plants.
- Leggings and boots together, or an animal's armor, keep the spines off altogether. Elk, donkeys and mules wear none.
- Brushing through rustles and throws up a few bits of the plant, armor or not.
- Foxes and bees pass berry bushes untouched and a seedling has no thorns, as before.
- Picking a prickly pear pricks only without a tool, weapon or shears in either hand.

Because mobs are no longer held either, a berry bush makes no trap. Cactus, saguaro and agave hurt but never held anyone.
`test/pears.txt` and `test/berries.txt` measure it in one player's game (`../elysium-moments/test/run.py LAYOUT pears.txt OUT --with test/Pears.java`),
`test/server/server.py` with a real client on a dedicated server: every kind of mount, a passenger, animals by themselves.

## Build

Build with `./build.sh` after the Field Guide. `tools/uses.py` writes the shears' table and `tools/data.py` the recipes, models, names and textures.

Sources for who eats what: USDA plant guides for *Pinus edulis* (turkeys and bears prefer the nuts) and *Typha latifolia*
(ducks eat the seeds), a Forest Service abstract on Gambel oak acorns (deer, elk, turkeys), Texas Parks and Wildlife on javelina
and prickly pear, and National Park Service accounts of elk barking aspens in winter. Aspen bark holds salicin, the
forerunner of aspirin. Black bears pulling down pinyon cones is inferred from their taste for the nuts.
