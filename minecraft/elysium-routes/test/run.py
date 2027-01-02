#!/usr/bin/env python3
"""Walks mechs along routes on a throwaway flat server: run.py ROUTES_JAR SABLE_JAR. Uses the walkers' test rig (see its run.py for LIBS) and their Trial.java, which builds the mechs."""
import os, pathlib, shutil, subprocess, sys, tempfile
here = pathlib.Path(__file__).resolve().parent
walkers, mods = here.parent.parent / "elysium-walkers/test", here.parent.parent
rig = pathlib.Path(tempfile.mkdtemp(prefix="routes-"))
test = os.environ.get("TEST", "Course")
for f in [walkers / "run.py", walkers / "Trial.java", walkers / "Zoo.java", here / f"{test}.java"]: shutil.copy(f, rig)
sys.exit(subprocess.run([sys.executable, rig / "run.py", *sys.argv[1:], mods / "create-mods/elysium_walkers.jar", mods / "overrides/mods/elysium_map.jar"], env=dict(os.environ, TEST=test)).returncode)
