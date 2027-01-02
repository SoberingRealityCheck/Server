# Elysium Food

Matcha has no hunger: its foods heal and show hearts. It rewrites vanilla foods only, so other mods' foods did nothing when
eaten. This mod converts every food outside the `minecraft` namespace when the game loads, and four vanilla ones Matcha skips
(honey bottle, pumpkin pie, rabbit stew, suspicious stew). A mod added later is covered without a change here.

## Rule

Healing comes from the food's own nutrition, in half hearts:

| Food | Healing | Example |
| --- | --- | --- |
| Raw plants and snacks | half its nutrition, at least 1 | peeled prickly pear: 1 heart |
| Cooked: named `cooked_...`, or saturation of 4.5 or more | nutrition less 1, at most 4 | cooked venison: 2 hearts |
| A meal in a bowl | all of its nutrition | fish stew: 3.5 hearts |
| Raw meat and fish | nothing, as in Matcha | venison |

- The rule gives Matcha's own rating for apple, carrot, berries, melon, kelp, bread, cooked meat and cod. It is half a heart
  low for baked potato, salmon and tomato, and half a heart high for chorus fruit. Golden foods don't fit it; Matcha rates those itself.
- Raw means the food has a `cooked_` form or shares its name with the animal. `naturalist:morsel` has neither sign and is listed.
- A food's own effects stay and get Matcha's icon and the time on the label. An unpeeled prickly pear still pricks for one heart.
- The nutrition value stays on the item because tamed animals heal by it. Matcha's loop resets the player's hunger.

## Cooking

Sea Life's fish and the koi had no cooking recipe. They are now in Matcha's `fish_small` and `fish_large` tags, by nutrition.
Morsels cook into Matcha's cooked meat in a furnace or on a campfire.

## Build and check

Run `./build.sh`. With `-Delysium.food.list=true` the log lists every food and what it heals.
