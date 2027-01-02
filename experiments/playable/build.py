#!/usr/bin/env python3
"""Compile Elysium Earth (and its test mod) with plain javac.

usage: build.py            -> .build/elysium_earth.jar, .build/earthtest.jar
Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh) and ../chunks3/.build/chunks3.jar (../chunks3/build.py).
Ecliptic Seasons is compiled against only, never packed: ECLIPTIC_JAR, or it is downloaded.
Builds the generator (../earth) as .build/earthgen.jar first, against the atlas mod in the pack.
"""
import os, pathlib, shutil, subprocess, sys, zipfile

here = pathlib.Path(__file__).resolve().parent
out, chunks3 = here / ".build", here.parent / "chunks3"
engine = chunks3 / ".build/chunks3.jar"
if not engine.exists():
    sys.exit(f"no {engine}: run {chunks3 / 'build.py'} first")
ecliptic = pathlib.Path(os.environ.get("ECLIPTIC_JAR") or out / "ecliptic.jar")
if not ecliptic.exists():
    ecliptic.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["curl", "-sfL", "-o", str(ecliptic), "https://cdn.modrinth.com/data/WXA03JUt/versions/sqHwkGHM/"
                    "EclipticSeasons-Fabricated-26.2-fabric-0.15.6.1.jar"], check=True)
# Outside the cloud: C3_CLASSPATH is the game and its libraries, C3_JAVAC a JDK 25's javac, as in ../chunks3/build.py.
base_cp = os.environ.get("C3_CLASSPATH") or pathlib.Path("/opt/mc/compile-client.cp").read_text().strip()
javac = os.environ.get("C3_JAVAC", "/opt/jdk25/lib/jvm/bin/javac")
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="", JAVA_HOME=str(pathlib.Path(javac).parents[1]), EARTH_CP=base_cp)


# The atlas jar in the repository can be older than its sources: ELYSIUM_ATLAS_JAR names a fresh one (../earth/tools/rebuild.sh).
atlas = pathlib.Path(os.environ.get("ELYSIUM_ATLAS_JAR") or here.parents[1] / "minecraft/server-overrides/mods/elysium_atlas.jar").resolve()
land = out / "earthgen.jar"
out.mkdir(exist_ok=True)
run = subprocess.run(["bash", str(here.parent / "earth/build.sh"), str(land), str(atlas)], env=env, stderr=subprocess.PIPE, text=True)
if run.returncode:
    sys.exit(f"{run.stderr[-3000:]}\nthe generator does not compile; if a method of dev.elysium.atlas is missing, {atlas} is older than its "
             "sources: run experiments/earth/tools/rebuild.sh OUT and set ELYSIUM_ATLAS_JAR=OUT/elysium_atlas.jar")


def jar(name, sources, resources, extra_cp):
    classes = out / name
    shutil.rmtree(classes, ignore_errors=True)
    classes.mkdir(parents=True)
    run = subprocess.run([javac, "--release", "25", "-proc:none", "-nowarn", "-Xlint:none",
                          "-d", str(classes), "-cp", ":".join([base_cp, *map(str, extra_cp)]), *map(str, sources)],
                         capture_output=True, text=True, env=env)
    if run.returncode:
        sys.exit(run.stderr)
    target = out / f"{name}.jar"
    with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as z:
        for root in (classes, resources):
            for f in sorted(root.rglob("*")):
                if f.is_file():
                    z.write(f, f.relative_to(root).as_posix())
    print("wrote", target)
    return target


earth = jar("elysium_earth", (here / "src/main/java").rglob("*.java"), here / "src/main/resources",
            [engine, land, atlas, ecliptic, here.parents[1] / "minecraft/overrides/mods/elysium_timber.jar"])  # OldLogs talks to it
jar("earthtest", (here / "test/src/main/java").rglob("*.java"), here / "test/src/main/resources",
    [engine, land, atlas, earth, ecliptic, here.parents[1] / "minecraft/overrides/mods/elysium_map.jar", here.parents[1] / "minecraft/overrides/mods/elysium_timber.jar",
     *(here.parents[1] / "minecraft/overrides/mods" / m for m in ("elysium-seasonal-spawns.jar", "elysium_fauna.jar", "elysium_guide.jar"))])  # MapTest, TimberTest, WildTest and BirdTest check these
