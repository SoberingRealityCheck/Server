# elysium-advancements

The "Elysium" advancement tab. A Fabric mod with data, a few icons and no code, so it works on the server and in
singleplayer (files in `world/datapacks` only reach the server's world).

The advancements only notice what a player does. There are no rewards, recipes or restrictions. The one thing that
changes play is the grass block's drops (`turf`): dug with a hoe it also gives a tuft of grass. Most
of the tall grass a player sees is drawn on the block by `elysium_grass` and cannot be cut, and Matcha's first fire
starts from cut grass (hoe, grass, tinder from grass and two sticks, campfire).

## Change or add one

1. Edit `ADVANCEMENTS` in `build.py`. The helpers above it (`spyglass`, `glide`, `stand`, `region`, `has`) cover the triggers used so far.
2. Run `python3 build.py` and commit the jar it writes (`../overrides/mods/elysium_advancements.jar`).

Also rerun it after `elysium-atlas` adds biomes to an ecoregion listed in `REGIONS`: the region tags are built from its biome files.

## Order

Crafting the Atlas comes first, then the Field Guide, and every branch grows from the Field Guide entry (`START`).
The game shows entries up to two steps past the last one earned, so a new player sees only those two and
Touch Grass, which hangs off the Atlas because a first night needs a fire; making the Atlas
shows the first entry of each branch, and making the Field Guide shows the next ones. Order hides entries, it does not
block them: something done early still counts and appears at once. Both entries want the item crafted, not found, so the
spawn camp's barrel should hold the ingredients.

## Icons

An icon is an item id, `looks_like("mod:item")` (any item model, such as Naturalist's animal faces) or `drawn("name")`
(a 16 x 16 picture written as text in `icons.py`). Avoid full blocks and plain items that do not say what to do, and
remember that Matcha redraws some vanilla items: its ender eye is a key.

## The set

Titles and descriptions are Clay's own wording: keep it as written. For new entries, state the goal where a
player would get stuck and stay vague where finding out is the fun. Don't reuse
a Matcha title.

Layout: the game draws one row for each entry that has nothing after it, so a branch is a chain, easiest first. Put a
new entry inside or at the end of the chain it fits, and not straight on the Field Guide (`START`). The order in a chain
only decides when an entry appears; it can be earned at any time. `build.py` stops if the tab grows past what fits on a
1080p screen at GUI scale 3.

| Title | Description | Frame | Id |
|---|---|---|---|
| Elysium |  | task | `elysium:field/root` |
| Where Am I??? | Craft a map atlas from a book and a compass | task | `elysium:field/trail/atlas` |
| Dedicated Journalist | Craft the Field Guide from a book and a feather | task | `elysium:field/trail/field_guide` |
| Touch Grass | Break tall grass with a hoe, then craft it with two sticks to start a fire | task | `elysium:field/trail/touch_grass` |
| Bonfire Lit | Use Estus Ash on a lit campfire, then touch it with an empty hand to respawn there | goal | `elysium:field/trail/bonfire` |
| Goodnight, Moon | Sleep under the open sky | task | `elysium:field/trail/under_the_stars` |
| Whatever's Around | Cook a stew, skewer or flatbread from what you find nearby. What you record in the Field Guide teaches you more | task | `elysium:field/trail/wild_cooking` |
| Hyah! | Craft a glider from phantom membranes, leather and sticks | task | `elysium:field/flight/glider` |
| Airborne | Glide 30 blocks and land | task | `elysium:field/flight/first_flight` |
| Yeet | Get an Unstable Core from a machine | task | `elysium:field/flight/core` |
| Patched with Care | Upgrade your Glider | goal | `elysium:field/gear/carbon_glider` |
| The Long Way Home | Warm air will carry you a very long way | goal | `elysium:field/flight/long_haul` |
| Ozymandias | Look on my works, ye Mighty, and despair. | task | `elysium:field/ruins/city` |
| Access Control | A path upwards | goal | `elysium:field/ruins/warp_station` |
| Perch | Stand on a ruined tower above Y 200 | goal | `elysium:field/ruins/observation_deck` |
| Loose Threads | Get carbon fiber | task | `elysium:field/gear/carbon` |
| Hello World | It's still humming! | task | `elysium:field/gear/thinking` |
| Of Course I Put A Grappling Hook In This Game | i had no choice | task | `elysium:field/gear/hook` |
| Antiques | Get a very Old upgrade... | task | `elysium:field/gear/books` |
| Reprogrammed | a new friend? | goal | `elysium:field/gear/pet_drone` |
| Argus | Get a spyglass | task | `elysium:field/watch/spyglass` |
| Good Morning, Bird | Observe a bird through a spyglass | task | `elysium:field/watch/bird` |
| Puddle Neighbours | Observe a heron, a duck and a gull | task | `elysium:field/watch/waterside` |
| Who? Who? | Observe an owl | task | `elysium:field/watch/owl` |
| Everyone's Here | Observe a swift, dove, hoopoe, owl, puffin, penguin, finch, heron, mallard, raven, gull and parakeet | challenge | `elysium:field/watch/life_list` |
| Personal Space | Observe a bear from at least 20 blocks away | task | `elysium:field/watch/bear` |
| A Very Big Sigh | Watch the open sea for a spout | task | `elysium:field/watch/whale` |
| The Long Grass | Observe an elephant, giraffe, hippo, lion, rhino and zebra | goal | `elysium:field/watch/safari` |
| Wolf... Quest? | Up north, the ground still steams | task | `elysium:field/regions/yellowstone` |
| Lone Star | Blue flowers along southern roads | task | `elysium:field/regions/texas` |
| Old Colonies | Red leaves and old stone walls, far to the east | task | `elysium:field/regions/northeast` |
| Postcards | Visit the Northeast, Texas and Yellowstone | challenge | `elysium:field/regions/grand_tour` |
| Olympian | The air is thin | task | `elysium:field/trail/thin_air` |
| Olympian | The air is thin | task | `elysium:field/trail/thin_air_earth` |

## Notes

- Keys in `HIDDEN` stay off the tab until earned (Olympian). Perch is a child of the warp station entry so that it appears only after the ruined city is found: the game shows an entry once one of the two above it is done.
- The game shuffles the branches from top to bottom at every server start. Only the order inside a chain is ours.
- The Alps and Japan are written but listed in `UNREACHABLE`, so they are not loaded on the North America map.
- Matcha Flavoured removes the vanilla advancement tabs, so nothing here can use a vanilla parent.
- An advancement that needs a mod carries a load condition for it and for its ancestors' mods. Tag entries are all optional. Dropping a mod removes its advancements and those after them in the chain (give those a new parent). Mind `elysium_map` and `elysium_guide`: the whole tab hangs from their entries.
- Collection criteria are named by what they record: an entity id (`birdsandflocks:dusk_owl`) or a region (`japan`). A guidebook can read them from the player's advancement progress.
- Glides count on landing, from the point where the player left the ground, with the glider still in hand. The glider drops 1 block per 4.4 forward, so 500 blocks needs a launch about 115 blocks up.
- Regions are RESOLVE ecoregions, which ignore borders. "Texas" also covers the parts of those ecoregions in Oklahoma, Louisiana and Mexico, and leaves out far West Texas and the Panhandle.
