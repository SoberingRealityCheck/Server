# Elysium Map

A hand-drawn world map for Elysium. It is a modified port of two mods to Minecraft 26.2:

- **Surveyor** 1.2.4+26.1 (`folk.sisby.surveyor`): records explored land on the server and shares it between players.
- **Antique Atlas** 4, 3.1.2 (`folk.sisby.antique_atlas`): the map screen, markers and tiles. Client only.

One jar for both sides. Both keep their package names, so their history can be compared.

## State

Stages 1 and 2 of the plan are done: recorder and screen, unchanged in behaviour. **Not in the pack yet.** Ultimate Map
Atlases stays until this passes a play test.

Known gaps, for stage 3 and later:

- Height steps are 10/20/35/50 blocks above sea, so nearly all Alpine land draws as hills. Needs local relief.
- Regional biomes (`elysium:eco/...`) get tiles by biome tag. Some base biomes have no tag and no fallback. Needs a lookup by
  parent biome.
- Streams keep the land biome, so they are not drawn.
- Recording scans the whole column. It used 17% of the server thread's samples while new land was loading.
- The atlas opens by key only. There is no item yet.

## Differences from upstream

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
