# elysium-advancements

The "Elysium" advancement tab. A Fabric mod with data and no code, so it works on the server and in
singleplayer (files in `world/datapacks` only reach the server's world).

Everything here only notices what a player does. There are no rewards, recipes or restrictions.

## Change or add one

1. Edit `ADVANCEMENTS` in `build.py`. The helpers above it (`spyglass`, `glide`, `stand`, `region`, `has`) cover the triggers used so far.
2. Run `python3 build.py` and commit the jar it writes (`../overrides/mods/elysium_advancements.jar`).

Also rerun it after `elysium-atlas` adds biomes to an ecoregion listed in `REGIONS`: the region tags are built from its biome files.

## The set

| Title | Goal | Frame | Id |
|---|---|---|---|
| Elysium | Go for a walk. | task | `elysium:field/root` |
| Packed for the Trail | Get a traveler's backpack | task | `elysium:field/trail/backpack` |
| Under the Stars | Go to sleep with nothing overhead | task | `elysium:field/trail/under_the_stars` |
| Paper Trail | Make a map atlas | task | `elysium:field/trail/atlas` |
| Waymarker | Use a waystone | task | `elysium:field/trail/waystone` |
| Thin Air | Stand on a mountain above Y 250 | task | `elysium:field/trail/thin_air` |
| Some Assembly Required | Build a glider | task | `elysium:field/flight/glider` |
| Controlled Fall | Glide 30 blocks and land | task | `elysium:field/flight/first_flight` |
| Long Haul | Glide 500 blocks without touching down. An Unstable Core can get you high enough | goal | `elysium:field/flight/long_haul` |
| Bottled Weather | Machines drop Unstable Cores. Throw one at the ground and open your glider in the rising air | task | `elysium:field/flight/core` |
| Steel Outlasts Stone | Walk into a ruined city | task | `elysium:field/ruins/city` |
| Observation Deck | Stand in the open on a ruined tower, above Y 200 | goal | `elysium:field/ruins/observation_deck` |
| A Closer Look | Get a spyglass | task | `elysium:field/watch/spyglass` |
| Birdwatching | Watch a bird through a spyglass | task | `elysium:field/watch/bird` |
| Water's Edge | Watch a heron, a duck and a gull | task | `elysium:field/watch/waterside` |
| Night Shift | Watch an owl | task | `elysium:field/watch/owl` |
| Life List | Watch a swift, dove, hoopoe, owl, puffin, penguin, finch, heron, mallard, raven, gull and parakeet | challenge | `elysium:field/watch/life_list` |
| Keep Your Distance | Watch a bear from at least 20 blocks away | task | `elysium:field/watch/bear` |
| There She Blows | Watch a whale | task | `elysium:field/watch/whale` |
| Safari | Watch an elephant, giraffe, hippo, lion, rhino and zebra | goal | `elysium:field/watch/safari` |
| Grand Tour | Set foot in the Northeast, Texas, Yellowstone, the Alps and Japan | challenge | `elysium:field/regions/grand_tour` |
| Old Colonies | Set foot in the American Northeast | task | `elysium:field/regions/northeast` |
| Bluebonnet Country | Set foot in Texas | task | `elysium:field/regions/texas` |
| Caldera | Set foot in Yellowstone country | task | `elysium:field/regions/yellowstone` |
| Alpenglow | Set foot in the Alps | task | `elysium:field/regions/alps` |
| Island Arc | Set foot in Japan | task | `elysium:field/regions/japan` |

## Notes

- Matcha Flavoured removes the vanilla advancement tabs, so nothing here can use a vanilla parent.
- An advancement that needs a mod carries a load condition for it and for its ancestors' mods. Tag entries are all optional. Dropping a mod removes its advancements and leaves the rest.
- Collection criteria are named by what they record: an entity id (`birdsandflocks:dusk_owl`) or a region (`japan`). A guidebook can read them from the player's advancement progress.
- Glides count on landing, from the point where the player left the ground, with the glider still in hand. The glider drops 1 block per 4.4 forward, so 500 blocks needs a launch about 115 blocks up.
- Regions are RESOLVE ecoregions, which ignore borders. "Texas" also covers the parts of those ecoregions in Oklahoma, Louisiana and Mexico, and leaves out far West Texas and the Panhandle.
