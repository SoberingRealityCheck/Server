#!/usr/bin/env python3
"""Generate the Elysium machine-mob resource pack (client-overrides/resourcepacks/elysium-machines).

    python3 tools/machine_mobs.py

Blaze, breeze, guardians, shulker and ghast become old machines, and the warden a machine taken by rot: Entity Model Features (.jem) models with
their own textures, plus reskinned projectiles. Hitboxes, attacks and drops are vanilla. Every pixel here
is drawn by this script. Needs numpy and Pillow.
"""
import json, math, shutil
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "client-overrides" / "resourcepacks" / "elysium-machines"
MC = OUT / "assets" / "minecraft"
rng = np.random.default_rng(7)

HULL, MID, LIGHT = (62, 63, 68), (90, 91, 95), (128, 126, 120)
DARK, BLACK = (38, 38, 43), (22, 21, 25)
BRASS, RUST, RUST2 = (146, 116, 66), (120, 74, 48), (92, 58, 42)
CONC, CONC2 = (156, 148, 132), (132, 125, 112)
AMB, HOT, EMBER = (255, 190, 84), (255, 232, 170), (196, 92, 40)
TEAL, CYAN = (52, 112, 108), (138, 232, 216)
GLOW = {AMB, HOT, EMBER, CYAN}

def tex(w, h, col, grain=4):
    """flat face with faint low-contrast wear"""
    a = np.zeros((h, w, 4), np.uint8); a[..., 3] = 255
    n = rng.choice([-grain, 0, 0, 0, grain], size=(h, w))[..., None]
    a[..., :3] = np.clip(np.array(col) + n, 0, 255)
    return a

def paint(a, x, y, w, h, col):
    a[max(y, 0):y + h, max(x, 0):x + w, :3] = col

def mark(a, pts, col):
    for x, y in pts:
        if 0 <= y < a.shape[0] and 0 <= x < a.shape[1]:
            a[y, x, :3] = col

FACES = ("front", "back", "right", "left", "top", "bottom")

def box(c, size, col, deco=None, rot=(0, 0, 0), grain=4):
    w, h, d = size
    dims = dict(front=(w, h), back=(w, h), right=(d, h), left=(d, h), top=(w, d), bottom=(w, d))
    t = {f: tex(max(int(round(a)), 1), max(int(round(b)), 1), col, grain) for f, (a, b) in dims.items()}
    if deco:
        for f in FACES:
            deco(f, t[f])
    return dict(c=np.array(c, float), s=np.array(size, float), t=t, rot=rot)

def rmat(rx, ry, rz):
    cx, sx, cy, sy, cz, sz = np.cos(rx), np.sin(rx), np.cos(ry), np.sin(ry), np.cos(rz), np.sin(rz)
    X = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
    Y = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    Z = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]])
    return Y @ X @ Z

def rods(t=0.0):
    """vanilla rod centres: three rings of four"""
    out = []
    for ring, (rad, y, a0) in enumerate(((9, -2, 0.0), (7, -6, np.pi / 4), (5, -15, 0.47))):
        for i in range(4):
            a = a0 + i * np.pi / 2
            bob = np.cos((i * (2 if ring < 2 else 1.5) + t) * (.25 if ring < 2 else .5))
            out.append((ring, i, (np.cos(a) * rad, y - bob, np.sin(a) * rad)))
    return out

def reskin_sheet():
    """64x32, same layout as vanilla: resource pack only"""
    s = np.zeros((32, 64, 4), np.uint8)
    def put(x, y, a):
        s[y:y + a.shape[0], x:x + a.shape[1]] = a
    for x, y, col in ((8, 0, MID), (16, 0, DARK), (0, 8, HULL), (8, 8, HULL), (16, 8, HULL), (24, 8, HULL)):
        put(x, y, tex(8, 8, col))
    front = s[8:16, 8:16]
    paint(front, 0, 0, 8, 2, MID); paint(front, 1, 3, 6, 3, BLACK)          # brow and visor housing
    paint(front, 1, 4, 2, 1, AMB); paint(front, 5, 4, 2, 1, AMB); mark(front, [(3, 4), (4, 4)], EMBER)
    mark(front, [(0, 7), (7, 2)], BRASS); mark(front, [(6, 6), (6, 7)], RUST)
    for x0 in (0, 16):                                                        # side vents, unequal
        side = s[8:16, x0:x0 + 8]
        for yy, a, n in ((2, 2, 4), (4, 2, 4), (6, 3, 2)):
            paint(side, a, yy, n, 1, BLACK)
        paint(side, 3, 4, 2, 1, EMBER)
    back = s[8:16, 24:32]
    paint(back, 2, 2, 4, 4, BLACK); paint(back, 3, 3, 2, 2, AMB); mark(back, [(1, 6), (1, 7), (2, 7)], RUST)
    top = s[0:8, 8:16]
    paint(top, 2, 2, 4, 4, DARK); paint(top, 3, 3, 2, 2, BRASS); mark(top, [(6, 1), (7, 1), (7, 2)], RUST2)
    # rods: (0,16), box 2x8x2
    for x, col in ((2, MID), (4, DARK)):
        put(x, 16, tex(2, 2, col))
    for x in (0, 2, 4, 6):
        r = tex(2, 8, HULL, 3)
        paint(r, 0, 0, 2, 1, BRASS); paint(r, 0, 1, 2, 1, DARK)
        paint(r, 0, 4, 2, 2, EMBER); paint(r, 0, 6, 2, 1, AMB); paint(r, 0, 7, 2, 1, HOT)
        put(x, 18, r)
    return s

def new_blaze():
    B = []
    def core(f, a):
        a[..., :3] = EMBER; paint(a, 1, 1, 4, 4, AMB); paint(a, 2, 2, 2, 2, HOT)
    B.append(box((0, 0, 0), (6, 6, 6), EMBER, core))
    # face plate with a visor
    def face(f, a):
        if f == "front":
            paint(a, 1, 3, 6, 2, BLACK); paint(a, 1, 3, 2, 1, AMB); paint(a, 5, 3, 2, 1, AMB)
            mark(a, [(0, 0), (7, 0), (0, 7)], BRASS); mark(a, [(6, 6), (6, 7), (5, 7)], RUST)
    B.append(box((0, 0, 4), (8, 8, 2), HULL, face))
    def vents(f, a):
        if f in ("left", "right"):
            paint(a, 1, 2, 3, 1, BLACK); paint(a, 1, 4, 3, 1, BLACK); mark(a, [(4, 7)], RUST)
    B.append(box((-4, 0, -.5), (2, 8, 6), HULL, vents))                        # one side plate...
    B.append(box((4.6, -2, -1), (1.5, 4, 5), MID, vents, rot=(0, 0, -.35)))    # ...the other torn loose
    B.append(box((0, 4.2, -.5), (8, 1.6, 7), MID, lambda f, a: f == "top" and paint(a, 2, 2, 4, 3, DARK)))
    B.append(box((0, 0, -4), (6, 6, 2), DARK, lambda f, a: f == "back" and paint(a, 2, 2, 2, 2, AMB)))
    B.append(box((2.5, 7, -2), (1, 4, 1), MID, rot=(0, 0, -.25)))              # bent mast
    B.append(box((3.2, 9.3, -2), (2, 1, 1), BRASS))
    for ring, i, p in rods():
        broken = (ring, i) == (1, 3)
        h = 4 if broken else 6
        x, y, zz = p
        y += 2 if broken else 0
        def shaft(f, a, h=h):
            a[..., :3] = DARK
            if f not in ("top", "bottom"):
                paint(a, 0, h - 3, 2, 1, EMBER); paint(a, 0, h - 2, 2, 1, AMB); paint(a, 0, h - 1, 2, 1, HOT)
        B.append(box((x, y, zz), (1.6, h, 1.6), DARK, shaft))
        B.append(box((x, y + h / 2 + .5, zz), (2.8, 1.4, 2.8), BRASS if ring == 0 else MID))
        if not broken:
            B.append(box((x, y - h / 2 - .4, zz), (2.2, .9, 2.2), HULL))
    return B

def rgba(w, h): return np.zeros((h, w, 4), np.uint8)
def fill(a, x, y, w, h, col, al=255): a[y:y + h, x:x + w] = (*col, al)
def faces(a, u, v, w, h, d):
    """slices of one box in the vanilla UV layout"""
    return dict(top=a[v:v+d, u+d:u+d+w], bottom=a[v:v+d, u+d+w:u+d+2*w], left=a[v+d:v+d+h, u:u+d],
                front=a[v+d:v+d+h, u+d:u+d+w], right=a[v+d:v+d+h, u+d+w:u+2*d+w], back=a[v+d:v+d+h, u+2*d+w:u+2*d+2*w])

def new_fire():
    """a slug of spent fuel rod, still burning"""
    key = {"k": BLACK, "d": DARK, "h": HULL, "m": MID, "b": BRASS, "e": EMBER, "a": AMB, "w": HOT, "r": RUST}
    rows = ["................", "................", "......e.........", "....ee..e.......", "...e.kkkk.......",
            "....kmmbbk......", "..e.khmmmbk.....", "...kkdhhmmkk....", "...keadhhdkk....", "....kwaedkkk....",
            "...ekawwaek.....", "....ekawae..e...", ".....eeee.......", "..e......e......", "................", "................"]
    a = rgba(16, 16)
    for y, r in enumerate(rows):
        for x, c in enumerate(r):
            if c != ".": a[y, x] = (*key[c], 255)
    return a

def new_wind():
    a = rgba(64, 32)
    core = faces(a, 0, 0, 4, 4, 4)                       # fan hub
    for f in core.values():
        f[:] = (*HULL, 255); f[1:3, 1:3] = (*DARK, 255)
    core["front"][1:3, 1:3] = (*CYAN, 255); core["back"][1:3, 1:3] = (*BRASS, 255)
    for u, v, w, h, d in ((15, 20, 8, 2, 8), (0, 9, 6, 4, 6)):   # swirl layers: broken blade arcs
        for name, f in faces(a, u, v, w, h, d).items():
            H_, W_ = f.shape[:2]
            if name in ("top", "bottom"):
                f[0, :W_ * 2 // 3] = (*LIGHT, 255); f[-1, W_ // 3:] = (*LIGHT, 255)
                f[1:H_ // 2 + 1, 0] = (*MID, 255); f[H_ // 2:-1, -1] = (*MID, 255)
            else:
                f[0, :W_ // 2] = (*LIGHT, 255); f[-1, -W_ // 3:] = (*MID, 255)
    return a

def new_spark():
    """a freight tag that homes in on whoever took something"""
    a = rgba(64, 32)
    for u, v, w, h, d in ((0, 0, 8, 8, 2), (0, 10, 2, 8, 8), (20, 0, 8, 2, 8)):
        for f in faces(a, u, v, w, h, d).values():
            H_, W_ = f.shape[:2]
            f[:] = (*MID, 255)
            f[0, :] = f[-1, :] = (*LIGHT, 255); f[:, 0] = f[:, -1] = (*LIGHT, 255)
            if H_ == 8 and W_ == 8:                      # only the corners show between the crossed plates
                f[1:3, 1:3] = f[5:7, 5:7] = (*CYAN, 255); f[1:3, 5:7] = f[5:7, 1:3] = (*BRASS, 255)
    return a


# ---------------------------------------------------------------- model export
# Boxes are drawn in "studio" space (pixels, y up, front +z). A jem part wants them in Minecraft's model space
# (y down, front -z), relative to the pivot of the vanilla part it replaces. `cy` is the model-space y of the
# studio origin.
FLIP = np.diag([1.0, -1.0, -1.0])

def to_model(p, cy):
    return np.array([p[0], cy - p[1], -p[2]], float)

def euler_zyx(rot):
    """studio rotation -> the degrees a ModelPart takes (applied Z, then Y, then X)"""
    m = FLIP @ rmat(*rot) @ FLIP
    y = math.asin(max(-1, min(1, -m[2, 0])))
    return [round(math.degrees(a), 3) for a in (math.atan2(m[2, 1], m[2, 2]), y, math.atan2(m[1, 0], m[0, 0]))]

class Model:
    """one .jem file and the atlas its faces are packed into"""
    W = 256
    FACE = dict(front="uvNorth", back="uvSouth", left="uvWest", right="uvEast", top="uvDown", bottom="uvUp")

    def __init__(self):
        self.parts, self.faces = {}, []

    def part(self, name):
        return self.parts.setdefault(name, dict(part=name, id=name, boxes=[], submodels=[]))

    def box(self, coords, tex_by_face):
        b = dict(coordinates=[round(float(v), 3) for v in coords])
        for f, a in tex_by_face.items():
            self.faces.append((a, b, self.FACE[f]))
        return b

    def add(self, name, boxes, pivot=(0, 0, 0), cy=0.0):
        """studio boxes onto vanilla part `name`, whose model-space pivot is `pivot`"""
        p = self.part(name)
        for s in boxes:
            c = to_model(s["c"], cy) - pivot
            w, h, d = s["s"]
            if any(s["rot"]):
                p["submodels"].append(dict(id=f"r{len(p['submodels'])}", translate=[round(float(v), 3) for v in c],
                                           rotate=euler_zyx(s["rot"]), boxes=[self.box((-w/2, -h/2, -d/2, w, h, d), s["t"])]))
            else:
                p["boxes"].append(self.box((c[0]-w/2, c[1]-h/2, c[2]-d/2, w, h, d), s["t"]))

    def local(self, name, coords, col, deco=None):
        """a box given straight in the part's own model space: (x, y, z, w, h, d)"""
        t = box((0, 0, 0), coords[3:], col, deco)["t"]
        self.part(name)["boxes"].append(self.box(coords, t))

    def atlas(self):
        order = sorted(range(len(self.faces)), key=lambda i: -self.faces[i][0].shape[0])
        x = y = row = 0
        spots = {}
        for i in order:
            h, w = self.faces[i][0].shape[:2]
            if x + w > self.W:
                x, y, row = 0, y + row, 0
            spots[i] = (x, y)
            x, row = x + w, max(row, h)
        height = 64
        while height < y + row:
            height *= 2
        img = np.zeros((height, self.W, 4), np.uint8)
        for i, (x, y) in spots.items():
            a, b, key = self.faces[i]
            h, w = a.shape[:2]
            img[y:y+h, x:x+w] = a
            b[key] = [x, y, x+w, y+h]
        return img

def save(path, a):
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(a).save(path)

def glow_layer(a):
    """the lit pixels only, for the emissive layer"""
    lit = np.zeros(a.shape[:2], bool)
    for g in GLOW:
        lit |= (a[..., :3] == g).all(-1)
    out = np.where((lit & (a[..., 3] > 0))[..., None], a, 0).astype(np.uint8)
    return out if lit.any() else None

def spec_map(a):
    """labPBR _s map, read by Illuminate: red = smoothness, green = reflectance, alpha = glow (255 = none)"""
    out = np.zeros(a.shape, np.uint8)
    out[:] = (190, 70, 0, 255)                                  # hull: worn metal that catches the sky
    for colour, smooth, f0 in ((BRASS, 205, 255), (RUST, 40, 8), (RUST2, 40, 8), (BLACK, 120, 12)):
        out[(a[..., :3] == colour).all(-1)] = (smooth, f0, 0, 255)
    for g in GLOW:
        out[(a[..., :3] == g).all(-1)] = (100, 10, 0, 220)
    out[a[..., 3] == 0] = (0, 0, 0, 255)
    return out

def write_tex(rel, a):
    g = glow_layer(a)
    for suffix, img in (("", a), ("_e", g)):
        if img is not None:
            save(MC / f"{rel}{suffix}.png", img)
            save(MC / f"{rel}{suffix}_s.png", spec_map(img))

def write_jem(name, model, texture=None, also=()):
    """texture: a path under textures/ to own; None = the atlas goes over the vanilla textures listed in `also`"""
    img = model.atlas()
    jem = dict(textureSize=[model.W, img.shape[0]], models=list(model.parts.values()))
    if texture:
        write_tex(f"textures/{texture}", img)
        jem["texture"] = f"textures/{texture}.png"
    for rel in also:
        write_tex(f"textures/{rel}", img)
    p = MC / "optifine" / "cem" / f"{name}.jem"
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(jem, separators=(",", ":")))
    return img

# ---------------------------------------------------------------- blaze
def blaze():
    m = Model()
    boxes = new_blaze()
    head, i = boxes[:8], 8                      # core, shell plates and mast; the rods follow
    m.add("head", head)
    for ring, k, p in rods():
        broken = (ring, k) == (1, 3)
        n = 2 if broken else 3
        group, i = boxes[i:i+n], i + n
        name = f"stick{ring*4 + k + 1}"
        centre = np.array((p[0], p[1] + (2 if broken else 0), p[2]))
        for s in group:
            d = s["c"] - centre
            w, h, dd = s["s"]
            c = np.array((1, 4 - (2 if broken else 0), 1)) + (d[0], -d[1], -d[2])   # vanilla rod is (0,0,0)+(2,8,2)
            m.part(name)["boxes"].append(m.box((c[0]-w/2, c[1]-h/2, c[2]-dd/2, w, h, dd), s["t"]))
    assert i == len(boxes)
    write_jem("blaze", m, texture="entity/elysium/blaze")
    save(MC / "textures/entity/blaze/blaze.png", reskin_sheet())        # seen only without Entity Model Features

# ---------------------------------------------------------------- guardians
SPIKE_ROT = ((1.75, 0, 0), (.25, 0, 0), (0, 0, .25), (0, 0, 1.75), (.5, .25, 0), (.5, 1.75, 0),
             (.5, 1.25, 0), (.5, .75, 0), (1.25, 0, 0), (.75, 0, 0), (0, 0, .75), (0, 0, 1.25))

def antennae(m, lengths, tip):
    """vanilla's twelve spines keep their motion: each is a stalk with a tip, the outward end is local -y"""
    for i in range(12):
        n = lengths[i]
        m.local(f"spine{i+1}", (-.6, 3.3 - n, -.6, 1.2, n, 1.2), HULL)
        m.local(f"spine{i+1}", (-tip/2, 3.3 - n - tip/2, -tip/2, tip, tip, tip), RUST2)

def tail(m, fin, fin_col):
    """boxes are given in the body's space; each tail part hangs off the one before it, so take its pivot away"""
    piv = dict(tail1=(0, 0, 0), tail2=(-1.5, .5, 14), tail3=(-1, 1, 20))
    def at(name, x, y, z, w, h, d, col, deco=None):
        px, py, pz = piv[name]
        m.local(name, (x - px, y - py, z - pz, w, h, d), col, deco)
    at("tail1", -3, 13, 6, 6, 6, 8, HULL, lambda f, a: f != "back" and paint(a, a.shape[1] - 2, 0, 1, a.shape[0], MID))
    at("tail2", -2, 14, 14, 4, 4, 6, DARK)
    at("tail3", -1.5, 14.5, 20, 3, 3, 3, HULL)
    at("tail3", -.5, 16 - fin/2, 23, 1, fin, 3, fin_col)
    at("tail3", -3.5, 15.5, 23, 7, 1, 2, BRASS)

def inspector_hull(f, a):
    if f == "front":
        paint(a, 2, 2, 8, 8, BRASS); paint(a, 3, 3, 6, 6, BLACK); paint(a, 4, 4, 4, 4, TEAL)
    elif f in ("left", "right"):
        paint(a, 0, 8, 12, 1, DARK); paint(a, 3, 3, 4, 3, DARK); mark(a, [(9, 9), (9, 10), (9, 11), (10, 11)], RUST)
    else:
        paint(a, 3, 0, 1, 12, DARK)

def warden_hull(f, a):
    if f == "front":
        paint(a, 1, 1, 10, 10, DARK); paint(a, 2, 2, 8, 8, BRASS); paint(a, 3, 3, 6, 6, BLACK)
        paint(a, 4, 4, 4, 4, EMBER); mark(a, [(0, 11), (11, 0), (10, 11), (11, 10)], RUST)
    elif f in ("left", "right"):
        paint(a, 0, 8, 12, 1, HULL); paint(a, 2, 2, 5, 4, HULL); paint(a, 3, 3, 3, 1, BLACK); paint(a, 3, 5, 3, 1, BLACK)
        for x, n in ((8, 6), (9, 3), (1, 2)):
            paint(a, x, 12 - n, 1, n, RUST)
    else:
        paint(a, 3, 0, 1, 12, HULL); mark(a, [(8, 2), (9, 2), (9, 3), (8, 8)], RUST2)

def pupil(m, col):
    # the vanilla eye part, which looks toward its target; its pivot is at z -8.25
    m.local("eye", (-1, 15, 1.9, 2, 2, .6), col)

def guardian():
    m = Model()
    m.add("body", [box((0, 0, 0), (12, 12, 12), MID, inspector_hull)], cy=16)
    antennae(m, (7, 5.5, 7, 6, 5.5, 7, 5, 6.5, 6, 5, 7, 5.5), 1.6)
    tail(m, 9, BRASS)
    pupil(m, CYAN)
    write_jem("guardian", m, texture="entity/elysium/guardian")

def warden():
    m = Model()
    B = [box((0, 0, 0), (12, 12, 12), CONC2, warden_hull)]
    for y in (6.5, -6.5):
        B.append(box((0, y, 5), (13.5, 1.6, 2.4), HULL))
    for x in (-6.5, 6.5):
        B.append(box((x, 0, 5), (1.6, 11.4, 2.4), HULL))
    for x in (-5.8, 5.8):
        B.append(box((x, 6.8, 7), (1.6, 1.6, 2), DARK, lambda f, a: f == "front" and paint(a, 0, 0, 2, 2, AMB)))
    B.append(box((0, 8, -1), (1.4, 4, 1.4), DARK))
    B.append(box((0, 10.4, -1), (8, .9, 8), MID, lambda f, a: f == "top" and (paint(a, 1, 1, 6, 6, HULL), paint(a, 3, 3, 2, 2, BRASS)), rot=(.45, 0, 0)))
    m.add("body", B, cy=16)
    antennae(m, (6, 6, 7, 7, 6.5, 6.5, 6.5, 6.5, 7, 6, 7, 7), 2)
    tail(m, 12, RUST)
    pupil(m, HOT)
    write_jem("elder_guardian", m, texture="entity/elysium/guardian_elder")

# ---------------------------------------------------------------- shulker
def locker():
    def shell(f, a):
        h, w = a.shape[:2]
        if f in ("front", "left", "right", "back"):
            paint(a, 0, h - 2, w, 2, DARK)
            for x in (1, 2, 3, 7, 8):
                mark(a, [(x, h - 2), (x + 1, h - 1)], BRASS)
            paint(a, 2, 2, 5, 2, CONC); mark(a, [(3, 3), (4, 3), (5, 2)], DARK)
        if f == "top":
            paint(a, 3, 3, 10, 10, HULL); paint(a, 6, 6, 4, 4, DARK); mark(a, [(12, 1), (13, 1), (13, 2), (14, 2)], RUST)
    def lens(f, a):
        if f in ("front", "back"):
            paint(a, 1, 1, 4, 3, BLACK); paint(a, 2, 2, 2, 1, CYAN)
    m = Model()
    m.local("base", (-8, -8, -8, 16, 8, 16), MID, shell)
    m.local("lid", (-8, -16, -8, 16, 12, 16), MID, shell)
    m.local("lid", (-5, -17, -5, 10, 1, 10), HULL)
    m.local("head", (-3, 0, -3, 6, 6, 6), HULL, lens)
    write_jem("shulker", m, texture="entity/elysium/shulker")

# ---------------------------------------------------------------- breeze
def duct_fan():
    def hood(f, a):
        if f == "front":
            paint(a, 1, 2, 8, 4, BLACK)
        if f in ("left", "right"):
            paint(a, 2, 2, 5, 1, BLACK); paint(a, 2, 4, 5, 1, BLACK)
        mark(a, [(0, 0), (1, 0)], RUST)
    m = Model()
    m.add("head", [box((0, 8, 0), (10, 8, 9), CONC2, hood), box((0, 12.6, 0), (12, 1.5, 11), HULL)], pivot=(0, 4, 0), cy=8)
    B = [box((0, -3, 0), (2, 14, 2), DARK)]
    for y, r, n, a0 in ((1, 9, 3, .3), (-4, 7, 3, 1.3), (-8.5, 4.5, 3, .1)):
        for i in range(n):
            a = a0 + i * 2 * np.pi / n
            B.append(box((np.cos(a) * r * .55, y, np.sin(a) * r * .55), (r, .9, 3), MID if y > -8 else BRASS, rot=(.3, -a, 0)))
    m.add("rods", B, pivot=(0, 8, 0), cy=8)
    write_jem("breeze", m, texture="entity/elysium/breeze")
    eyes = Model()
    for x in (-3, 1):
        eyes.local("eyes", (x, -5, -4.6, 2, 1, .2), CYAN)
    write_jem("breeze_eyes", eyes, texture="entity/elysium/breeze_eyes")

# ---------------------------------------------------------------- ghast
def tanker(shooting):
    def skin(f, a):
        h, w = a.shape[:2]
        if f == "front":
            for x in (3, 10):                                   # shutters: shut, or open and lit
                paint(a, x, 5, 3, 3, BLACK); paint(a, x, 6, 3, 1, AMB if shooting else HULL)
            paint(a, 6, 10, 4, 4, BLACK); paint(a, 7, 11, 2, 2, EMBER)
            if shooting:
                paint(a, 5, 9, 6, 6, BLACK); paint(a, 6, 10, 4, 4, EMBER); paint(a, 7, 11, 2, 2, HOT)
        if f in ("front", "left", "right", "back"):
            paint(a, 0, 2, w, 1, CONC2)
            for x, n in ((1, 6), (2, 3), (13, 8)):
                paint(a, x, 3, 1, n, RUST)
        if f == "top":
            paint(a, 4, 4, 8, 8, CONC2); paint(a, 6, 6, 4, 4, DARK)
    m = Model()
    m.local("body", (-8, -8, -8, 16, 16, 16), CONC, skin)
    for x in (-5, 5):
        m.local("body", (x - .75, -8.3, -8.3, 1.5, 16.6, 16.6), HULL)
    m.local("body", (-2, -11, -2, 4, 3, 4), BRASS)
    for i, n in enumerate((12, 9, 14, 8, 13, 10, 14, 10, 9)):
        m.local(f"tentacle{i+1}", (-.6, 0, -.6, 1.2, n, 1.2), DARK)
        if i % 2 == 0:
            m.local(f"tentacle{i+1}", (-1.1, n, -1.1, 2.2, 1.6, 2.2), BRASS if i % 4 == 0 else RUST2)
    return m

def ghast():
    global rng
    state = rng.bit_generator.state
    write_jem("ghast", tanker(False), also=("entity/ghast/ghast",))
    rng.bit_generator.state = state                              # same wear, so only the face changes
    img = tanker(True).atlas()
    write_tex("textures/entity/ghast/ghast_shooting", img)

# ---------------------------------------------------------------- rot warden
# The computer's custodian, taken by the rot: a heavy service frame with sculk growing out of it. Vanilla's warden in
# all it does. Its own glow layers are redrawn on this model's atlas, so the heart still beats faster with its anger and
# the spots still pulse. Four bodies, drawn from seeds, so no two wardens in a row look alike.
PLATE, FRAME, PISTON = (48, 52, 60), (32, 34, 41), (104, 108, 112)
VERD, VERD2 = (66, 118, 100), (50, 92, 82)
ROT, ROT2, ROT3 = (10, 40, 50), (16, 58, 68), (30, 84, 90)
EYE, SPOT1, SPOT2, HEART = (150, 240, 222), (62, 204, 196), (72, 186, 208), (92, 242, 224)
ROT_VARIANTS = 4

def rot_warden(seed):
    """one variant's parts, boxes given in each vanilla part's own space (y down, front -z)"""
    r = np.random.default_rng(seed)
    out = []                                                  # (part, coords, colour, deco)
    def add(part, x, y, z, w, h, d, col, deco=None):
        out.append((part, (x, y, z, w, h, d), col, deco))

    def bolts(f, a):
        h, w = a.shape[:2]
        if h >= 4 and w >= 4:
            mark(a, [(1, 1), (w - 2, 1), (1, h - 2), (w - 2, h - 2)], PISTON)
    def worn(f, a):
        h, w = a.shape[:2]
        bolts(f, a)
        for _ in range(int(r.integers(0, 3))):
            if w > 2 and h > 3:
                x, n = int(r.integers(0, w)), int(r.integers(2, h))
                paint(a, x, h - n, 1, n, RUST2 if r.random() < .6 else VERD2)
    def creep(f, a):
        """rot spreading over a plate from one edge"""
        worn(f, a)
        h, w = a.shape[:2]
        for x in range(w):
            n = int(r.integers(0, max(h // 2, 1) + 1))
            if n:
                paint(a, x, 0 if f != "top" else h - n, 1, n, ROT if x % 3 else ROT2)

    def growth(part, x, y, z, size, layer):
        """a clump of bulbs, the larger ones each with one eye looking out"""
        for i in range(int(r.integers(4, 8))):
            s = size * (1 - .09 * i) * r.uniform(.75, 1.1)
            s = max(2, round(s))
            dx, dy, dz = r.uniform(-size * .8, size * .8), r.uniform(-size * .7, size * .7), r.uniform(-size * .6, size * .6)
            col = (ROT, ROT2, ROT)[i % 3]
            face = ("front", "back", "left", "right", "top")[int(r.integers(0, 5))] if i else "front"
            eye = layer if s >= 3 else None
            def skin(f, a, face=face, eye=eye):
                h, w = a.shape[:2]
                mark(a, [(int(r.integers(0, w)), int(r.integers(0, h))) for _ in range(max(1, w * h // 6))], ROT3)
                if eye and f == face:
                    k = 2 if w >= 4 and h >= 4 else 1
                    ex, ey = int(r.integers(0, w - k + 1)), int(r.integers(0, h - k + 1))
                    paint(a, ex - 1, ey - 1, k + 2, k + 2, BLACK)
                    paint(a, ex, ey, k, k, eye)
            add(part, round(x + dx - s / 2), round(y + dy - s / 2), round(z + dz - s / 2), s, s, s, col, skin)

    # ---- body: a yoke, an armoured back, a spine, and an open chest where the heart sits
    def chest(f, a):
        if f == "front":
            a[..., :3] = BLACK
            h, w = a.shape[:2]
            for x in range(1, w, 3):
                paint(a, x, 0, 1, h, ROT)
    add("body", -8, -11, -2, 16, 15, 8, FRAME, chest)
    def heart(f, a):
        h, w = a.shape[:2]
        a[..., :3] = ROT2
        if f == "front":
            paint(a, 1, 1, w - 2, h - 2, HEART); paint(a, 2, 2, w - 4, h - 4, ROT3)
            paint(a, w // 2 - 1, h // 2 - 1, 2, 2, HEART)
    add("body", -3, -8, -3, 6, 7, 1, ROT2, heart)
    add("body", -12, -15, -4, 24, 4, 10, PLATE, creep)                    # shoulder yoke
    add("body", -10, -13, 6, 20, 12, 3, VERD, worn)                       # back plate
    add("body", -7, -1, 6, 14, 5, 2, PLATE, creep)
    for i in range(4):                                                     # spine
        add("body", -2, -13 + 5 * i, 8 + (i < 2), 4, 3, 2, PISTON if i % 2 else FRAME)
    for x in (-9, 7):
        add("body", x, -11, -3, 2, 14, 2, PISTON)
    add("body", -7, 4, -3, 14, 5, 8, PLATE, worn)                          # pelvis
    add("body", -4, 3, -4, 8, 3, 1, VERD2, bolts)
    # ---- ribs: vent doors that swing with vanilla's ribcage
    for part, x0 in (("right_ribcage", -2), ("left_ribcage", -7)):
        inner = x0 + (6 if part == "right_ribcage" else 0)
        add(part, inner + (0 if part == "right_ribcage" else 1), -9, -1, 2, 17, 1, PLATE, bolts)
        gone = int(r.integers(0, 4)) if r.random() < .6 else -1
        for i in range(4):
            if i != gone:
                n = 7 - int(r.integers(0, 2))
                add(part, x0 + (0 if part == "right_ribcage" else 2), -9 + 4 * i, -1, n, 2, 1, VERD if i % 2 else PLATE)
    # ---- head: a blind sensor hood with a grille for a jaw
    split = int(r.integers(5, 10))
    def hood(f, a):
        worn(f, a)
        h, w = a.shape[:2]
        if f == "front":
            paint(a, 1, 2, w - 2, 4, BLACK)
            for x in range(split, w - 1):
                paint(a, x, 3 + (x % 2), 1, 1, ROT3)
            paint(a, 2, 3, 2, 2, AMB if r.random() < .5 else BLACK)
            paint(a, 0, 7, w, 1, FRAME)
    add("head", -7, -13, -6, 14, 8, 10, PLATE, hood)
    add("head", -8, -15, -5, 16, 2, 9, VERD, creep)
    def grille(f, a):
        if f == "front":
            h, w = a.shape[:2]
            for x in range(1, w - 1, 2):
                paint(a, x, 0, 1, h, BLACK)
    add("head", -5, -5, -5, 10, 5, 7, FRAME, grille)
    for x in (-9, 7):
        add("head", x, -12, -2, 2, 5, 5, PISTON, bolts)
    # ---- tendrils: two feelers that listen, ribbed aerials on stalks; vanilla shakes and lights them
    def aerial(f, a):
        h, w = a.shape[:2]
        if f in ("front", "back"):
            paint(a, 0, 0, w, 1, ROT3)
    for part, sign in (("right_tendril", -1), ("left_tendril", 1)):
        reach = int(r.integers(9, 13))
        add(part, min(0, sign * reach), -1, -.5, reach, 2, 1, FRAME)
        x = sign * reach - 1
        tall = int(r.integers(10, 16))
        add(part, x, -tall + 1, -.5, 2, tall, 1, PISTON)
        for i in range(int(r.integers(2, 5))):
            n = 7 - i
            add(part, x + 1 - n / 2, -tall + 2 + 3 * i, -.5, n, 1, 1, SPOT2 if i == 0 else VERD, aerial)
    # ---- arms: one still a piston and clamp, one swollen with rot
    sick = ("right_arm", "left_arm")[int(r.integers(0, 2))]
    for part, sign in (("right_arm", -1), ("left_arm", 1)):
        add(part, -4, -2, -4, 8, 8, 8, PLATE, creep)
        add(part, -2, 6, -2, 4, 8, 4, PISTON, lambda f, a: f not in ("top", "bottom") and paint(a, 0, 3, a.shape[1], 1, FRAME))
        add(part, -4, 13, -4, 8, 11, 8, VERD if part != sick else FRAME, worn if part != sick else creep)
        add(part, -5, 15, -3, 1, 7, 6, PLATE, bolts) if sign < 0 else add(part, 4, 15, -3, 1, 7, 6, PLATE, bolts)
        if part == sick:
            growth(part, sign * 2, 19, 0, 6, EYE)
            growth(part, sign * 1, 26, -1, 4, SPOT1)
        else:
            add(part, -5, 24, -4, 10, 3, 8, PLATE, bolts)
            for x in (-5, -1, 3):
                add(part, x, 27, -4, 2, 3, 3, PISTON)
    # ---- legs: pistons in shin guards
    for part in ("right_leg", "left_leg"):
        add(part, -2, -1, -2, 4, 6, 4, PISTON)
        add(part, -3, 4, -3, 6, 9, 6, PLATE, creep if r.random() < .5 else worn)
        add(part, -3, 3, -4, 6, 4, 1, VERD2, bolts)
    # ---- the rot: where it took hold differs with every body
    spots = [("body", -10, -15, 1), ("body", 10, -15, 2), ("body", -5, -9, 9), ("body", 5, -3, 9), ("body", 6, 4, 2),
             ("head", -6, -15, 0), ("head", 6, -12, -3), ("left_leg", 1, 3, -2), ("right_leg", -1, 5, 2)]
    for i, k in enumerate(r.permutation(len(spots))[:5]):
        part, x, y, z = spots[k]
        layer = (SPOT1, SPOT2, EYE)[i % 3] if part != "body" else (SPOT1, SPOT2)[i % 2]
        growth(part, x, y, z, 5 if i < 2 else 3.5, layer)
    return out

def warden_rot():
    m = Model()
    bodies = []
    for v in range(ROT_VARIANTS):
        m.parts = {}
        for part, coords, col, deco in rot_warden(41 + v):
            m.local(part, coords, col, deco)
        bodies.append(m.parts)
    img = m.atlas()                                           # one atlas for all four, so one set of glow layers
    def only(*colours):
        keep = np.zeros(img.shape[:2], bool)
        for c in colours:
            keep |= (img[..., :3] == c).all(-1)
        return np.where((keep & (img[..., 3] > 0))[..., None], img, 0).astype(np.uint8)
    base = img.copy()                                         # unlit, the eyes are dull
    for c in (EYE, SPOT1, SPOT2, HEART):
        base[(img[..., :3] == c).all(-1), :3] = np.array(c) * 45 // 100
    spec = spec_map(base)
    for c in (ROT, ROT2, ROT3):
        spec[(base[..., :3] == c).all(-1)] = (120, 12, 0, 255)
    where = MC / "textures/entity/warden"
    save(where / "warden.png", base)
    save(where / "warden_s.png", spec)
    save(where / "warden_bioluminescent_layer.png", only(EYE))
    save(where / "warden_pulsating_spots_1.png", only(SPOT1))
    save(where / "warden_pulsating_spots_2.png", only(SPOT2))
    save(where / "warden_heart.png", only(HEART))
    cem = MC / "optifine/cem"
    for v, parts in enumerate(bodies):
        jem = dict(textureSize=[m.W, img.shape[0]], models=list(parts.values()))
        (cem / f"warden{v + 1 if v else ''}.jem").write_text(json.dumps(jem, separators=(",", ":")))
    (cem / "warden.properties").write_text("models.1=" + " ".join(str(v + 1) for v in range(ROT_VARIANTS)) + "\n")

# ---------------------------------------------------------------- projectiles
def projectiles():
    write_tex("textures/entity/projectiles/wind_charge", new_wind())
    # The bullet goes through a model file because Matcha's resource pack replaces spark.png.
    write_tex("textures/entity/elysium/spark", new_spark())
    bullet = dict(textureSize=[64, 32], texture="textures/entity/elysium/spark.png", models=[dict(
        part="bullet", id="bullet", boxes=[dict(coordinates=c, textureOffset=t) for c, t in
        (([-4, -4, -1, 8, 8, 2], [0, 0]), ([-1, -4, -4, 2, 8, 8], [0, 10]), ([-4, -1, -4, 8, 2, 8], [20, 0]))])])
    (MC / "optifine/cem/shulker_bullet.jem").write_text(json.dumps(bullet, separators=(",", ":")))
    # Flying and dropped fire charges get the fuel slug; the inventory and hand keep vanilla's icon.
    save(MC / "textures/item/elysium_fire_slug.png", new_fire())
    for rel, data in (
        ("models/item/elysium_fire_slug", {"parent": "minecraft:item/generated", "textures": {"layer0": "minecraft:item/elysium_fire_slug"}}),
        ("items/fire_charge", {"model": {"type": "minecraft:select", "property": "minecraft:display_context",
            "cases": [{"when": "ground", "model": {"type": "minecraft:model", "model": "minecraft:item/elysium_fire_slug"}}],
            "fallback": {"type": "minecraft:model", "model": "minecraft:item/fire_charge"}}})):
        p = MC / f"{rel}.json"
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(data, indent=1) + "\n")

def main():
    shutil.rmtree(OUT, ignore_errors=True)
    OUT.mkdir(parents=True)
    (OUT / "pack.mcmeta").write_text(json.dumps({"pack": {"description": "Elysium: old machines", "min_format": 88, "max_format": [88, 99]}}, indent=1) + "\n")
    (MC / "optifine").mkdir(parents=True)
    (MC / "optifine/emissive.properties").write_text("suffix.emissive=_e\n")
    for make in (blaze, guardian, warden, locker, duct_fan, ghast, projectiles, warden_rot):
        make()
    print(f"{sum(1 for p in OUT.rglob('*') if p.is_file())} files in {OUT}")

if __name__ == "__main__":
    main()
