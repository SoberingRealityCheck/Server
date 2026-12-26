#!/usr/bin/env python3
"""Compile Elysium Earth (and its test mod) with plain javac.

usage: build.py            -> .build/elysium_earth.jar, .build/earthtest.jar
Needs /opt/mc and /opt/jdk25 (render-loop mc-cache/setup.sh) and ../chunks3/.build/chunks3.jar (../chunks3/build.py).
Ecliptic Seasons is compiled against only, never packed: ECLIPTIC_JAR, or it is downloaded.
The generator is compiled from ../chunks3/test/mod and ../teton-1to1/core, where its own thread works on it.
"""
import os, pathlib, shutil, subprocess, sys, zipfile

here = pathlib.Path(__file__).resolve().parent
out, chunks3, teton = here / ".build", here.parent / "chunks3", here.parent / "teton-1to1"
engine = chunks3 / ".build/chunks3.jar"
if not engine.exists():
    sys.exit(f"no {engine}: run {chunks3 / 'build.py'} first")
ecliptic = pathlib.Path(os.environ.get("ECLIPTIC_JAR") or out / "ecliptic.jar")
if not ecliptic.exists():
    ecliptic.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["curl", "-sfL", "-o", str(ecliptic), "https://cdn.modrinth.com/data/WXA03JUt/versions/sqHwkGHM/"
                    "EclipticSeasons-Fabricated-26.2-fabric-0.15.6.1.jar"], check=True)
base_cp = pathlib.Path("/opt/mc/compile-client.cp").read_text().strip()
env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")


def jar(name, sources, resources, extra_cp):
    classes = out / name
    shutil.rmtree(classes, ignore_errors=True)
    classes.mkdir(parents=True)
    run = subprocess.run(["/opt/jdk25/lib/jvm/bin/javac", "--release", "25", "-proc:none", "-nowarn", "-Xlint:none",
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


core = [f for f in (teton / "core/src").rglob("*.java") if "/tools/" not in f.as_posix()]
earth = jar("elysium_earth", [*(here / "src/main/java").rglob("*.java"), *core,
            chunks3 / "test/mod/src/main/java/io/github/pirut/chunks3test/cubic/TetonGenerator.java"],
            here / "src/main/resources", [engine, ecliptic])
jar("earthtest", (here / "test/src/main/java").rglob("*.java"), here / "test/src/main/resources",
    [engine, earth, ecliptic, here.parents[1] / "minecraft/overrides/mods/elysium_map.jar"])  # MapTest checks the map mod
