"""Makes the ready-to-open Teton world from a saved test world: no edits, one player beside Jenny Lake."""
import pathlib, shutil, sys, nbtlib
from nbtlib import Byte, Int, Double, Float, List, String
src, dst = map(pathlib.Path, sys.argv[1:3])
shutil.rmtree(dst, ignore_errors=True)
shutil.copytree(src, dst, ignore=shutil.ignore_patterns("session.lock", "dimensions", "level.dat_old", "icon.png", "stats", "advancements"))
level = nbtlib.load(dst / "level.dat"); d = level["Data"]
d["LevelName"] = String("Grand Teton 1to1"); d["allowCommands"] = Byte(1); d["GameType"] = Int(1)
level.save()
player = next((dst / "players/data").glob("*.dat")); p = nbtlib.load(player)
p["playerGameType"] = Int(1); p["previousPlayerGameType"] = Int(1)
p["Pos"] = List[Double]([Double(13400.5), Double(2200), Double(8600.5)])
p["Rotation"] = List[Float]([Float(85), Float(4)])
a = p["abilities"]
for k in ("instabuild", "mayBuild", "mayfly", "flying", "invulnerable"): a[k] = Byte(1)
p.save()
r = nbtlib.load(dst / "data/minecraft/game_rules.dat")
print(str(r)[:600])
def setrule(node):
    for k in list(node):
        if k.endswith("advance_time"): node[k] = type(node[k])(1); print("day cycle on")
        elif hasattr(node[k], "keys"): setrule(node[k])
setrule(r); r.save()
print(str(nbtlib.load(dst / "data/minecraft/world_clocks.dat"))[:400])
print(str(nbtlib.load(dst / "data/minecraft/world_gen_settings.dat"))[:900])
