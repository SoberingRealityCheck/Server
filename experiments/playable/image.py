#!/usr/bin/env python3
"""Lay out the 1:1 server for the Cloudflare game server, as cloudflare/container/assemble.py does for the 15 m world.

usage: image.py OUT_OF_ASSEMBLE [--tiles FILE]
Takes OUT_OF_ASSEMBLE/server (see assemble.py), Fabric's and Mojang's jars from /opt/mc, and the address and token of the tile
service from --tiles (a config/earth_tiles.json, never committed). Writes cloudflare/container/build/server, which is not
committed either. Then choose a new WORLD_NAME in cloudflare/game/wrangler.jsonc and run cloudflare/game.py deploy.
"""
import argparse, json, pathlib, shutil

REPO = pathlib.Path(__file__).resolve().parents[2]
MC = pathlib.Path("/opt/mc")
PRIVATE = pathlib.Path("/mnt/project-files/earth-1to1/private")

ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
ap.add_argument("pack", type=pathlib.Path)
ap.add_argument("--tiles", type=pathlib.Path)
a = ap.parse_args()
out = REPO / "cloudflare/container/build/server"
shutil.rmtree(out, ignore_errors=True)
shutil.copytree(a.pack / "server/files", out)
shutil.copytree(a.pack / "server/mods", out / "mods")
shutil.copytree(a.pack / "server/packs", out / "world/datapacks")
# The test layout shares the game's port with voice chat; the voice bridge there expects voice chat's own.
(out / "config/voicechat/voicechat-server.properties").unlink(missing_ok=True)
(out / "config/earth_tiles.json").write_text(a.tiles.read_text() if a.tiles else json.dumps(
    {k: (PRIVATE / f"{k}.txt").read_text().strip() for k in ("url", "token")}))
bundle = MC / "bundle/META-INF"
(out / "fabric").mkdir()
(out / "libraries").mkdir()
for jar in (MC / "libs").glob("*.jar"):
    shutil.copy(jar, out / "fabric")
for jar in (bundle / "libraries").rglob("*.jar"):
    shutil.copy(jar, out / "libraries")
shutil.copy(bundle / "versions/26.2/server-26.2.jar", out / "server.jar")
print(out, len(list((out / "mods").glob("*.jar"))), "mods,", round(sum(f.stat().st_size for f in out.rglob("*") if f.is_file()) / 1e6), "MB")
