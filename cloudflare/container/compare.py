"""Do two worlds hold the same blocks? Reads Anvil region files directly.

    compare.py WORLD_A WORLD_B    prints one JSON line
"""
import collections, json, struct, sys, zlib
from pathlib import Path


def nbt(data: bytes) -> dict:
    """Just enough of NBT to read a chunk."""
    pos = 0

    def take(fmt: str):
        nonlocal pos
        v = struct.unpack_from(">" + fmt, data, pos)[0]
        pos += struct.calcsize(fmt)
        return v

    def string() -> str:
        nonlocal pos
        n = take("H")
        s = data[pos:pos + n].decode("utf-8", "replace")
        pos += n
        return s

    def value(tag: int):
        nonlocal pos
        if tag in (1, 2, 3, 4, 5, 6):
            return take("bhiqfd"[tag - 1])
        if tag == 7:
            n = take("i"); pos += n
            return None
        if tag == 8:
            return string()
        if tag == 9:
            t, n = take("b"), take("i")
            return [value(t) for _ in range(n)]
        if tag == 10:
            out = {}
            while t := take("b"):
                k = string()
                out[k] = value(t)
            return out
        n = take("i")  # int and long arrays
        fmt = f">{n}{'i' if tag == 11 else 'q'}"
        v = struct.unpack_from(fmt, data, pos)
        pos += struct.calcsize(fmt)
        return v

    tag = take("b")
    string()
    return value(tag)


def chunks(world: Path):
    """((x, z), chunk) for every fully generated overworld chunk."""
    files = list(world.rglob("region/r.*.mca"))
    for f in files:
        if any(d in f.as_posix() for d in ("DIM-1", "DIM1", "the_nether", "the_end")):
            continue
        raw = f.read_bytes()
        for i in range(1024):
            loc = int.from_bytes(raw[i * 4:i * 4 + 4], "big")
            if not loc:
                continue
            off = (loc >> 8) * 4096
            n = int.from_bytes(raw[off:off + 4], "big")
            if raw[off + 4] != 2:
                raise SystemExit(f"{f}: compression {raw[off + 4]} not handled")
            c = nbt(zlib.decompress(raw[off + 5:off + 4 + n]))
            if c.get("Status", "").endswith("full"):
                yield (c["xPos"], c["zPos"]), c


def blocks(section: dict) -> list[str]:
    states = section.get("block_states")
    if not states:
        return ["minecraft:air"] * 4096
    names = [p["Name"] for p in states["palette"]]
    if "data" not in states:
        return names * 4096 if len(names) == 1 else []
    bits = max(4, (len(names) - 1).bit_length())
    per, mask = 64 // bits, (1 << bits) - 1
    out = []
    for long in states["data"]:
        u = long & 0xFFFFFFFFFFFFFFFF
        out += [names[(u >> (bits * k)) & mask] for k in range(per)]
    return out[:4096]


def main() -> None:
    a = dict(chunks(Path(sys.argv[1])))
    total = differ = compared = 0
    kinds: collections.Counter = collections.Counter()
    for key, cb in chunks(Path(sys.argv[2])):
        if key not in a:
            continue
        compared += 1
        sa = {s["Y"]: s for s in a[key]["sections"]}
        for s in cb["sections"]:
            x, y = blocks(sa.get(s["Y"], {})), blocks(s)
            total += 4096
            if x != y:
                for p, q in zip(x, y):
                    if p != q:
                        differ += 1
                        kinds[f"{p.split(':')[1]} -> {q.split(':')[1]}"] += 1
    print(json.dumps({"chunks": compared, "blocks": total, "differ": differ,
                      "percent_same": round(100 * (1 - differ / max(1, total)), 4), "top": kinds.most_common(12)}))


if __name__ == "__main__":
    main()
