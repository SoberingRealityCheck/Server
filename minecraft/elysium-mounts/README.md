# Elysium Mounts

Riding for long distances: a gallop, riding with loose reins, gear for horses, and elk as a second kind of mount.
Both sides (it adds an animal and items). Needs the Field Guide (`elysium-guide`) and Elysium Moments (its elk model).

## Riding

Any saddled horse, donkey, mule or elk. Camels and llamas are as the game has them.

| | |
|---|---|
| Forward | the animal's own speed, as in vanilla (about 10 blocks a second for an average horse) |
| Sprint key | gallop: 55% faster, never above about 20 blocks a second, the speed the land is made at |
| Wind | shown on the jump bar. 26 to 42 seconds of gallop for a horse, 38 to 54 for an elk, set per animal; comes back at any slower pace; on a road it drains at 0.3 of the rate |
| Loose the reins (C) | the animal goes on by itself: round trees and walls, along a road if it is on one, and stops at a drop of more than five blocks. Left and right turn it, back or a new press of forward takes the reins again, and the view is free meanwhile |
| Whistle (Z) | the last mount ridden comes from up to 128 blocks away, on foot. It does not teleport |

Both keys are in Key Binds under Riding, and the hint on mounting names whatever they are set to. A mount left alone
stays within seven blocks of where its rider got off. Steps up are drawn smoothly, for the animal and for the view.

## Gear

| Item | Made of | Does |
|---|---|---|
| Saddlebags | either leather and string | nine slots, on a horse or an elk (donkeys and mules keep the chest) |
| Iron horseshoes | five iron ingots | 8% faster. Horses, donkeys and mules |
| Adamant horseshoes | iron horseshoes and an Adamant alloy | 16% faster, and falls four blocks further unhurt |

Used on the animal by hand; shears take the shoes off. Everything drops if the animal dies.

## Elk

Slower than most horses on the flat (6.7 to 9.7 blocks a second) and longer winded. Ridden, they step up two blocks, which also clears
fences; left alone they do not, so a paddock holds them. They trample at twice a horse's strength, bulls a quarter more.

Wild ones walk off from anyone standing upright without food in hand. They are tamed by feeding: hay bales work fastest,
and everything counts double in winter. (The elk page of the Field Guide says so once the player has watched one feed.)
A golden carrot or apple breeds a bull with a cow.

Trampling hits monsters, and whatever is hunting the rider. Other animals and players are never hurt.

Naturalist's deer with the old elk skin turn into these when they load.

## Where they live

`fauna` lines in `../elysium-atlas/variants/db/ecoregions`: mustangs in the Great Basin, the Wyoming Basin, the Colorado
Plateau and on the plains; burros in the Mojave and Sonoran deserts; elk in the Rockies, the Pacific Northwest and on the
northern plains. Before this no ecoregion of North America listed horses, and a region's list replaces the biome's own, so
there were none in the wild.

## Building and testing

`tools/make.py` draws the item icons and tack and writes the recipes, tags and names; run it after changing any. Then
`build.sh` (Java 25 and `MC_CP`, see the script).

`test/*.txt` are directions for `../elysium-moments/test/run.py`, two to four minutes each: `ride`, `edge` (never leaves a
platform), `elk` (taming, steps, a fence), `trample` and `keep` (bags, shoes, whistle; both need `--with test/Check.java`),
and `pictures` (with `--shader`). On a slow computer the client ticks slower than the server; `mount` counts client ticks.
