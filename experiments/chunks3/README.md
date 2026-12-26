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

Quick loop: `-Dchunks3test.watch=FILE` keeps the test game open after its shots; see `Camera.watch` for the jobs it takes
(reload the pack, run commands, set properties, take a picture). `C3_SIZE`, `C3_SHOT_TIMEOUT` and `C3_TIMEOUT` shorten runs.

Runs on an Apple M4 Pro without shaders (about 190 fps at 2560x1440). Left out: most hooks into other mods.

Sable and Create Aeronautics (airships) work in cubic levels (`compat/SableCompat`, `mixin/compat/Sable*` and
`Simulated*`). While Sable is installed a cubic level reports Y -64 to 319, the room its ship plots need. Air pressure
falls by the real atmosphere's scale height, 8.4 km (`dimension_physics` data).
