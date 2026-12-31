# Ruined towns at true scale

Every town and city of North America, in ruins, at its real place in the 1:1 world. No town is listed or tuned:
the outlines, heights and streets come from Overture Maps (which joins OpenStreetMap, Microsoft, Google and USGS
data), and what became of each building follows from its place, size and use.

| step | what | time |
|---|---|---|
| `bake/gather.py --out RAW` | reads Overture's public files, keeps what lies in the map frame, sorts it into 32,768 m cells | about 25 min, 10 GB |
| `bake/pack.py RAW PACKS` | drops the lone buildings of open country, guesses missing heights, writes one `.etn` file a cell | see below |
| `bake/bundle.py PACKS OUT`, then `earth.py put-dir OUT data/towns/v1` (`cloudflare/earth`) | joins the files and puts them on the tile service; the game reads the 2,048 m blocks it needs by byte range | |

Needs `pip install pyarrow shapely pyproj numpy`. Both steps can be stopped and started again.

The game side is `experiments/earth`, package `dev.elysium.earth.town`:

- `TownFiles` reads a cell's file. The layout is in [FORMAT.md](FORMAT.md).
- `Towns` draws outlines and streets into tiles of 512 x 512 columns, and answers the engine (`Built`) and the land.
  `Towns.covers(x, z)` says whether a place is inside a town.
- `Building` works out one building's age: how it stands, its frame, its missing corner.
- `Palette` picks its blocks: mapped material and colour where known, else a mix that depends on height and climate.
- `Ruins` says what stands in a column, near and far: frames, walls, streets, tunnels and bridges.
  From 8 m voxels on, `Ruins.far` draws walls by each building's window pattern, with shade behind, and thins towers
  out towards the top; a plain sample of the blocks would give solid lumps.
- `Decay` holds what wears a place down, from its real climate (`experiments/earth/bake/bake_decay.py --print` lists it
- `Flora` holds what the ecoregion around a building grows: its turf, its bare earth and the leaves of its own broadleaved trees, which climb walls and seed on roofs. Streets and yards pick no soil or plants of their own: `Ruins.cover` returns null there and the land's ground shows.
  for 27 cities): dust, frost, salt, fire, cold, moss, plants, climbers, roots. They blend, so no list of regions is
  needed. To change how a climate looks, change the curves in the bake, or `weather`, `green` and `pave` in `Ruins`.
- `Building` rolls frame, outer walls (`skin`) and inside (`inside`) apart, each mostly near one end of its range.
- `Wreck` picks the few towers that have failed and how: leaning on a neighbour, sunk askew by water or on thawing
  ground, snapped with the top tilted, folded over, slumped to one corner, or right over and broken across what they
  hit. What moved is the upright tower turned as rigid lengths: a block is looked up where it stood, so any angle works.
  The chances are in `Wreck.of`. `TownView TILES - x z` lists those nearby.
- `Hold` turns the tallest tower of each city (60 m or more, none taller within 10 km) into a vaulted hall of the after
  age: nave, aisles, gallery, a loft over the door, battlement, cloths on the frame above. `Towns.holds` picks them, and
  leaves out any that players had come near before there were halls (`Land.older`). Chests and trial spawners are in
  `Finds.hall`; the log says `[halls]` with their places. The nearer a Nether gate, the blacker. `TownView` with
  `-Dholds=true` lists them, `HallWalk` tries whether they can be walked.
- `Held` takes away what decay leaves in the air: pieces of up to 1200 blocks that touch neither the ground nor anything
  larger, and plants without their ground. Everything that asks for a town's blocks goes through it.
- `Rooms` divides floors into rooms and leaves a few things in them. No loot and no lights; loot is only in `Finds`.

Bridges over more than 200 m of open water hang from cables; shorter ones may stand in girders. Towers stand where
the map has tall, slender buildings in the water beside the deck, else near the shores. Holes in a deck over
water leave a way round, so great bridges can be crossed on foot; viaducts on land lose whole spans.

Try it on one city: `gather.py --out RAW --lonlat -87.7 41.8 -87.55 41.95`, then `pack.py`, then put the file in a
tiles folder as `towns/v1/30_-9.etn`.

Data: © OpenStreetMap contributors and others, via the Overture Maps Foundation (buildings and roads under ODbL).
