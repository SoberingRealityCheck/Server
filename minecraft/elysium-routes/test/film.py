#!/usr/bin/env python3
"""A table in the real client, with pictures: film.py OUT ROUTES_JAR SABLE_JAR; for the sky table MAIN=SkyFilm film.py OUT ROUTES_JAR AERONAUTICS_JAR CREATE_FLY_JAR CONFIG_API_JAR, with simulated.jar in SABLE and ART the folder aeronautics-assets of any game that has started with it. SHADER is a shader pack to wear; give Iris and Sodium as jars with it. Uses the walkers' film rig (see its film.py for what it needs)."""
import os, pathlib, shutil, subprocess, sys, tempfile
here = pathlib.Path(__file__).resolve().parent
walkers, mods = here.parent.parent / "elysium-walkers/test", here.parent.parent
main = os.environ.get("MAIN", "RouteFilm")
rig = pathlib.Path(tempfile.mkdtemp(prefix="routes-film-"))
for f in [walkers / "Trial.java", walkers / "Zoo.java", here / "RouteFilm.java", here / "SkyFilm.java", here / "Voyage.java"]: shutil.copy(f, rig)
(rig / "film.py").write_text((walkers / "film.py").read_text().replace('(out / "mods").mkdir()', '(out / "mods").mkdir(); art = os.environ.get("ART"); art and shutil.copytree(art, out / "aeronautics-assets"); shader = os.environ.get("SHADER"); shader and ((out / "shaderpacks").mkdir(), (out / "config").mkdir(), shutil.copy(shader, out / "shaderpacks"), (out / "config/iris.properties").write_text(f"enableShaders=true\\nshaderPack={pathlib.Path(shader).name}\\n"))').replace('[main, "Trial", "Zoo"] if main == "Film"', '[main, "Voyage"] if main == "SkyFilm" else [main, "Trial", "Zoo"] if main == "RouteFilm"'))
sys.exit(subprocess.run([sys.executable, rig / "film.py", *sys.argv[1:], mods / "create-mods/elysium_walkers.jar", mods / "overrides/mods/elysium_map.jar"], env=dict(os.environ, MAIN=main)).returncode)
