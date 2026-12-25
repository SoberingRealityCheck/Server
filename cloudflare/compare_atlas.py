#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# dependencies = ["numpy"]
# ///
"""Compare two baked atlases: uv run compare_atlas.py ATLAS_A ATLAS_B

Files are compared unpacked, because the same data can compress to different
bytes. For terrain tiles that differ it says how far apart the heights are.
"""
import gzip, json, os, sys
from pathlib import Path
import numpy as np

SCRATCH = {"_l0_cache.npz", "_regions_preview.npy", "_pieces.json"}


def files(root: Path) -> set[str]:
    return {p.relative_to(root).as_posix() for p in root.rglob("*") if p.is_file() and p.name not in SCRATCH}


def content(p: Path) -> bytes:
    raw = p.read_bytes()
    return gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw


def main() -> int:
    a, b = Path(sys.argv[1]), Path(sys.argv[2])
    fa, fb = files(a), files(b)
    for name, only in (("A", fa - fb), ("B", fb - fa)):
        if only:
            print(f"only in {name}: {len(only)} files, e.g. {sorted(only)[:5]}")
    differ = []
    for f in sorted(fa & fb):
        x, y = content(a / f), content(b / f)
        if x == y:
            continue
        differ.append(f)
        if x[:4] == b"EATL" == y[:4] and len(x) == len(y):
            n = int.from_bytes(x[6:8], "little") ** 2
            h = [np.frombuffer(t[8:8 + 2 * n], "<i2").astype(int) for t in (x, y)]
            step = np.abs(h[0] - h[1])
            rest = [int((np.frombuffer(x[8 + k * n:8 + (k + 1) * n], "u1") != np.frombuffer(y[8 + k * n:8 + (k + 1) * n], "u1")).sum()) for k in (2, 3)]
            print(f"{f}: {(step > 0).sum()} heights differ, by at most {step.max() / 8} blocks; {rest[0]} relief and {rest[1]} biome cells")
        elif f == "atlas.json":
            p, q = json.loads(x), json.loads(y)
            print(f"{f}: keys that differ: {[k for k in p.keys() | q.keys() if p.get(k) != q.get(k)]}")
        else:
            print(f"{f}: differs ({len(x)} and {len(y)} bytes)")
    print(f"{len(fa & fb) - len(differ)} of {len(fa & fb)} shared files are the same")
    return 1 if differ or fa != fb else 0


if __name__ == "__main__":
    sys.exit(main())
