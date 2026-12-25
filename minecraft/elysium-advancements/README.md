# elysium-advancements

The "Elysium" advancement tab. A Fabric mod with data and no code, so it works on the server and in
singleplayer (files in `world/datapacks` only reach the server's world).

Everything here only notices what a player does. There are no rewards, recipes or restrictions.

## Change or add one

1. Edit `ADVANCEMENTS` in `build.py`. The helpers above it (`spyglass`, `glide`, `stand`, `region`, `has`) cover the triggers used so far.
2. Run `python3 build.py` and commit the jar it writes (`../overrides/mods/elysium_advancements.jar`).

Also rerun it after `elysium-atlas` adds biomes to an ecoregion listed in `REGIONS`: the region tags are built from its biome files.

## The set

Titles are cozy (a few classical ones Clay liked stay). Judge each description: state the goal where a player
would otherwise get stuck (recipes, numbers, lists, actions); stay vague, but plain, where finding out is the fun
(places, discoveries). Don't reuse
a Matcha title. Entries one or two
steps below the root show from the first visit to the tab; keep the first things a new player needs there.

| Title | Description | Frame | Id |
|---|---|---|---|
| Elysium | It's quiet now. Stay a while | task | `elysium:field/root` |
| Home on Your Back | Get a traveler's backpack | task | `elysium:field/trail/backpack` |
| Goodnight, Sky | Sleep under the open sky | task | `elysium:field/trail/under_the_stars` |
| Dear Diary | Craft the Field Guide from a book and a feather | task | `elysium:field/trail/field_guide` |
| Where Was I? | Craft a map atlas from a book and a compass | task | `elysium:field/trail/atlas` |
| Old Friends | Use a waystone | task | `elysium:field/trail/waystone` |
| Olympian | Climb until the air gets thin | task | `elysium:field/trail/thin_air` |
| Night Visitors | Craft a glider from phantom membranes, leather and sticks | task | `elysium:field/flight/glider` |
| Just a Little Hop | Glide 30 blocks and land | task | `elysium:field/flight/first_flight` |
| The Long Way Home | Warm air will carry you a very long way | goal | `elysium:field/flight/long_haul` |
| A Warm Pocket | Get an Unstable Core from a machine | task | `elysium:field/flight/core` |
| Ozymandias | Go where the towers still stand | task | `elysium:field/ruins/city` |
| A Seat by the Window | Stand on a ruined tower above Y 200 | goal | `elysium:field/ruins/observation_deck` |
| Gone on Ahead | Find where they left from | goal | `elysium:field/ruins/warp_station` |
| Loose Threads | Get carbon fiber | task | `elysium:field/gear/carbon` |
| Still Dreaming | Something in the cities is still humming | task | `elysium:field/gear/thinking` |
| Come Here, You | Get a grappling hook | task | `elysium:field/gear/hook` |
| Bedtime Reading | Get a Force Shield, Longshot or EMP book | task | `elysium:field/gear/books` |
| Patched with Care | Upgrade your glider with carbon fiber | goal | `elysium:field/gear/carbon_glider` |
| A Little Company | Not every machine has to be an enemy | goal | `elysium:field/gear/pet_drone` |
| Argus | Get a spyglass | task | `elysium:field/watch/spyglass` |
| Good Morning, Bird | Observe a bird through a spyglass | task | `elysium:field/watch/bird` |
| Puddle Neighbours | Observe a heron, a duck and a gull | task | `elysium:field/watch/waterside` |
| Who's Up? | Observe an owl | task | `elysium:field/watch/owl` |
| Everyone's Here | Observe a swift, dove, hoopoe, owl, puffin, penguin, finch, heron, mallard, raven, gull and parakeet | challenge | `elysium:field/watch/life_list` |
| Big and Sleepy | Observe a bear from at least 20 blocks away | task | `elysium:field/watch/bear` |
| A Very Big Sigh | Watch the open sea for a spout | task | `elysium:field/watch/whale` |
| The Long Grass | Observe an elephant, giraffe, hippo, lion, rhino and zebra | goal | `elysium:field/watch/safari` |
| Postcards | Visit the Northeast, Texas, Yellowstone, the Alps and Japan | challenge | `elysium:field/regions/grand_tour` |
| Sweater Weather | Red leaves and old stone walls, far to the east | task | `elysium:field/regions/northeast` |
| Roadside Flowers | Blue flowers along southern roads | task | `elysium:field/regions/texas` |
| Bath Steam | Up north, the ground still steams | task | `elysium:field/regions/yellowstone` |
| Sugared Peaks | Snowy peaks across the eastern ocean | task | `elysium:field/regions/alps` |
| Petal Season | Blossoms on islands at the far side of the world | task | `elysium:field/regions/japan` |

## Notes

- Matcha Flavoured removes the vanilla advancement tabs, so nothing here can use a vanilla parent.
- An advancement that needs a mod carries a load condition for it and for its ancestors' mods. Tag entries are all optional. Dropping a mod removes its advancements and leaves the rest.
- Collection criteria are named by what they record: an entity id (`birdsandflocks:dusk_owl`) or a region (`japan`). A guidebook can read them from the player's advancement progress.
- Glides count on landing, from the point where the player left the ground, with the glider still in hand. The glider drops 1 block per 4.4 forward, so 500 blocks needs a launch about 115 blocks up.
- Regions are RESOLVE ecoregions, which ignore borders. "Texas" also covers the parts of those ecoregions in Oklahoma, Louisiana and Mexico, and leaves out far West Texas and the Panhandle.
