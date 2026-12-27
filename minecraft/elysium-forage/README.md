# Elysium Forage

Some wild plants have a use the game doesn't mention. Animals feed on them, and a player who watches one feed through the
spyglass gets the plant's recipe in the recipe book and a line on the animal's Field Guide page. The recipes work all along
for anyone who guesses them.

| Plant | Watched | Makes |
| --- | --- | --- |
| Oak acorns | deer, turkey, black bear, feral hog | 3 acorns and a water bucket: Matcha's flour |
| Pinyon cones | Merriam's turkey, cinnamon bear | roasted in a furnace or on a campfire: 2 pinyon nuts, 1 heart each |
| Prickly pear | javelina | with sugar and a bottle: jelly, 2 hearts and a spare heart for 1:30 |
| Cattails | duck | 3 cattails: Matcha's flour |
| Aspen (birch) bark | elk | a log and a water bottle: bark tea, 3 hearts over 15 seconds |

With Create, washing an acorn in a fan's stream gives flour half the time.

- **Feeding.** About every 45 seconds in the plant's season, and every four minutes otherwise, an animal within 12 blocks
  of its plant walks over and feeds for 4 to 11 seconds. The plant is not used up. Two seconds of watching are enough.
- **Drops.** Oak leaves drop acorns and pinyon needles drop cones, 5% each. Pinyon shares its leaves with other conifers, so
  it only counts in its own ecoregions and, at 1:1, between 1,300 and 2,600 m.
- **Data.** `plants.json` has the plants, seasons, regions, drops and recipes. Which animal teaches which plant is the
  `doing` word in the Field Guide's `studies.json`.
- **Hidden recipes.** They sit in the `minecraft` namespace under an advancement nobody can earn. The atlas mod gives away
  any other recipe for picking up its ingredient (`RecipeUnlocks`).
- `/forage` (operators) has animals feed whenever they can, for a test.

Build with `./build.sh` after the Field Guide. `tools/data.py` writes the recipes, models, names and textures.

Sources for who eats what: USDA plant guides for *Pinus edulis* (turkeys and bears prefer the nuts) and *Typha latifolia*
(ducks eat the seeds), a Forest Service abstract on Gambel oak acorns (deer, elk, turkeys), Texas Parks and Wildlife on javelina
and prickly pear, and National Park Service accounts of elk barking aspens in winter. Aspen bark holds salicin, the
forerunner of aspirin. Black bears pulling down pinyon cones is inferred from their taste for the nuts.
