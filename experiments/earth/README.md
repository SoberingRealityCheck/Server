# The 1:1 world generator

Makes land anywhere elevation tiles reach, one block to the metre, as a Chunks3 `CubeGenerator`:
`dev.elysium.earth.gen.EarthGenerator.create(level, folder)`.

| part | what it does |
|---|---|
| `Land` | ground, water and distance to the bank from the tile pyramid (`minecraft/elysium-tiles/FORMAT.md`); a missing tile is answered by the next coarser level |
| `TileSource` | where tiles come from: a folder now (`-Delysium.earth.tiles` or `config/earth_tiles`), a server later |
| `Regions`, `Region` | ecoregion of any place, and its biomes, soil, rock and treeline, from `data/` |
| `data/belts.json` | the region at the foot of another: below a height, between two latitudes (and longitudes, if given), one ecoregion gives way to a second |
| `data/lone_trees.json` | how many lone trees and tall cacti open country keeps, by ecoregion, where satellites see shrubs, grass or bare ground |
| `Tors`, `data/tors.json` | seeded boulder piles and loose boulders of weathered granite deserts, where the survey is too coarse to hold the real ones |
| `GroundRules` (elysium_atlas) | scree, rock, snow, alpine and wet ground, one JSON per ecoregion in `minecraft/elysium-atlas/ground` or `ground/` here; a region without one gets rules made from its soil and treeline |
| `AreaRule` | code for one area, such as the Jemez; register with `EarthGenerator.addRule` |
| `LayeredRock` | an area rule for canyon country: rock beds that fold with a contact, slickrock, soil the colour of its rock. One JSON per area in `data/areas` (Jemez so far) |
| `EarthGenerator` | puts them together. Trees come from the ecoregion's own trees layer and are the same near and far; other plants, boulders and snow run as the biome's own features |

`data/` is made by `bake/bake_regions.py` from the ecoregion database; bake again after changing it.

Build: `experiments/chunks3/build.py`, then `OUT=atlas.jar minecraft/elysium-atlas/build.sh`, then `./build.sh earthgen.jar atlas.jar`.
Needs the mods chunks3, elysium_atlas (this branch: it adds `flora/Ground`) and elysium_flora, and the biome mods the
ecoregion database draws on: Terralith, Biomes O' Plenty, Wilder Wild, Terrestria.

## Land from a tile service

`config/earth_tiles.json` = `{"url": "https://...", "token": "..."}` makes the generator fetch tiles it lacks and keep them in
`config/earth_tiles` (`HttpTiles`). Never commit that file. Land whose tile cannot be had waits; it is never made up.

## Checking every region

`-Delysium.earth.survey=PLACES.json;OUT.jsonl` on a dedicated server generates a small patch at each place and writes what stands
there; `tools/survey_report.py OUT.jsonl` lists what looks wrong. 444 places take about ten seconds after boot. Run with the
pack's `minecraft/overrides/config`: without it Wilder Wild adds baobabs and jungle trees to every region.

## Nothing floats

`tools/floating.py LAYOUT --tiles CONFIG --at NAME,X,Z` generates a square of cubes at each place, without a player, and lists every
block and plant that nothing holds up. `--places FILE` also takes "the nearest gates, courts, sites, roads or structures"; `--regions N`
takes random places in every ecoregion; `--map` prints each loose piece layer by layer. What is kept on purpose: the null ship, whose
rock is weightless, and gravel over caves, as in vanilla.

Three things keep the land free of them. `Settled` (chunks3), the last step of a cube, removes plants that would drop at a block
update. `Mend` joins or clears loose pieces of gates, courts, wrecks and warp stations, and runs their chains up to a ceiling. `Loose`
finds the pieces for it. A block name the game lacks loads as air, so a tree model with one loses its limbs without an error.

## The Nether, warp stations, old highways and structures

| part | what it does |
|---|---|
| `EarthNether` | the Nether as the overworld inverted at 200:1: land is lava, sea and lakes are ground, and rivers run through the lava as causeways. `data/nether/` is made by `bake/bake_nether.py`; `relief.bin`, how far the real mountains hang from its roof, by `bake/bake_nether_relief.py` |
| `EarthSites` | places from the atlas mod at their real coordinates (warp station, dishes, cooling towers, wrecked ships), plus ships strewn by the seed. It is a `Built`, so the far view shows them too |
| `OldRoads` | motorways, trunk and primary roads, level from side to side on slopes and never lit. How worn they are changes over many hundreds of blocks, and the climate (`town/Decay`) decides how: soil and turf creeping in, sand drifts, plates broken by frost, plants along the cracks, landslips on steep ground. They stop at bridges and at the edge of a ruined town. `data/roads/roads.bin` is made by `bake/bake_roads.py` |
| `DeepCities` | the deep dark lies under each metro area of at least `ancient_cities_from` people (`data/structures.json`) and nowhere else. `data/metros.json` is made by `bake/bake_metros.py` from published populations (`bake/metros.tsv`), so that the places are those a player finds by looking up a list |
| `DeepMinds`, `Mind` | a buried computer under each of those cities, in place of vanilla's ancient city: chamber, hung core with the thinking machines, halls of stacks, sculk. Drawn by the seed. `tools/mind/MindView.java` pictures one without the game |
| `EarthGates`, `GateHall` | the gates to the Nether: one at the edge of each great city, more along the old highways, one a walk from the spawn, one 5 to 10 km from each warp station and none closer. `apart` in `data/gates.json` is the one number for how common they are. The sanctuary around each tear, raised by the kingdoms after the old world (stepped pit, ring wall and gatehouses, ribs of a fallen vault, hearths, guards, dead ground; one in three grown onto an old world frame), is drawn by the seed, its stone picked by the climate. `tools/gate/.../GateView.java` pictures several without the game |
| `EarthCourts`, `SunkenCourt` | sunken courts of the after age: about 180 blocks across and 80 deep, on broad flat ground away from towns, highways, gates and sites. `data/courts.json` sets how far apart. `tools/court/.../CourtView.java` pictures seeds without the game; `-Delysium.earth.courts=x,z,seed` puts one where it is wanted |
| `EarthTether`, `Tether` | the fallen tether of the second warp station: a broken line of five wound strands from west of Albuquerque to the Gulf, with loops, arches and torn ends. `data/tether/course.json` (made by `bake/bake_tether.py`) says where it runs; each 2.4 km between two of its places is made from the seed. It keeps off land visited before there was a tether. `-Delysium.earth.tether=none` leaves it out, `=70-75` lays only those stretches. `tools/tether/.../TetherView.java` pictures seeds without the game and counts blocks that nothing holds up. Buildings, bridges and streets under it are gone |
| `BrokenStation` | the dead warp station it tore away from, laid with stretch 0: the working one's plan, sheared off, its top lying beside it. `tools/tether/.../StationView.java` pictures seeds |
| `Behind` | something large that is made once, on a thread of its own: the broken station, each stretch of the tether, the templates of `EarthSites`. The ticking server never waits for it but is told the land is missing and asks again. `tools/tether/.../TetherWait.java` measures how long a tick is held up |
| `EarthCapitals`, `Almenar`, `Mounts`, on `Ruin` and `Masonry` | capitals of the after-age kingdoms, one a kingdom; Almenar of the Southern Rockies is the first. `capitals.json` sets where each is sought. A capital takes the best crag near its seat that is clear of everything else and of land people had visited (`older("capitals", ...)`). Its keepers come from trial spawners; one or two more ride what the biome there spawns (`mounts.json` lists what can carry a rider) and are there from the start. Finds to brush out lie in the well, the scree and the heap (`Ruin.buried()`). A camp by the path holds such animals in a pen, and a mailbox with a letter that a pigeon carries up to the lamp once it gets seeds. Blocks and items of other mods are left out when the mod is. `tools/ruin/.../CapitalFind.java` finds places without the game, `RuinWalk` with `-Dkind=almenar` checks that every seed can be walked, and `-Dearthtest.capital=x,y,z` (`../playable`) tries keepers, pen and letter on a server. |
| `EarthCastles`, `Castle`, `WalledVillage`, `GrandHall`, `Battlefield`, on `Ruin` and `Masonry` | fallen domains of the after age. A castle stands on the strongest hill of most 18 km squares; a walled village lies below its gate, a battlefield across the way to it and a roofless hall somewhere apart, each where the ground is easy enough. One number, gloom, runs from faded and overgrown to black and lost and is shared by a domain. `data/castles.json` sets the spacing, shares and range of gloom. The place of a castle follows from tiles of level 2 and coarser. The rest of its domain is laid out on level 1 tiles, and only voxels read from those (far level 3 and finer, about 3 km) ask for it; to far level 5, about 12 km, the castle alone is drawn, shaped on level 2. `-Delysium.earth.visit=x,z` makes a first visit's far view, to count what it fetches: castles add no level 0 or 1 tile. `tools/ruin`: `RuinView` pictures seeds without the game, `RuinWalk` checks that a player can walk them and that nothing floats (both take `-Dkind=castle`, `village`, `hall` or `battle`), `CastleFind` lists the domains about a place. `-Delysium.earth.castles=x,z,seed` puts one where it is wanted. Run the tools from another folder: they write logs where they run |
| `Country`, `Homestead`, `Bridge`, `Cottage`, `Trade`, `Trades` | the land round a fallen domain. Lanes find the least effort between its places and cross rivers on stone bridges; homesteads stand along them (farm, shepherd, beekeeper, woodcutter, potter, tanner, miller), and furlongs of ploughed strips, wild crops, orchard, meadow and pasture lie between, terraced on slopes. `Trade` names what each house was for and its chest, `Trades` furnishes it, in the village too. `country` in `data/castles.json` sets how many cottages and farms. `EarthCastles.known` lists places already laid out, for the map. `tools/ruin`: `CountryView` maps and pictures a domain on real tiles; `RuinView` and `RuinWalk` also take `-Dkind=homestead`. The game prints every place on a `[castles]` line; aim cameras from that, since the tools use another noise seed. In `playable`, `-Dearthtest.domain=x,z` opens every chest and tries the spawners on a server |
| `EarthWorkshops`, `Workshop` | ruined workshops of the after age beside the old highways, none in or near a town. Each is a stone hall with one Create machine seized in the middle of its work: what went in lies on one side, what came out on the other, and its drive (a dry race with a large wheel, or a windmill with broken arms) lacks at least one piece. Many have a yard: a rail siding with a stranded truck, a tank, or a vault. The seed draws the hall, the machine, the goods, the yard and the damage; the climate picks the stone. The blocks are Create's own, so a mended machine runs. `data/workshops.json` sets how far apart and which goods; without Create there are none. `-Delysium.earth.workshops=x,z,seed[,machine];...` puts some where they are wanted, `-Dearthtest.shops=x,z,reach` tests those within reach |
| `EarthDigs`, `Dig`, `Buried` | small after-age houses under 3 to 5 blocks of soil, to be found and brushed out. Straw-coloured lines in the turf follow the buried walls and a slumped bank shows the layers: soil, the house's floor, clean earth, one thin line of blackstone with gold (the same in every dig), a piece of an old world floor. The seed draws the rooms, their uses and how the house ended (burnt, left, stayed); the finds follow from the ending, and four of them are the sherds of one pot. Finds are vanilla suspicious gravel with loot tables written by `bake/dig_finds.py`; Lootr gives each player their own. `data/digs.json` sets how many there are: most lie near a castle, a few alone, only on fairly level ground and never in or beside places visited before the kind "digs" existed. `Ruin.buried()` puts a few finds in the ruins too (battlefield pits and one mound, rubbish heaps behind village trades, the basins of sunken courts; in castles a rubbish pit under the wall, a choked well, the fallen hall, the breach and the crypt; the floor of a grand hall; a heap below a held bridge), and `Finds.Site` a few in towns: silted cellars, lobbies, the foot of station stairs, open ground. A site is looked at only when a chunk near it is laid. Castle finds differ by gloom (`castle/taken`, `castle/left`), town finds by a slow noise (`town/went`, `waited`, `sudden`), and none of it is gear from the old world. `CastleFinds N` checks N castles and halls. Living villages, dams, tower halls, wind and solar farms and buried computers have none. `-Delysium.earth.digs=x,z,seed[,open];...` asks for a house; `open` draws one as if dug out. `tools/ruin`: `RuinView` takes `-Dkind=dig` (`-Dopen=true`), `DigCheck N` checks the finds of N seeds, `DigFind TILES SEED REACH x:z:lon:lat` lists the houses and finds of an area (without towns, roads or visited land, so read real places from the game log, "[digs]"). In `playable`, `-Dearthtest.dig=x,z,reach[,most];...` brushes up to `most` finds of each kind about each place |
| `Haunts` | places that suit old machines, for `minecraft/elysium-robots-next`: a mast, deep water, a green in a ruined town, room under an unheld overpass, a wide plain. Only names them, by seed and share, without waiting for the map; `older` kind `machines` keeps them out of land people knew |
| `EarthMasts`, `OldTower` | old radio towers for `elysium_radio`, none without it. Few, and never within 100 km of each other: they stand on the peaks and cliff edges that command the land, surveyed for the whole continent by `bake/bake_summits.py` (`data/summits.tsv`), and the world's seed picks among those. Legs reach down uneven rock. Clear of towns, roads and castles. Each has its own height, legs, taper, bracing, dishes and rust, some lie broken in the grass, and a round hut holds the dead transmitter. None is raised on land that was visited before the current edition, and none moves elsewhere for it. Numbers in `data/masts.json`; `tools/mast` draws them without the game, looks for floating blocks and lists where a seed puts them (`MastMap`); `-Dearthtest.masts=x,z,reach` tests them in the game |
| `EarthPower`, `Turbine` | the old world's wind and solar farms, each at its real place and turbine by turbine: 91,031 turbines with their real hub height and rotor where known, and 13,895 solar fields by their outline. Each turbine meets one of six ends (standing, headless, folded over, snapped, toppled, gone) by the seed, the climate and what is worn round it; standing ones have a ladder up a hollow tower. Solar fields are laid out in blocks with lanes, in rows to the south or in rows that turned with the sun and stopped at one hour. `data/power.gz` is made by `bake/bake_power.py` from Overture Maps (© OpenStreetMap contributors, ODbL). From far level 3 (about 1.4 km) to 5 (about 11 km) towers and blades are drawn as slim shapes (chunks3 `Slim`, `Turbine.slim`) with the same ends, angles and broken blades as near; past level 3 they stand on level 2 tiles. Players' land without them stays without (`older`: 400 blocks for turbines, 200 for solar). `tools/ruin/.../PowerView.java` pictures or lists them without the game; `-Dearthtest.power=x,z,solarX,solarZ` tries them on a server. About 2,700 stand in the risen sea or in lakes. `Overgrown` weathers and plants them by the climate and by the water they stand in: paint gone in streaks, a dark tide line, turf and brush along the blades, vines, Spanish moss and torn cables below, silt about the foot; in soft mud some lean (`Fate.LEANING`) and lost blades stick out of the bed. Dry ones hardly change. Turbines within 400 blocks of land visited before the kind "grown turbines" stay as they were. `PowerView -Dwater=N` stands them in water |
| `EarthCauseways`, `Causeway` | DRAFT: where the risen sea lies 1.5 to 24 m deep over a true motorway or trunk road, the old world had lifted the road on a viaduct; some stretches kilometres long, by a slow noise (`lifted`). A pier every 30 blocks, two legs under two storeys of pointed ribs, each broken by the seed and the stretch, overgrown by `Overgrown`. Slim posts from far level 3. `older`: kind "causeways", 200 blocks |
| `EarthDams`, `DamKeep`, `Perched` | the old world's concrete dams and the keeps on them. The survey already holds the dams as ground, so `data/dams.gz` (18,292 mapped lines, `bake/bake_dams.py`) only says where to look: the crest, its height and how steep it stands are measured from level 1 tiles, and a steep one gets a face of old concrete, near and far. On those 30 m high or more a street runs along the crest between two gatehouses, with houses corbelled out over the drop and a great tower astride it. A dam whose crest is lost in the survey (Elephant Butte) is left as ground. `older`: half its length and 200 blocks. `-Ddams.tell=true` says what was measured |
| `EarthCrossings`, `Overpass` | where a motorway or trunk road went over another (`data/crossings.gz`, 9,049 places, `bake/bake_crossings.py`). The banks in the survey give the decks' height; decks, girders and columns span them, with spans fallen on the road below. Out of town 65 in 100 were held: arches walled up between the columns, a street on the deck with a toll house, an inn and more, two gatehouses, and a round stair tower from the lower road to the upper and on to a look-out. `older`: 300 blocks. Both data files are from Overture Maps (© OpenStreetMap contributors, ODbL). `tools/ruin/.../DamView.java` pictures and walks either without the game (`-Dcrossing=true`); `-Dearthtest.domain=x,z -Dearthtest.keep=x,z` tries what stands within 600 blocks on a server |
| `EarthDishes`, `Dish` | the old world's radio dishes where they stood (`data/dishes.tsv`, 427 dishes at their real size where known, `bake/bake_dishes.py`): the Very Large Array as 27 dishes in its second smallest layout, with its 45 empty stations and the beds of its railway, the Very Long Baseline Array's other stations, Green Bank, Arecibo, Goldstone and more, and 50 fields of earth stations. Every dish is made by the seed: how it was mounted, which way its place looked at the end, whether it stands, nods, is torn, bare or fallen, which panels are gone, rust, moss and vines. They are drawn to about 11 km. `older`: how wide the dish is and 200 blocks. The three by Fort Davis are older and stay as they were (`sites.json`). NRAO's surveyed stations; Overture Maps (© OpenStreetMap contributors, ODbL); `bake/dishes.tsv` is by hand, and its rows marked `site` are only right to some hundred metres. `tools/ruin/.../DishView.java` pictures them without the game; server test `-Dearthtest.dishes=x,z` |
| `data/structures.json` | the share of its places each structure set keeps, drawn by the seed. Strongholds are off: the warp station holds the End portal |

A gate's tear sleeps until Estus is offered to it (item tag `elysium_atlas:kindling`, Estus Ash), from either side. Three to
five cold hearths stand about it. Each takes one measure, given to it as to a campfire or to the tear itself, and with the last
one burning the gate is open for everyone for good (`Gates.offer`). Broken hearths are not missed, so a gate can always be
woken. The guards of every sanctuary pay out Estus Ash and so does glowstone in the Nether, where a halt has three hearths. Each gate has
its own halt in the Nether at a 200th of its place, so there is no search for a portal. While a world has gates, obsidian
frames do not light and no ruined portals are made (`Gates` in the atlas mod); portals lit before keep working. Orbital keys
(eyes of ender) do not fly: using one projects a signal of blue light that points the way (`KeySignal`), to the nearest warp
station, or in the Nether to the halt of the gate nearest to it. It gives no distance and the key is not used up.

Four things lead to a gate, none of them written down: a side road from the nearest highway to the hall's ramp; the highways
within 2.6 km, which have lasted better the nearer they come and carry a thin line of dark stone with a little gold in the middle, in longer and longer
pieces; ribs 62 to 125 blocks high in dead ground reaching some 380 blocks every way; and a stain in the sky from up to 80 km
while nobody has woken the gate; then it clears for everyone and `MapMarks` puts the gate on the shared map
(`GateSky` in the atlas mod sends each player the sleeping gates about them, `GateStains` hands the nearest four to Iris as uniforms
`elysium_gate_0`..`3` and `elysium_gate_looks`, Illuminate draws it, narrowing to smoke over the tear itself within some 3 km). `Gates.nearestAsleep` answers which gate is nearest that
nobody has woken.

Test, on a dedicated server with the pack: `experiments/playable/run.py` with `-Dearthtest.travel=PLACES.json`
(`[[x, z], ...]`, the places structures are looked for). Add `-Dearthtest.travel.structures=true` for the structures alone, `-Dearthtest.travel.only=true` to leave them out. `-Dearthtest.travel.cities=true`
tests the ancient cities.

## Ruined towns

`dev.elysium.earth.town` puts every town of North America into the world, in ruins, from map data; see
`minecraft/elysium-towns` for the data and what each class does. Without town files (`towns/v1/*.etn` in the tiles
folder or on the tile service) the world has no towns.

To see a town without starting the game, on flat ground, in some seconds (`tools/town/TownView.java`):

    CP="$(cat /opt/mc/compile-client.cp):../chunks3/.build/chunks3.jar:earthgen.jar:atlas.jar"
    javac -cp "$CP" -d out tools/town/TownView.java
    java -cp "out:$CP" TownView TILES view.png 2131800 -390900 140 190 5     # x z height yaw pitch: Manhattan from the south
    java -cp "out:$CP" TownView TILES - 1008448 -276630                      # stashes, guarded towers, tunnels nearby

`FloatCheck TILES x z [x z ...]`, beside it, lists blocks and plants of a town that nothing holds up; there should be none.
Give it the real height of the place too (`-Dground=2239` for Mexico City): heights over 2,047 do not fit in a packed `BlockPos`.

`SeenCheck TILES OUT.txt -Dvisited=FILE` sums up the town blocks of columns people have been in, and round them. Run it with two
builds and compare the files, to see what a change to the towns does to explored land.

Two switches for judging a change: `-Dseed=N` draws another world's ruins, to look for repetition, and `-Dfar=true`
draws what lies past 200 m in far voxels, as the game does. Compare the same view with and without it: the last line
of output says how much of the sky is covered, which should agree.
