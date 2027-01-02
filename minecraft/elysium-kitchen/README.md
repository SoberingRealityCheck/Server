# Elysium Kitchen

Cooking with what grows and lives nearby, in Matcha's terms: no hunger, red hearts, one flavor for each ingredient. Matcha's
own recipes are tried first and are unchanged.

## Ways to cook

All at the crafting table. A skewer then goes on a campfire or into a furnace or smoker. Any mix of ingredients works.

| Dish | In | With | A flavor lasts | Hearts |
| --- | --- | --- | --- | --- |
| Stew | bowl | 3 to 5, one of them meat, fish, egg, mushroom or starch | 5:00 | +1 |
| Skewer | stick | 2 or 3, one of them as above; raw meat will do | 2:00 | +1 |
| Filled flatbread | bread | any 2 or 3 | 3:00 | +2 |
| Trail cake (makes 3) | sugar or honey | nuts or grain, and fruit; up to 5 with the sweetener | 2:00 | half the sum, +1 |
| Preserve | glass bottle | 2 or 3 plants, one of them a fruit | 5:00 | +½ |
| Blended tea | water bottle | 2 or 3 different herbs, flowers or fruits | 4:00 | half the sum |

- Hearts are the sum of what goes in, 8 at most. A dish has up to three flavors, the commonest first.
- Two helpings of a flavor last half as long again. Three make Regeneration, Haste, Strength, Speed or Health Boost level II
  for half the time. Ten minutes at most.
- As in Matcha, some effects last less: Regeneration a fifth, Absorption two fifths, Health Boost three fifths of the table.
- The name and the icon's colors come from the ingredients.

## Ingredients

`tools/larder.yaml` lists them: kind, name, hearts, flavor. Food that isn't listed works too, by its own hearts and effects,
so Matcha's prepared foods and later mods' foods need nothing.

| Canyon Country | Flavor | | Anywhere | Flavor |
| --- | --- | --- | --- | --- |
| Venison (mule deer) | Jump Boost | | Carrot | Night Vision |
| Snake | Night Vision | | Tomato | Strength |
| Lizard tail | Regeneration | | Apple | Regeneration |
| Duck | Slow Falling | | Sweet berries | Health Boost |
| Pinyon nuts | Haste | | Melon | Fire Resistance |
| Juniper berries | Strength | | Pumpkin | Resistance |
| Prickly pear | Health Boost | | Kelp | Water Breathing |
| Mormon tea | Speed | | Chocolate | Haste |
| Sagebrush | ends harmful effects | | Honey | Speed |
| Globemallow, yucca | Fire Resistance | | Beef, pork, fish, egg, potato, mushroom, cheese, grain | hearts only |
| Paintbrush petals | Luck | | | |
| Mutton (bighorn), turkey, nopal, wild grain | hearts only | | | |

Ingredients from other mods give 10 seconds of their flavor eaten plain. 

Labels carry icons, not words: Matcha's own, with the time on a dish. A listed ingredient shows its flavor's icon only to a player
who has eaten it, alone or in any dish (`Palate`, saved with the player). Matcha's own food keeps Matcha's labels.

New here: juniper berries (5% of juniper leaves), wild grain (12% of grass where a grain-bearing grass grows; 3 make flour)
and wild petals (shears), all in elysium_forage by genus, so they also turn up in other regions. Snakes drop meat half the
time, and goats, which drop nothing in the base game, 1 or 2 mutton.

## Named dishes

`tools/signatures.yaml`. A certain set of ingredients, plus any sweetener, is a dish of its own: one heart more, and flavors
last half as long again. Anyone who guesses one gets it. The recipe book shows it once the player has recorded the plants and
animals in it in the Field Guide (`lessons.json`), including everything recorded before this mod. The six ways to cook are
taught the same way: stew and flatbread by the first record of anything, the others by an animal or plant that suits them.

A region's three best dishes are earned instead: `earned: {429: 75}` gives the recipe at 75% of that region's Field Guide
chapter. Each region with any has one at 50, 75 and 100%, the best last; `data.py` checks that. The chapter shows an
outline of each until then, hung where the line under the title has to reach. Canyon Country: Pinyon Cake, Desert Bloom Preserve, Rimrock Stew. Guessing them works too.

The advancement "Whatever's Around" points at all this; it shows once the Field Guide is made.

## Building

`tools/data.py MATCHA_RESOURCE_PACK CLIENT_JAR MODS_FOLDER` writes everything under `src/main/resources` except
`fabric.mod.json`. Icons are Matcha's own, split into the vessel and three layers that the game tints. Then `build.sh`.

- Recipes sit at `minecraft:zz_kitchen/...`: the game takes the first match in the order of ids, and the atlas mod's
  `RecipeUnlocks` gives away hidden recipes of any other namespace.
- Matcha makes many foods out of unrelated items. Those with a model of their own are listed by model (`matcha:nopales`).
- A server doesn't load Matcha's resource pack, so `names.json` holds the names of its foods, for dishes made with them.
- Test: `elysium-moments/test/run.py ... --with elysium-kitchen/test/KitchenTest.java`, then `call KitchenTest cook ITEM ...`.
