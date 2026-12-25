# elysium-advancements

The "Elysium" advancement tab. A Fabric mod with data and no code, so it works on the server and in
singleplayer (files in `world/datapacks` only reach the server's world).

Everything here only notices what a player does. There are no rewards, recipes or restrictions.

## Change or add one

1. Edit `ADVANCEMENTS` in `build.py`. The helpers above it (`spyglass`, `glide`, `stand`, `region`, `has`) cover the triggers used so far.
2. Run `python3 build.py` and commit the jar it writes (`../overrides/mods/elysium_advancements.jar`).

Also rerun it after `elysium-atlas` adds biomes to an ecoregion listed in `REGIONS`: the region tags are built from its biome files.

## The set

Titles and descriptions follow Matcha's voice: a short classical or mythic title, then one terse line with a
clue (material nouns capitalised). Hints, not instructions: enough to act on, never a walkthrough. Don't reuse
a Matcha title. Entries one or two
steps below the root show from the first visit to the tab; keep the first things a new player needs there.

| Title | Hint | Frame | Id |
|---|---|---|---|
| Elysium | The Isles of the Blessed, long after the Blessed left | task | `elysium:field/root` |
| The Snail's Wisdom | Carry your House: Leather and Thread around a Chest, a Bed Roll below | task | `elysium:field/trail/backpack` |
| Nyx's Blanket | Lay your Bed Roll where no roof can see it | task | `elysium:field/trail/under_the_stars` |
| The Naming of Things | Bind a Feather to a Book, and whatever you meet is written down | task | `elysium:field/trail/field_guide` |
| The World, Unshouldered | Bind a Compass into a Book, and the land draws itself as you walk | task | `elysium:field/trail/atlas` |
| Hermes' Milestones | Mossy Stones remember every hand laid on them | task | `elysium:field/trail/waystone` |
| Olympian | Climb until the Air grows thin | task | `elysium:field/trail/thin_air` |
| Borrowed Wings | The sleepless have night Visitors. Their Membranes, on Leather and Sticks, will bear you | task | `elysium:field/flight/glider` |
| Leap of Faith | Fall with grace. Thirty paces out will do | task | `elysium:field/flight/first_flight` |
| Zephyr's Favour | Half a thousand blocks without touching the Earth. Warm Air rises | goal | `elysium:field/flight/long_haul` |
| A Stolen Heart | The old Guards keep a burning Heart. Win one, and cast it at your feet | task | `elysium:field/flight/core` |
| Ozymandias | Bare Frames stand where the crowds were. Seek straight lines on the horizon | task | `elysium:field/ruins/city` |
| Stylite | Stand atop the tallest Frame and look upon the Works | goal | `elysium:field/ruins/observation_deck` |
| The Last Departure | They did not all die. An Eye that yearns for the sky leans toward the Tower they left from | goal | `elysium:field/ruins/warp_station` |
| Black Thread | The old Guards were woven, not forged | task | `elysium:field/gear/carbon` |
| Still Thinking | Some city Cache holds a Mind that never went dark | task | `elysium:field/gear/thinking` |
| Arachne's Line | Black Thread, a Hook and a String | task | `elysium:field/gear/hook` |
| Forgotten Arts | Write the Black Thread into a Book, for your chest or your crossbow | task | `elysium:field/gear/books` |
| Second Wind | A hoarded Pattern and Black Thread make a better Wing at the Smithing Table | goal | `elysium:field/gear/carbon_glider` |
| Talos | Give enough thinking Parts a body, and it may take your side | goal | `elysium:field/gear/pet_drone` |
| Argus | Copper and Amethyst. The Wild is shy up close | task | `elysium:field/watch/spyglass` |
| Augury | Read the Birds as the old Priests did | task | `elysium:field/watch/bird` |
| Three Waders | Heron, Duck and Gull keep to the water's edge | task | `elysium:field/watch/waterside` |
| Minerva's Hour | One Bird keeps its watch after dusk | task | `elysium:field/watch/owl` |
| Parliament of Fowls | Seat all twelve: Swift, Dove, Hoopoe, Owl, Puffin, Penguin, Finch, Heron, Mallard, Raven, Gull and Parakeet | challenge | `elysium:field/watch/life_list` |
| Artemis' Distance | Behold the Great Bear from twenty paces, and no nearer | task | `elysium:field/watch/bear` |
| Leviathan | Watch the open Sea for its Breath | task | `elysium:field/watch/whale` |
| The Menagerie | Six giants of the warm Grass: Elephant, Giraffe, Hippo, Lion, Rhino and Zebra | goal | `elysium:field/watch/safari` |
| The Odyssey | Five far Shores: the old Northeast, Texas, Yellowstone, the Alps and Japan | challenge | `elysium:field/regions/grand_tour` |
| Walls That Fence Nothing | Red leaves and grey stone, far to the East | task | `elysium:field/regions/northeast` |
| Bluebonnet Roads | Blue Flowers line the old roads of the South | task | `elysium:field/regions/texas` |
| The Earth Exhales | Northward, the Ground still seethes | task | `elysium:field/regions/yellowstone` |
| The Sharp Teeth | White Peaks across the eastern Ocean | task | `elysium:field/regions/alps` |
| Blossom Isles | Islands in bloom, at the far side of the World | task | `elysium:field/regions/japan` |

## Notes

- Matcha Flavoured removes the vanilla advancement tabs, so nothing here can use a vanilla parent.
- An advancement that needs a mod carries a load condition for it and for its ancestors' mods. Tag entries are all optional. Dropping a mod removes its advancements and leaves the rest.
- Collection criteria are named by what they record: an entity id (`birdsandflocks:dusk_owl`) or a region (`japan`). A guidebook can read them from the player's advancement progress.
- Glides count on landing, from the point where the player left the ground, with the glider still in hand. The glider drops 1 block per 4.4 forward, so 500 blocks needs a launch about 115 blocks up.
- Regions are RESOLVE ecoregions, which ignore borders. "Texas" also covers the parts of those ecoregions in Oklahoma, Louisiana and Mexico, and leaves out far West Texas and the Panhandle.
