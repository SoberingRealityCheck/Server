# Chunks3 on Minecraft 26.2 (experiment, not part of the pack)

Port of [Chunks3](https://github.com/pirut/mc-mods/tree/main/mods/chunks3) by JR Bussard (pirut), LGPL-3.0-only.
Source: the 1.21.11 engine in upstream pull request 10 (commit 606bf33), which predates the Cubic world type.
See COPYING, COPYING.LESSER and CREDITS.md.

Needs /opt/mc and /opt/jdk25 (render-loop `mc-cache/setup.sh`) and xvfb for screenshots.

    python3 build.py                      # .build/chunks3.jar
    python3 tools/run_test.py             # server boot, save/reload check, screenshots
    python3 tools/check_hooks.py          # rough check of mixin targets

Grand Teton (generator from ../teton-1to1):

    export C3_JVM="-Dteton.tiles=/mnt/project-files/teton-1to1/tiles -Dchunks3test.time=3000"
    python3 tools/run_test.py --out /tmp/c3-teton --shots test/teton-shots.json

Shader packs: near cubes draw through Iris's terrain programs (`NearShaders`), far terrain and lakes through the pack's
Voxy code (`FarPack`, `FarIris`, `FarLod`). Checked with Illuminate 0.6.13, Iris 1.11.4 and Sodium 0.9.2 in software GL.
Two things to know on 26.2: Iris rewrites every read of `vxDepthTex*` to one minus the stored value, so far depth is
stored reversed; and the program it puts in place of the terrain pipelines takes `DynamicTransforms`, not `ChunkSection`.
`build.py` needs the Iris and Sodium jars in /tmp/irisjars (or `C3_SHADER_JARS`) to compile against.

What is thinner than a far voxel (a wind turbine's tower and blades) is sent beside the voxels as `gen/Slim` shapes, by
`Built.slim`, and drawn at its true width but never under a pixel. It is only seen: a tower a player takes down still shows
from where its `Built` turns to slim shapes.

Quick loop: `-Dchunks3test.watch=FILE` keeps the test game open after its shots; see `Camera.watch` for the jobs it takes
(reload the pack, run commands, set properties, take a picture). `C3_SIZE`, `C3_SHOT_TIMEOUT` and `C3_TIMEOUT` shorten runs.

Runs on an Apple M4 Pro without shaders (about 190 fps at 2560x1440). Left out: most hooks into other mods.

Sable and Create Aeronautics (airships) work in cubic levels (`compat/SableCompat`, `mixin/compat/Sable*` and
`Simulated*`). While Sable is installed a cubic level reports Y -64 to 319, the room its ship plots need. Create asks the level
for that range before it takes a block up, so `compat/CreateAssemblyMixin` answers with the cubes' own: without it no train,
piston or bearing could be assembled above 319. Air pressure
falls by the real atmosphere's scale height, 8.4 km (`dimension_physics` data).

## Changing the generator or the map under a world

A world keeps the land players visited. Each visited 16 by 16 column has a note of its ground, water and sky top
(`explored/` in the dimension's folder, `gen/Explored.java`), with the edition that made it: a checksum of the mods and
datapacks and the map's version. The generator keeps to the notes, so rock, air and the far view made later fit the saved
ground. New land leans to meet land of another edition over 48 to 192 blocks. Treetops, and ruins of up to 256 columns that
a player saw one end of, are saved whole once players have left.

A new kind of ruin or landform would appear in a line across land that players know. Its rule can ask `older("kind", x, z,
reach)`: whether a column within reach was visited before the world first had that kind. The first edition with it is noted in
`explored/since.txt`, and visited places stay without it for good.

Check it with `experiments/earth/tools/joins.py` (raised, lowered and slightly different maps).

Before a release that changes the generator, plants, structures or the map, run `experiments/earth/tools/audit.py` on a copy of
the live save, once with the live build and once with the new one (`--before`). It takes about eight minutes a run and says what
would come out differently inside visited land (which stays as saved) and up to 192 blocks beside it. "Not kept as noted" must be 0,
"tops not in the save" near 0. In a cloud thread, `cloudflare/earth/nearby.py` stands in for the tile service.

The audit looks only at saved cubes. The rock further down is made again at each visit, so a change to ores, caves or rock also needs
`experiments/earth/tools/deep.py`: `run` with the live build's `chunks3.jar` (`--engine`) and with the new one, then `compare`. Under
visited land no block may differ.

When trees change their wood, those cut by the edge of visited land would come out in two woods. `retree.py` in the same folder
gives the trees of visited land the new wood too, block for block, on a stopped world's files: run `audit.py --changes` on one copy of
the save with the live build and with the new one, `sites.py` if a list of builds is needed, `retree.py plan`, then `retree.py apply` on the newest save. What players placed, cut or
planted is left alone, and `--undo` turns the trees back on any later save. `sites.py` lists where players have built. `remake.py`
forgets visited land outside a list of columns, so that all of it is made again; that loses its animals and dropped items.

The Nether is not cubic: the game saves its chunks whole and never makes them again. Only the joins need care, so `EarthNether` (`../earth`)
notes the floor, the roof and the kind of land of each chunk as it is filled (`explored/` in the Nether's folder, one `Explored` for each height), bends new
land to meet them, lets the kinds of land at the edge run on for some way, and lists the great roots, folded grounds, slag fields and alpha islands it laid out (`laid.txt`). One that reaches into
old land stays as listed; new ones keep out of it. Chunks made before these notes existed meet changed land in a step. Not covered: the plainer
biomes of the Nether, which change in a line, and frozen lines and hanging cities that move. Check with two starts of the `nether`
job (`Joins.java`) and `experiments/earth/tools/nether_joins.py`.

Not to be changed in a world meant to last: its seed, the map projection and Y scale, the sea level (`sea_level.txt`), and
the names of blocks and biomes, as saved cubes lose what they can't find. Not covered: a river that moves
sideways (it ends in a bank), towns, sunken courts, gates and workshops whose place or height changes near visited land,
colours and plants (they change in a line), and land visited before the notes existed.
