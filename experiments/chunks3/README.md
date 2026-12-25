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

Left out: shader packs (no Iris/Illuminate), hooks into other mods. Not tested on macOS or with a real GPU.
