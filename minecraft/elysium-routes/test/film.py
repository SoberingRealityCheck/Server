#!/usr/bin/env python3
"""The table in the real client, with pictures: film.py OUT ROUTES_JAR SABLE_JAR. Uses the walkers' film rig (see its film.py for what it needs)."""
import os, pathlib, shutil, subprocess, sys, tempfile
here = pathlib.Path(__file__).resolve().parent
walkers, mods = here.parent.parent / "elysium-walkers/test", here.parent.parent
rig = pathlib.Path(tempfile.mkdtemp(prefix="routes-film-"))
for f in [walkers / "Trial.java", walkers / "Zoo.java", here / "RouteFilm.java"]: shutil.copy(f, rig)
(rig / "film.py").write_text((walkers / "film.py").read_text().replace('[main, "Trial", "Zoo"] if main == "Film"', '[main, "Trial", "Zoo"] if main != "Alone"'))
sys.exit(subprocess.run([sys.executable, rig / "film.py", *sys.argv[1:], mods / "create-mods/elysium_walkers.jar", mods / "overrides/mods/elysium_map.jar"], env=dict(os.environ, MAIN="RouteFilm")).returncode)
