"""Step 3: the cells' files joined into bundles of about 24 MB, because ten thousand small uploads take hours.

    python3 bundle.py PACKS OUT        then: earth.py put-dir OUT data/towns/v1

Writes OUT/{n}.bin and OUT/bundles.bin: i32 cx, i32 cz, i32 n, i32 offset for each cell. The game reads the list once and
then the parts of a bundle that it needs. It keeps both, so changed data needs a new version in the address
(TileSource.TOWNS).
"""
import glob, os, struct, sys

LIMIT = 24_000_000


def main(packs, out):
    os.makedirs(out, exist_ok=True)
    # Neighbours lie together.
    cells = sorted((tuple(map(int, os.path.basename(p)[:-4].split("_"))) for p in glob.glob(f"{packs}/*.etn")), key=lambda c: (c[1] >> 3, c[0] >> 3, c))
    index, bundle, n, total = [], bytearray(), 0, 0
    for cx, cz in cells:
        with open(f"{packs}/{cx}_{cz}.etn", "rb") as f: data = f.read()
        if bundle and len(bundle) + len(data) > LIMIT:
            with open(f"{out}/{n}.bin", "wb") as f: f.write(bundle)
            bundle, n = bytearray(), n + 1
        index.append(struct.pack("<iiii", cx, cz, n, len(bundle)))
        bundle += data; total += len(data)
    with open(f"{out}/{n}.bin", "wb") as f: f.write(bundle)
    with open(f"{out}/bundles.bin", "wb") as f: f.write(b"".join(index))
    print(f"{len(cells)} cells, {total / 1e6:.0f} MB in {n + 1} bundles")


if __name__ == "__main__":
    main(*sys.argv[1:])
