# elysium-tiles

Makes tiles of the real Earth for the 1:1 world (1 block = 1 metre): ground height, water and land cover, for any
place in North America, a moment after they are asked for. FORMAT.md describes the map frame and the files.

    cargo build --release

    # where is the Grand Teton?
    target/release/elysium-tiles block -110.8024 43.7412

    # a folder of tiles around it, 20 km across, at 1 and 4 m a pixel
    target/release/elysium-tiles area --at -856468,-461707 --size 20000 --levels 0,1 --out tiles --data packs

    # a web server: GET /{level}/{tx}_{tz}.elt or .elc
    target/release/elysium-tiles http --port 8080 --data packs

`--data` is a folder or web address with our water outlines (below). It can also be set as `EARTH_DATA_URL`, with
`EARTH_TOKEN` for the password. `../../cloudflare/earth` runs the web server and keeps every tile it has made.

## Where the data comes from

| what          | source                                         | detail | area            |
|---------------|------------------------------------------------|--------|-----------------|
| ground        | USGS 3DEP lidar, 129,000 files in 980 projects | 1 m    | most of the US  |
| ground        | Canada's HRDEM lidar mosaic                    | 1-2 m  | southern Canada |
| ground        | USGS 3DEP                                      | 10 m   | US              |
| ground        | Canada's MRDEM                                 | 30 m   | Canada          |
| ground        | Terrain Tiles on AWS (many national sources)   | 30 m   | world, sea floor|
| water outline | USGS National Hydrography Dataset              | ~ 5 m  | US              |
| lakes, streams | OpenStreetMap, as published by Overture Maps (ODbL)   | ~ 5 m  | outside the US  |
| water outline | ESA WorldCover 2021 (CC BY 4.0)                | 10 m   | world           |
| land cover    | ESA WorldCover 2021 (CC BY 4.0)                | 10 m   | world           |

All are public. Requests go out as "tile-maker" and say nothing about who is asking.

## How a tile is made

1. Take a square of 512 pixels and a margin of 64, and work out where each pixel is on Earth (`frame.rs`).
2. Ask the best source for each pixel's height. The files are huge, up to 400 MB, but they are cut into small
   chunks and hold smaller copies of themselves, so we download only the few chunks we need (`geotiff.rs`,
   `remote.rs`). Pixels it can't fill go to the next source, and the two are blended over 24 pixels (`heights.rs`).
3. Draw the water outlines. A lake gets one level, the middle height of up to 9 points well inside it. A river
   keeps the slope of the survey (`water.rs`).
4. Draw the streams that are only a line on the map: move each to the lowest ground within 8 m, let its surface only
   fall going down, and cut it into the ground (`creeks.rs`). Level 0 has all of them, level 1 those 3 m and wider.
5. Cut off the margin and pack it (`tile.rs`).

The margin is the trick that makes tiles meet. Blending and shore fixing look at neighbour pixels, never more than
56 away. With 64 pixels to spare, two tiles that share a border see the same neighbours there, so they come to the
same answer without knowing about each other.

`cache.rs` is worth reading if you are learning Rust: threads share downloads through it, and when two want the same
chunk one fetches it while the other waits.

## Water outlines

    python python/water_cells.py --out OUT          # about an hour for the 50 states; needs pyogrio, shapely, pyproj
    python python/water_pack.py OUT packs           # bundles them for upload
    python python/abroad_cells.py cut --out ABROAD --us OUT/outlines.pickle     # Canada, Mexico and the rest
    python python/abroad_cells.py packs --out ABROAD                            # needs pyarrow
    python python/creek_cells.py lines --out CREEKS # streams of the US, under half an hour
    cp ABROAD/lines/* CREEKS/lines/
    python python/creek_cells.py packs --out CREEKS # both: widths come from the length of streams above
    python python/abroad_cells.py packs --out CREEKS --areas washes --name washes     # the wide desert washes
    python python/abroad_cells.py sea --out SEA --box -180 4 -20 86                    # the coastline (10 min)
    python python/abroad_cells.py sea --out SEA --box 166 40 180 76                    # and across 180 degrees
    python python/abroad_cells.py packs --out SEA --areas sea --name sea
    python python/wet_cells.py us --out WET --us OUT/outlines.pickle            # ponds that dry out, playas, marsh (45 min)
    python python/wet_cells.py abroad --out WET --us OUT/outlines.pickle        # (30 min)
    python python/wet_cells.py satellite --out WET --us OUT/outlines.pickle     # (an hour or two)
    python python/abroad_cells.py packs --out WET --areas wet --name wet
    python python/wet_cells.py share --out WET --data packs                     # small ponds that no map shows
    python python/reach.py pick --out REACH        # where a higher sea gets in, from finished tiles: see its first lines

The data folder then holds `water/`, `abroad/`, `streams/`, `washes/`, `sea/` and `wet/`.

## The lidar list

`src/lidar.txt.gz` lists every 1 m file as "UTM zone, x, y, path" (x and y in 10 km). New surveys appear every month;
`python/lidar_list.py` makes it again.

## How big and how fast (measured 2026-12-26)

- A tile is 50 to 90 KB at 1 m a pixel, and 100 to 320 KB at the coarser levels. Land cover is 50 to 100 KB.
- 4 cores make about 25 tiles a second, downloads included. The first tile in a new area takes 1 to 5 seconds.
- Gliding at 30 blocks a second crosses a 1 m tile every 17 seconds, so a band 3 tiles wide needs one new
  tile every 6 seconds, about 13 KB a second.

## Known gaps

- Seasonal ponds outside the US come from 30 m satellite pixels: nothing under 1000 square metres, and blurred shores.
- Lake and river beds are unknown: under fresh water, ground = water surface.
- Stream widths are a guess from the length of streams above, not a measurement.
- Wide washes outside the US have only a line, at most 15 m wide.
- The sea floor is about 1 km a pixel, and the map set has none in Maracaibo and Frobisher Bay.
- Outside the US, a lake that OpenStreetMap lacks comes from 10 m pixels and is not forced flat.
