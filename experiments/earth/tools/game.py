#!/usr/bin/env python3
"""Boot the 1:1 generator with every content mod in the cloud, and photograph it.

usage: game.py JARS TILES server            two dedicated-server boots: generate, edit, save, read back
       game.py JARS TILES client SHOTS.json  pictures in OUT/client/screenshots, after a server run in the same OUT

JARS holds chunks3test.jar (experiments/chunks3/tools/build_test_mod.sh), earthgen.jar and elysium_atlas.jar (../build.sh);
TILES is a folder of .elt and .elc tiles. Needs /opt/mc and its cache (render-loop's mc-cache/setup.sh). Environment:
OUT (default /tmp/earth-run), COLUMNS=x,z;x,z checked by the server run, C3_SIZE, C3_SHOT_TIMEOUT.
A shot is {"name", "x", "z", "y" or "dy" (above ground), "yaw", "pitch"}. Software rendering is slow inside forest.
"""
import os
import pathlib
import shutil
import sys

REPO = pathlib.Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "experiments/chunks3/tools"))
import run_test as rt  # noqa: E402

CONTENT = ["Terralith", "tectonic", "lithostitched", "BiomesOPlenty", "GlitchCore", "TerraBlender", "WilderWild", "FrozenLib",
           "terrestria", "Nullscape", "naturalist", "geckolib", "cloth-config", "yet_another"]


def main():
    jars, tiles, stage = pathlib.Path(sys.argv[1]).resolve(), pathlib.Path(sys.argv[2]).resolve(), sys.argv[3]
    pack = REPO / "minecraft/overrides/mods"
    mods = [rt.FAPI, REPO / "experiments/chunks3/.build/chunks3.jar", jars / "chunks3test.jar", jars / "earthgen.jar",
            jars / "elysium_atlas.jar", pack / "elysium_flora.jar", pack / "elysium_fauna.jar"]
    mods = [str(m) for m in mods + [next((rt.MC / "cache").glob(n + "*.jar")) for n in CONTENT]]
    rt.JVM = [*rt.JVM, "-Dchunks3test.generator=dev.elysium.earth.gen.EarthGenerator", f"-Delysium.earth.tiles={tiles}",
              "-Dchunks3test.columns=" + os.environ.get("COLUMNS", "-852000,-460600;-856000,-461500")]
    # The pack's settings: without them Wilder Wild adds its own trees to every region.
    install = rt.install_mods

    def with_config(game, mods):
        install(game, mods)
        shutil.copytree(REPO / "minecraft/overrides/config", game / "config", dirs_exist_ok=True)
    rt.install_mods = with_config
    out = pathlib.Path(os.environ.get("OUT", "/tmp/earth-run"))
    out.mkdir(parents=True, exist_ok=True)
    if stage == "server":
        rt.server_stage(out, mods, False)
    else:
        rt.client_stage(out, mods, sys.argv[4])


if __name__ == "__main__":
    main()
