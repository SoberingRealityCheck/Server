# Elysium Map

A hand-drawn world map for Elysium. It is a modified port of two mods to Minecraft 26.2:

- **Surveyor** 1.2.4+26.1 (`folk.sisby.surveyor`): records explored land on the server and shares it between players.
- **Antique Atlas** 4, 3.1.2 (`folk.sisby.antique_atlas`): the map screen, markers and tiles. Client only.

One jar for both sides. Both keep their package names, so their history can be compared.

## State

Stages 1 to 3 of the plan are done: recorder and screen ported, then fitted to our world. **Not in the pack yet.** Ultimate
Map Atlases stays until this passes a play test.

What `dev/elysium/map` adds (overworld only):

- `BiomeLooks`: a regional biome draws like its parent (`assets/elysium_map/biome_looks.json`). The parents come from
  `elysium_atlas`; the map works without it.
- `SurfaceTiling`: hills and mountains from local relief (192 x 192 block window), not height above the sea. The highest steep
  land draws as rock or snow peaks.
- `RiverRenderer`: rivers and streams narrower than a water tile are drawn as lines, up to 4 chunks per tile.
- The recorder stops each column at its first floor, so caves are no longer scanned or stored. This cut recording from 17%
  to 3% of the server thread's samples while loading new land.

Known gaps:

- Streams break where trees hang over them, most likely because the recorder keeps the top surface only.
- Large mountain areas repeat one tile. They need more variants.
- Marsh and lake shores leave some small water scraps.
- Zoomed out, there is no region or world sheet yet (stage 4).
- The atlas opens by key only. There is no item yet.

## Differences from upstream

- `surveyor/terrain/ChunkSummary` reads chunk sections only when a column reaches them.
- `surveyor/` was ported from the decompiled jar (Mojang names), so upstream comments are missing. Read them at
  <https://github.com/sisby-folk/surveyor>.
- `gui/core/Component` is `GuiComponent`, to avoid a clash with the game's `Component`.
- `util/DrawBatcher` puts all tiles of a frame in one GUI element. The 26.2 GUI renderer compares elements in pairs, which is
  slow with thousands of them.
- Dropped: the atlas item and its in-hand map, the mixins, and the item config.

## Build

    JAVA_HOME=/path/to/jdk-25 MC_CLIENT_JAR=/path/to/26.2-client.jar ./build.sh

Writes `.build/elysium_map.jar`. `widen.py` applies the access widener to the compile-time classes.
`lib/kaleido-config` (settings library) is bundled in the jar.

## Licence

Code LGPL-3.0-or-later (`LICENSE`). Textures CC BY-NC-SA, see `CREDITS_textures`.
