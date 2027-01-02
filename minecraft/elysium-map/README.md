# Elysium Map

A hand-drawn world map for Elysium. It is a modified port of two mods to Minecraft 26.2:

- **Surveyor** 1.2.4+26.1 (`folk.sisby.surveyor`): records explored land on the server and shares it between players.
- **Antique Atlas** 4, 3.1.2 (`folk.sisby.antique_atlas`): the map screen, markers and tiles. Client only.

One jar for both sides. Both keep their package names, so their history can be compared.

## State

Stages 1 to 5 of the plan are done, minus names and ruin tiles. In the pack as `overrides/mods/elysium_map.jar`; replaces Ultimate Map Atlases.

- The atlas is an item: book + compass. Use it, or press M while it is in the inventory.
- All its keys are in Controls, under "Atlas": opening it, and moving, zooming and changing dimension while it is open.
  Also A add, D delete, E edit the marker under the cursor (or the next one clicked), S measure, H hide markers, C center on
  the player, R reset the zoom. Buttons name the key that does the same. While a marker is being named, Enter keeps it and
  Esc drops it.
- The ruler (`MapRuler`): S or its button, then drag; or hold Shift and drag at any time. Metres and kilometres in a world one
  block to the metre, blocks elsewhere. It measures along the ground plane, without climbs.
- Death markers name who died, from the saved death message, so markers made before this show a name too.
- Zoom with the scroll wheel or +/-, out to 4096 chunks per tile (`widestTile`). A world one block to the metre
  opens at 32, about 15 km across the page, and keeps its zoom until you leave. A trackpad swipe is rate-limited (`ScrollSteps`).
- Ruined cities (atlas biomes `ruined_city`, `drowned_city`): up to 16 chunks per tile, building footprints of generated
  chunks (`CityRenderer`); from 32, a city skyline tile like any other drawing (`SurfaceTiling.isCity`).

What `dev/elysium/map` adds:

- `FarSurvey`: puts land within `revealRadius` chunks (Surveyor config, default 50) on the map without generating it.
  Heights and water come from `elysium_atlas`'s data through `AtlasTerrain`; other worlds ask the generator, which is far
  slower. A chunk that loads later replaces its survey. A survey is only a guess at natural ground, so it never draws
  buildings, the server sends the real record to players who got the guess, and a joining client asks for its guesses
  again. About 190 KB of storage per full circle.
- `NetherSurvey`: the Nether is the overworld inverted at 200:1. Every column is recorded as lava or ground straight from
  elysium_atlas's Nether map, so the roof and caverns don't show, with the biome of every 4 x 4 columns. `FarSurvey` reveals
  `netherRevealRadius` (default 16 chunks, about 50 km of overworld). On a 1:1 server the server alone records it.
- `NetherPage`: those records on the client, and their averages over squares up to 4096 blocks wide, so that coasts and
  rivers keep their shape at every zoom.
- `PlaceNames`, `PlaceLabels`: the ecoregion (or Nether biome) under the cursor heads the page, and from 4 chunks per
  tile the names are written on the map. Names are read from the biomes' translations.
- `FarSurvey` samples ground and water every 4 blocks, so rivers show on land nobody has loaded.
- `AtlasItem`: the atlas.
- Nothing built shows before somebody has been close enough to load it: surface structures once a piece is loaded near the
  player (`CubicSurvey.visit`), buried ones once entered or looked at, cities chunk by chunk (surveyed chunks of a city
  biome are drawn as plain land).
- Ruined towns of the 1:1 world: `CubicSurvey.markBuildings` records the columns inside buildings that still stand
  (`CubeGenerator.buildingFloor`) as biome `ruined_city`, which that world doesn't otherwise use.
- Players' builds there: roofs of crafted blocks, at least 3 blocks over the land and 6 columns to a chunk, are recorded as
  `drowned_city` (`CubicSurvey.MADE`). Land recorded before this has none until somebody loads it again.
- `SketchPainter` draws both alike, simpler with distance: single buildings (`buildings`) down to 8 blocks a pixel, then
  blocks with the streets left bare (`town`), narrow streets closing first, then a hatched shape with an outline. Towns too
  small for that get one mark, towers or a gable, and players' builds a house with a flag (`townMarks`). The sums behind it
  are in `Buildings`, a pyramid kept by `FarLand`, so whatever calls `SketchPainter.paint` gets them.
- Structure signs go one after another: small ones past 40 blocks a pixel, castles and the like past 140.
- Large places the generator builds itself (`CubeGenerator.places`: castle, village, hall, battlefield) become landmarks
  `elysium_map:place/<kind>/<x>/<z>` once their middle is loaded. A new kind needs a `Sign`, a line in
  `SurfaceTiling.signOf` and a name in `lang/en_us.json`; without them it is drawn as a ruin.
- Marks from `elysium_atlas` (`MapMarks` there): woken gates, their halts in the Nether and warp towers, each once somebody
  has loaded it. From then on everyone's map has it. The sketch draws them itself (`SketchPainter`, `GATE` and
  `TOWER`); maps that are not sketched use that mod's textures, made from the same strokes by `tools/Marks.java`.
- `BiomeLooks`: a regional biome draws like its parent (`assets/elysium_map/biome_looks.json`). The parents come from
  `elysium_atlas`; the map works without it.
- `SurfaceTiling`: hills from the relief of each 4 x 4 chunk cell. Mountain drawings only on ridges and summits.
- `RiverRenderer`: rivers and streams narrower than a water tile are drawn as lines, up to 4 chunks per tile.
- The recorder stops each column at its first floor, so caves are no longer scanned or stored. This cut recording from 17%
  to 3% of the server thread's samples while loading new land.
- Zoomed out, a tile takes the commonest of 16 samples (`WorldAtlasData.getTile`).

Known gaps:

- No ruin tiles.
- Streams break where trees hang over them.
- Dense forest and high country still repeat few drawings at 1 chunk per tile.
- Marsh and lake shores leave some small water scraps.

## Cubic worlds (Chunks3)

Chunks3 keeps a tall world's blocks in 16-block cubes, so its chunks look empty to the map. With Chunks3 installed,
`CubicSurvey` records such worlds from the cubes instead; other worlds take the old path, and the map runs without Chunks3.

- `CubeWorldMixin` (`elysium_map.cubic.mixins.json`, only applied with Chunks3) reports cubes that arrive, change or leave.
- Columns wait in a queue: 20 ticks after a cube arrives, 40 after an edit, and about 1 ms of recording a tick.
- Cubes load about 96 blocks above and below a player. Ground further down keeps its far survey until they come closer.
- `FarSurvey` takes heights from the world's generator. `SketchPainter` and `SurfaceTiling` have a `tall` mode with wider contours.
- Structure marks are checked by `MapTest` (`places`): none from 450 blocks away, there once visited.
- `VistaSurvey` sketches what a player can see from where they stand, out to `sightRadius` km (Surveyor config, default 60),
  in cells of 128 blocks (`Vista`). Within 6 km everything is drawn; beyond, only land in line of sight (`Sightline`), so
  climbing reveals country. Read from the generator's far levels (`CubeGenerator.glimpse`), never generated. Shared by all
  players, saved under `vista/`, about 2 KB per 4 km square, sent as `VistaPacket`.
- `FarLand` is the client's side: averaged as the map zooms out, rivers joined where the samples miss them.
- Far out, summits standing clear of their surroundings get a peak drawing (`SketchPainter.peak`).
- The Nether's map: `look.py new` with `-Dearthtest.netherMap=STEPS.json -Dearthtest.views=map` in EARTH_JVM travels and
  photographs it (`NetherMapCamera.java`), and `look.py --join` does so on a server where the player `Camera` is an operator.
- The Nether is matched at 200:1 when changing dimension on the map.

Test: `EARTH_JVM=-Dearthtest.map=true python3 experiments/playable/run.py` with this jar in `--mods` (`MapTest`).

## Differences from upstream

- `surveyor/terrain/ChunkSummary` reads chunk sections only when a column reaches them.
- `surveyor/` was ported from the decompiled jar (Mojang names), so upstream comments are missing. Read them at
  <https://github.com/sisby-folk/surveyor>.
- `gui/core/Component` is `GuiComponent`, to avoid a clash with the game's `Component`.
- `util/DrawBatcher` puts all tiles of a frame in one GUI element. The 26.2 GUI renderer compares elements in pairs, which is
  slow with thousands of them.
- Dropped: upstream's atlas item add-ons (in-hand map, mixins, item config). Ours is `dev/elysium/map/AtlasItem`.

## Build

    JAVA_HOME=/path/to/jdk-25 MC_CLIENT_JAR=/path/to/26.2-client.jar ./build.sh

Needs the Chunks3 jar to compile (not packed): `CHUNKS3_JAR`, or build `experiments/chunks3` first.
Writes `../overrides/mods/elysium_map.jar`. `widen.py` applies the access widener to the compile-time classes.
`lib/kaleido-config` (settings library) is bundled in the jar.

## Licence

Code LGPL-3.0-or-later (`LICENSE`). Textures CC BY-NC-SA, see `CREDITS_textures`.

## Charcoal sketch

The overworld is drawn in charcoal (`SketchPainter`, `SketchRenderer`) instead of terrain tiles: wobbly height
contours with shaded slopes, inked water, a ragged explored edge, and small drawings on top.

- Trees come from each ecoregion's species in `map_art.json` (`python3 tools/gen_art.py` after region changes):
  conifer, broadleaf, spreading, palm, cactus, yucca, snag, shrub. Where a chunk has been seen, the share of it under
  trees sets how thick they stand; elsewhere the region's tree cover does. They thin out as you zoom away.
- Structures are marked from their starting chunk by name (ruin, houses, tent, ship, temple, station). Ink under a mark is
  rubbed out along its strokes, so it has no box. Marks shrink to half size as the map zooms out.
  Underground ones are left out.
- Height: a sepia wash, bare paper at the lowest land on the page and darkest at the highest (`SketchPainter.relief`), and
  heights written on some contours, which are on round numbers. One fit serves the whole page, so one height is one shade on
  it. A square keeps its wash apart from its drawing (`SketchPainter.Sketch`), so when the fit changes (`SketchRenderer.fit`)
  every square on the page is shaded anew in the same frame and nothing is drawn again. The height under the cursor heads the page, after the place's name.
- Squares of 256 x 256 screen pixels are painted on a background thread and kept as textures.
- The Nether is sketched too (`SketchPainter.Page.NETHER`): red chalk for lava, pencil dust for ground, and the overworld's
  own ink line between them. Its coasts are the overworld's, and somebody who has explored enough should see that for
  themselves, so nothing on the page is louder than a coast and **no text says it**: far out the banks of rivers are drawn
  thinly, biomes are small pale drawings, and names head the page but are not written across it. Whatever one
  can stand on above the lava (folded ground, slag, wrecks) is read from chunks that have been loaded
  (`NetherSurvey.risen`) and left pale, without a coast. Hanging cities, fortresses and bastions
  appear once visited. The frozen line is blue.
- `sketchMap = false` in the Antique Atlas config brings the old tiles back.

Pictures: [mountains](pictures/mountains-before-after.jpg), [village](pictures/village.jpg),
[structure marks](pictures/structure-marks.png), [plains](pictures/plains-before-after.jpg),
[explored edge and city](pictures/edge-and-city.jpg).
