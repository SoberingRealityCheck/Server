#!/usr/bin/env python3
"""Fill container/build/ with what the perf and flight images need.

    uv run container/assemble.py --pack PACK.mrpack --server-bundle SERVER.jar
    python3 perf/prepare.py PACK.mrpack --mc /opt/mc --jdk /opt/jdk25/lib/jvm

--mc and --jdk come from the render loop's setup.sh, which holds the game files.
"""
import argparse, shutil, subprocess, tempfile, urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
BUILD = HERE.parent / "container" / "build"
C2ME = "https://cdn.modrinth.com/data/VSNURh3q/versions/AwlLBKzp/c2me-fabric-mc26.2-0.4.2-alpha.0.79.jar"


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("pack", type=Path)
    ap.add_argument("--mc", type=Path, default=Path("/opt/mc"))
    ap.add_argument("--jdk", type=Path, default=Path("/opt/jdk25/lib/jvm"))
    a = ap.parse_args()

    (BUILD / "extra").mkdir(parents=True, exist_ok=True)
    urllib.request.urlretrieve(C2ME, BUILD / "extra" / "c2me.jar")
    shutil.copyfile(a.pack, BUILD / "pack.mrpack")
    for name in ("runner.py", "options.txt"):
        shutil.copyfile(HERE.parent / "render" / "image" / name, BUILD / name)
    with tempfile.TemporaryDirectory() as classes:
        source = HERE / "flight" / "src" / "dev" / "elysium" / "flight" / "Flight.java"
        cp = (a.mc / "compile-client.cp").read_text()
        subprocess.run([a.jdk / "bin/javac", "--release", "25", "-proc:none", "-nowarn", "-cp", cp, "-d", classes, source], check=True)
        shutil.copy(HERE / "flight" / "fabric.mod.json", classes)
        subprocess.run([a.jdk / "bin/jar", "--create", "--file", BUILD / "flight.jar", "-C", classes, "."], check=True)


if __name__ == "__main__":
    main()
