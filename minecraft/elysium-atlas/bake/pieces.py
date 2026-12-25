"""Keep finished pieces of a bake and reuse them when nothing that shapes them has changed.

A piece is stored under a key: a hash of everything that goes into it. Same key, same result, so a stored piece can
stand in for baking it again. The pieces and what their keys cover:

  L0        the code and biome inputs, the vertical settings, L0's own settings, the city patches that reach it
  a box     the same for that box, plus the finished L0 heights under it (its edge blends into them). Not its name
            and not the other boxes, so boxes can be added, removed or renumbered freely
  water     every level's key, the river and lake data. One piece: a river's level depends on all of its course
  regions   L0's key, the ecoregion polygons and the splits in variants/regions.py

A profile setting nobody told this file about counts for every piece (see NEUTRAL). That can rebuild too much, never
too little. Comments and layout in the code do not count.

ELYSIUM_PIECES says where pieces are kept: a folder, or a URL that takes GET and PUT. Unset, nothing is kept.
"""
import ast, hashlib, io, json, os, platform, tarfile, threading, urllib.error, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
WHERE = os.environ.get("ELYSIUM_PIECES", "").rstrip("/")
LOG = "_pieces.json"      # in the atlas folder: the levels' keys, for the later steps, and what was reused
# Profile keys that do not count for every piece: labels, and settings that each piece adds itself where they matter.
NEUTRAL = {"name", "notes", "hash", "atlas_version", "levels", "extent", "city_patches", "spawn_lonlat", "min_y", "max_y", "snap_rivers"}


def plain(v):
    """v without the private entries ("_...") that citypatch.py adds to the profile's city patches."""
    if isinstance(v, dict): return {str(k): plain(x) for k, x in v.items() if not str(k).startswith("_")}
    return [plain(x) for x in v] if isinstance(v, (list, tuple)) else v


def digest(*parts):
    h = hashlib.sha256()
    for p in parts:
        b = p if isinstance(p, bytes) else json.dumps(plain(p), sort_keys=True).encode()
        h.update(len(b).to_bytes(8, "little")); h.update(b)
    return h.hexdigest()


def files(*paths):
    """Digest of whole files."""
    out = []
    for p in paths:
        with open(p, "rb") as f: out.append(hashlib.file_digest(f, "sha256").hexdigest())
    return out


def code(*modules):
    """Digest of bake scripts without their comments and without main(). So main() must only arrange the work: anything
    that shapes the output belongs in another function."""
    out = []
    for m in modules:
        tree = ast.parse(open(os.path.join(HERE, m + ".py"), encoding="utf-8").read())
        tree.body = [n for n in tree.body if not (isinstance(n, ast.FunctionDef) and n.name == "main")
                     and not (isinstance(n, ast.Expr) and isinstance(n.value, ast.Constant))]
        out.append(ast.dump(tree))
    return digest(out)


def versions():
    import numpy, scipy, PIL
    return [platform.python_version_tuple()[:2], numpy.__version__, scipy.__version__, PIL.__version__]


def settings(P):
    return {k: v for k, v in P.items() if k not in NEUTRAL}


def get(key):
    """The stored bytes, or None. Anything wrong with the store counts as not stored."""
    if not WHERE: return None
    try:
        if WHERE.startswith("http"):
            with urllib.request.urlopen(f"{WHERE}/{key}", timeout=120) as r: raw = r.read()
        else:
            with open(os.path.join(WHERE, key), "rb") as f: raw = f.read()
    except urllib.error.HTTPError as e:
        if e.code != 404: print(f"pieces: {key[:12]} not read ({e})", flush=True)
        return None
    except FileNotFoundError: return None
    except OSError as e:
        print(f"pieces: {key[:12]} not read ({e})", flush=True); return None
    if hashlib.sha256(raw[32:]).digest() != raw[:32]:
        print(f"pieces: {key[:12]} is damaged, baking it again", flush=True); return None
    return raw[32:]


def put(key, data):
    if not WHERE: return
    raw = hashlib.sha256(data).digest() + data
    try:
        if WHERE.startswith("http"):
            urllib.request.urlopen(urllib.request.Request(f"{WHERE}/{key}", data=raw, method="PUT"), timeout=300).close()
        else:
            os.makedirs(WHERE, exist_ok=True); part = os.path.join(WHERE, f"{key}.{os.getpid()}-{threading.get_ident()}.part")
            with open(part, "wb") as f: f.write(raw)
            os.replace(part, os.path.join(WHERE, key))
    except OSError as e: print(f"pieces: {key[:12]} not stored ({e})", flush=True)


def pack(root, *names):
    """Files and folders of root as one tar. `NAME=OTHER` stores NAME as OTHER."""
    b = io.BytesIO()
    with tarfile.open(fileobj=b, mode="w") as t:
        for n in names:
            src, _, dst = n.partition("="); t.add(os.path.join(root, src), arcname=dst or src)
    return b.getvalue()


def unpack(data, root):
    with tarfile.open(fileobj=io.BytesIO(data)) as t: t.extractall(root, filter="data")


def read_log(adir):
    p = os.path.join(adir, LOG)
    return json.load(open(p)) if os.path.exists(p) else None


def write_log(adir, log):
    if WHERE: json.dump(log, open(os.path.join(adir, LOG), "w"))


def step(adir, name, key, bake, outputs):
    """Run a later step (water, regions) through the store. It adds one entry, `name`, to atlas.json and writes `outputs`."""
    mpath = os.path.join(adir, "atlas.json"); data = get(key) if key else None
    if data is not None:
        unpack(data, adir); entry = json.load(open(os.path.join(adir, "_entry.json"))); os.remove(os.path.join(adir, "_entry.json"))
        m = json.load(open(mpath)); m[name] = entry; json.dump(m, open(mpath, "w"), indent=1)
        print(f"{name}: unchanged, reused", flush=True)
    else:
        bake()
        if key and WHERE:
            json.dump(json.load(open(mpath))[name], open(os.path.join(adir, "_entry.json"), "w"))
            put(key, pack(adir, "_entry.json", *outputs)); os.remove(os.path.join(adir, "_entry.json"))
    log = read_log(adir)
    if log: log["reused" if data is not None else "baked"].append(name); write_log(adir, log)
