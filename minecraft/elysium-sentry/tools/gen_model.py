#!/usr/bin/env python3
"""Gun drone: model, textures and a preview picture, all from this file.

    python3 tools/gen_model.py                 # write model json + textures into src/main/resources
    python3 tools/gen_model.py --preview FILE  # also draw several drones side by side

Look: a weathered white ball with a dark cross-shaped faceplate, one orange eye, a stencilled number, a pair of
barrels on a swivel pod each side and thrusters behind (after the drones in the film Oblivion; own geometry).
Design space: pixels, x right, y up, z forward, origin at the middle of the hitbox. Needs numpy and Pillow.
The Java renderer reads the json, so changing a shape here needs no Java change (part names drive animation).
"""
import json, sys
from pathlib import Path
import numpy as np
from PIL import Image

HERE = Path(__file__).resolve().parents[1]
ASSETS = HERE / "src/main/resources/assets/elysium_sentry"
TEX_W = 256
WEARS = 8                                  # paint sheets: each has its own number, dirt, damage and markings

WHITE, SEAM, GRIME = (186, 186, 178), (118, 118, 114), (128, 116, 96)
DARK, BLACK, STEEL = (44, 45, 50), (20, 20, 23), (92, 94, 98)
RUST, RED, YELLOW = (130, 80, 50), (168, 52, 40), (196, 166, 62)
EYE, HOT, JET = (255, 138, 36), (255, 226, 160), (255, 120, 50)
STENCIL = (206, 206, 196)
GLOW = (EYE, HOT, JET)
# the hairline of a laser. Plain game: nearly white, inside the red glow Laser.java draws. Under Illuminate: red with
# blue in it, because Illuminate lights it warm, which pushes plain red to orange
LASERS = dict(core=(255, 128, 138, 255), red=(255, 0, 62, 255))
DIGITS = ["111101101101111", "010110010010111", "111001111100111", "111001011001111", "101101111001001",
          "111100111001111", "111100111101111", "111001001010010", "111101111101111", "111101111001111"]


def B(x, y, z, w, h, d, paint):
    """a box by its centre and integer size"""
    return dict(c=(x, y, z), s=(w, h, d), paint=paint)

def P(name, boxes, pivot=(0, 0, 0), optional=False):
    return dict(name=name, pivot=pivot, boxes=boxes, optional=optional)


# ---------------------------------------------------------------- painters: colour texels by where they are in 3D
def fill(a, col, rng, grain=4):
    a[..., :3] = np.clip(np.array(col) + rng.choice([-grain, 0, 0, 0, grain], size=a.shape[:2])[..., None], 0, 255)
    a[..., 3] = 255

def shell(a, p, face, rng, look):
    x, y, z = p[..., 0], p[..., 1], p[..., 2]
    fill(a, WHITE, rng)
    a[(np.abs(y - 5) < .6) | (np.abs(z + 3) < .6), :3] = SEAM                 # panel seams
    band = (np.abs(y) < 3) & (np.abs(x) > 5)
    a[band, :3] = DARK                                                        # black waist on both flanks
    dirt = np.clip((-y - 2) / 9, 0, 1) * (~band)                               # dirt collects underneath, softly
    a[..., :3] = (a[..., :3] + dirt[..., None] * .75 * (np.array(GRIME) - a[..., :3].astype(float))).astype(np.uint8)
    for sx, sz, top in look["streaks"]:                                       # rust running down from a seam
        a[(np.abs(x - sx) < 1) & (np.abs(z - sz) < 1) & (y < top) & (y > top - 6), :3] = RUST
    for c, r in look["holes"]:                                                # panels torn off: dark insides
        d = np.linalg.norm(p - c, axis=-1)
        a[d < r, :3] = BLACK
        a[(d < r) & (np.floor(y) % 3 == 0), :3] = STEEL
        a[(d >= r) & (d < r + 1), :3] = SEAM
    m = look["mark"]                                                          # a warning label on one flank
    lab = (x * m > 7) & (y > 3) & (y < 6) & (z > -6) & (z < 1)
    a[lab, :3] = YELLOW if look["yellow"] else RED

def plate(a, p, face, rng, look):
    fill(a, DARK, rng, 3)
    if face == "front":
        h, w = a.shape[:2]
        if w == 12:                                                           # the centre: stencilled number
            for n, ch in enumerate(look["number"]):
                for i, bit in enumerate(DIGITS[int(ch)]):
                    if bit == "1" and rng.random() > look["flaking"]:
                        a[3 + i // 3, 1 - n * 0 + n * 4 + i % 3, :3] = STENCIL
            a[h - 3:h - 1, 2:4, :3] = BLACK
        a[0, :, :3] = STEEL

def lens(a, p, face, rng, look):
    fill(a, BLACK, rng, 2)
    if face == "front":
        a[0, :, :3] = a[-1, :, :3] = a[:, 0, :3] = a[:, -1, :3] = STEEL
        a[1:-1, 1:-1, :3] = EYE
        a[2, 2, :3] = HOT

def sensor(a, p, face, rng, look):
    fill(a, DARK, rng, 2)
    if face == "front":
        a[0::2, 0::2, :3] = STEEL

def steel(a, p, face, rng, look):
    fill(a, STEEL if face == "top" else DARK, rng, 5)
    a[rng.random(a.shape[:2]) < .03, :3] = RUST

def barrel(a, p, face, rng, look):
    fill(a, DARK, rng, 4)
    a[(np.floor(p[..., 2]) % 4 == 0) & (p[..., 2] > 6), :3] = BLACK           # cooling slots
    if face == "front":
        a[..., :3] = BLACK

def shroud(a, p, face, rng, look):
    fill(a, WHITE, rng)
    a[p[..., 1] < -3, :3] = GRIME
    a[np.abs(p[..., 2] - 1) < .6, :3] = SEAM

def nozzle(a, p, face, rng, look):
    fill(a, STEEL, rng, 5)
    if face == "back":
        a[1:-1, 1:-1, :3] = BLACK
        a[2:-2, 2:-2, :3] = JET
        a[a.shape[0] // 2, a.shape[1] // 2, :3] = HOT

def pin(a, p, face, rng, look):
    fill(a, STEEL, rng, 3)


# ---------------------------------------------------------------- the drone
def ball(radius=10, cell=2):
    """a sphere cut into as few boxes as possible, none overlapping"""
    n = 2 * radius // cell
    mid = (np.arange(n) + .5) * cell - radius
    X, Y, Z = np.meshgrid(mid, mid, mid, indexing="ij")
    left = X**2 + Y**2 + Z**2 <= (radius + .3) ** 2
    boxes = []
    while left.any():
        i, j, k = (int(v) for v in np.argwhere(left)[0])
        size = [1, 1, 1]
        for axis in (0, 2, 1):
            while True:
                grown = list(size); grown[axis] += 1
                cut = left[i:i + grown[0], j:j + grown[1], k:k + grown[2]]
                if cut.shape != tuple(grown) or not cut.all():
                    break
                size = grown
        left[i:i + size[0], j:j + size[1], k:k + size[2]] = False
        w, h, d = (s * cell for s in size)
        boxes.append(B(i * cell - radius + w / 2, j * cell - radius + h / 2, k * cell - radius + d / 2, w, h, d, shell))
    return boxes

def gun(side):
    """a pod on a swivel: white yoke, two long barrels one above the other"""
    name = "gun_r" if side > 0 else "gun_l"
    x = 13 * side
    return P(name, [B(11 * side, 0, 0, 2, 4, 4, steel), B(x, 0, 1, 3, 10, 8, shroud),
                    B(x, 4, 8, 3, 2, 8, barrel), B(x, -4, 8, 3, 2, 8, barrel),
                    B(x, 4, 14, 2, 1, 4, barrel), B(x, -4, 14, 2, 1, 4, barrel)], pivot=(11.5 * side, 0, 1))

def drone():
    face = [B(0, 0, 10.5, 12, 11, 1, plate)]
    for sx in (-1, 1):                                                        # the four arms of the cross
        for sy in (-1, 1):
            face += [B(7 * sx, 6 * sy, 9.5, 4, 3, 2, plate), B(9 * sx, 8 * sy, 8.5, 3, 2, 2, plate)]
    return [P("body", ball()), P("face", face),
            P("eye", [B(-6, 5, 11.5, 5, 5, 2, lens)]),
            P("sensor", [B(6, 5, 11, 3, 3, 1, sensor)]),
            gun(1), gun(-1),
            P("jets", [B(-5, 3, -11, 6, 6, 3, nozzle), B(5, 3, -11, 6, 6, 3, nozzle), B(0, -5, -10, 4, 4, 2, nozzle)]),
            P("feeler_r", [B(8, 7, 3, 1, 1, 8, pin), B(8, 7, 7.5, 1, 1, 1, steel)], optional=True),
            P("feeler_l", [B(-8, -7, 3, 1, 1, 8, pin)], optional=True),
            P("mast", [B(2, 12, -3, 1, 5, 1, pin)], optional=True),
            P("can", [B(0, -10.5, 2, 3, 2, 6, shroud), B(0, -10.5, 5.5, 2, 2, 1, sensor)], optional=True),
            P("cable", [B(4, -10, -4, 1, 4, 1, pin), B(4, -12, -3, 1, 1, 2, pin)], optional=True)]


# ---------------------------------------------------------------- textures (vanilla box UV layout)
def face_sizes(w, h, d):
    return dict(top=(d, w, d, 0), bottom=(d + w, w, d, 0), left=(0, d, h, d),
                front=(d, w, h, d), right=(d + w, d, h, d), back=(2 * d + w, w, h, d))

def face_frames(w, h, d):
    """per face of a box of half sizes: top-left corner, texture u edge, v edge, normal"""
    return dict(front=((-w, h, d), (2*w, 0, 0), (0, -2*h, 0), (0, 0, 1)),
                back=((w, h, -d), (-2*w, 0, 0), (0, -2*h, 0), (0, 0, -1)),
                right=((w, h, d), (0, 0, -2*d), (0, -2*h, 0), (1, 0, 0)),
                left=((-w, h, -d), (0, 0, 2*d), (0, -2*h, 0), (-1, 0, 0)),
                top=((-w, h, -d), (2*w, 0, 0), (0, 0, 2*d), (0, 1, 0)),
                bottom=((-w, -h, d), (2*w, 0, 0), (0, 0, -2*d), (0, -1, 0)))

def look_of(wear):
    """everything that differs between two drones' paint"""
    rng = np.random.default_rng(500 + wear)
    def on_shell():
        v = rng.standard_normal(3); v[2] = -abs(v[2]) * .7 + .2
        return v / np.linalg.norm(v) * 10
    return dict(number=str(rng.integers(100, 999)), flaking=rng.uniform(0, .18),
                holes=[(on_shell(), rng.uniform(2.5, 4.5)) for _ in range(rng.integers(0, 3))],
                streaks=[(rng.uniform(-9, 9), rng.uniform(-9, 6), rng.choice([5, 0, -3])) for _ in range(rng.integers(2, 7))],
                mark=rng.choice([-1, 1]), yellow=rng.random() < .5)

def unwrap(parts, wear):
    """shelf-pack every box into one sheet; returns the sheet and sets u, v on each box"""
    rng, look = np.random.default_rng(1000 + wear), look_of(wear)
    boxes = [b for p in parts for b in p["boxes"]]
    x = y = shelf = 0
    for b in sorted(boxes, key=lambda b: -(b["s"][1] + b["s"][2])):
        w, h, d = b["s"]
        bw, bh = 2 * (w + d), h + d
        if x + bw > TEX_W:
            x, y, shelf = 0, y + shelf, 0
        b["u"], b["v"] = x, y
        x, shelf = x + bw, max(shelf, bh)
    height = 1
    while height < y + shelf:
        height *= 2
    sheet = np.zeros((height, TEX_W, 4), np.uint8)
    for b in boxes:
        w, h, d = b["s"]
        frames = face_frames(w / 2, h / 2, d / 2)
        for face, (dx, fw, fh, dy) in face_sizes(w, h, d).items():
            o, eu, ev, _ = (np.array(v, float) for v in frames[face])
            i, j = np.meshgrid((np.arange(fw) + .5) / fw, (np.arange(fh) + .5) / fh)
            pos = o + i[..., None] * eu + j[..., None] * ev + np.array(b["c"])
            a = sheet[b["v"] + dy:b["v"] + dy + fh, b["u"] + dx:b["u"] + dx + fw]
            b["paint"](a, pos, face, rng, look)
    return sheet

def glow_of(sheet):
    lit = np.zeros(sheet.shape[:2], bool)
    for g in GLOW:
        lit |= (sheet[..., :3] == g).all(-1)
    return np.where((lit & (sheet[..., 3] > 0))[..., None], sheet, 0).astype(np.uint8)

def specular_of(sheet):
    """LabPBR: red = smoothness, green = 230+ means metal, alpha below 255 = emission strength"""
    s = np.zeros_like(sheet)
    used = sheet[..., 3] > 0
    s[used] = (150, 230, 0, 255)                               # bare worn metal
    bright = used & (sheet[..., :3].astype(int).sum(-1) > 400)
    s[bright] = (175, 12, 0, 255)                              # glossy paint
    s[used & (sheet[..., :3] == BLACK).all(-1)] = (90, 10, 0, 255)
    s[glow_of(sheet)[..., 3] > 0] = (60, 10, 0, 200)
    return s

def export(parts, wears=WEARS):
    ASSETS.joinpath("textures/entity").mkdir(parents=True, exist_ok=True)
    for name, colour in LASERS.items():
        Image.new("RGBA", (32, 16), colour).save(ASSETS / f"textures/entity/laser_{name}.png")
    for i in range(wears):
        sheet = unwrap(parts, i)
        stem = ASSETS / f"textures/entity/drone_{i}"
        Image.fromarray(sheet).save(f"{stem}.png")
        Image.fromarray(specular_of(sheet)).save(f"{stem}_s.png")
        if i == 0:
            Image.fromarray(glow_of(sheet)).save(ASSETS / "textures/entity/drone_glow.png")
    # to Minecraft model space: y down, front is -z, the hitbox middle sits at y 16
    mc = lambda x, y, z: (x, 16 - y, -z)
    out = dict(textureWidth=TEX_W, textureHeight=int(sheet.shape[0]), wears=wears, parts=[])
    for p in parts:
        px, py, pz = mc(*p["pivot"])
        boxes = []
        for b in p["boxes"]:
            cx, cy, cz = mc(*b["c"])
            w, h, d = b["s"]
            boxes.append([cx - w / 2 - px, cy - h / 2 - py, cz - d / 2 - pz, w, h, d, b["u"], b["v"]])
        out["parts"].append(dict(name=p["name"], pivot=[px, py, pz], optional=p["optional"], boxes=boxes))
    ASSETS.joinpath("drone_model.json").write_text(json.dumps(out, separators=(",", ":")))


# ---------------------------------------------------------------- preview renderer (orthographic, z-buffered)
def rmat(rx, ry):
    cx, sx, cy, sy = np.cos(rx), np.sin(rx), np.cos(ry), np.sin(ry)
    return np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])

def render(parts, sheet, size=(360, 260), scale=7.5, yaw=-35, pitch=16, bg=(112, 140, 170)):
    W, H = size[0] * 2, size[1] * 2
    k = scale * 2
    img = np.zeros((H, W, 3), np.uint8); img[:] = bg
    z = np.full((H, W), -1e9)
    cam = rmat(np.radians(pitch), np.radians(yaw))
    for b in (b for p in parts for b in p["boxes"]):
        w, h, d = np.array(b["s"]) / 2
        faces = face_frames(w, h, d)
        sizes = face_sizes(*b["s"])
        R = b.get("rot", np.eye(3))
        for f, (o, eu, ev, n) in faces.items():
            nn = cam @ R @ np.array(n, float)
            if nn[2] <= 1e-6:
                continue
            dx, fw, fh, dy = sizes[f]
            tex = sheet[b["v"] + dy:b["v"] + dy + fh, b["u"] + dx:b["u"] + dx + fw]
            O = cam @ (R @ np.array(o, float) + b["c"]); U = cam @ R @ np.array(eu, float); V = cam @ R @ np.array(ev, float)
            o2 = np.array([W / 2 + O[0] * k, H / 2 - O[1] * k])
            M = np.array([[U[0] * k, V[0] * k], [-U[1] * k, -V[1] * k]])
            if abs(np.linalg.det(M)) < 1e-6:
                continue
            cor = np.array([o2, o2 + M[:, 0], o2 + M[:, 1], o2 + M[:, 0] + M[:, 1]])
            x0, y0 = np.floor(cor.min(0)).astype(int).clip(0)
            x1, y1 = np.minimum(np.ceil(cor.max(0)).astype(int), (W, H))
            if x1 <= x0 or y1 <= y0:
                continue
            gx, gy = np.meshgrid(np.arange(x0, x1) + .5, np.arange(y0, y1) + .5)
            a, c = (np.linalg.inv(M) @ np.stack([(gx - o2[0]).ravel(), (gy - o2[1]).ravel()])).reshape(2, *gx.shape)
            px = tex[(c.clip(0, .999) * fh).astype(int), (a.clip(0, .999) * fw).astype(int)]
            depth = O[2] + a * U[2] + c * V[2]
            sub = z[y0:y1, x0:x1]
            vis = (a >= 0) & (a < 1) & (c >= 0) & (c < 1) & (depth > sub)
            lit = np.zeros(vis.shape, bool)
            for g in GLOW:
                lit |= (px[..., :3] == g).all(-1)
            shade = .62 + .38 * max(nn @ np.array([-.35, .75, .56]), 0)
            col = np.where(lit[..., None], px[..., :3], px[..., :3] * shade).astype(np.uint8)
            img[y0:y1, x0:x1][vis] = col[vis]
            sub[vis] = depth[vis]
    return Image.fromarray(img).resize(size, Image.LANCZOS)

def turned(parts, yaw, pitch):
    """swing the gun pods about their pivots, as the game does"""
    R = rmat(np.radians(pitch), np.radians(yaw))
    out = []
    for p in parts:
        piv = np.array(p["pivot"], float)
        boxes = [dict(b, c=tuple(R @ (np.array(b["c"]) - piv) + piv), rot=R) if p["name"].startswith("gun") else b
                 for b in p["boxes"]]
        out.append(dict(p, boxes=boxes))
    return out

def preview(path):
    path.parent.mkdir(parents=True, exist_ok=True)
    views = [(0, 6, 0, 0), (-35, 14, 0, 0), (40, -16, 22, 28), (-75, 8, -18, -20),
             (20, 18, 0, 0), (145, 16, 0, 0), (-25, -20, 25, -30), (65, 5, 0, 0)]
    out = Image.new("RGB", (420 * 4, 340 * 2))
    for n, (yaw, pitch, gyaw, gpitch) in enumerate(views):
        parts = drone()
        sheet = unwrap(parts, n)
        rng = np.random.default_rng(n * 17 + 3)
        shown = [p for p in parts if not p["optional"] or rng.random() < .5]
        im = render(turned(shown, gyaw, gpitch), sheet, size=(420, 340), scale=9.5, yaw=yaw, pitch=pitch)
        out.paste(im, ((n % 4) * 420, (n // 4) * 340))
    out.save(path)

if __name__ == "__main__":
    export(drone())
    if "--preview" in sys.argv:
        preview(Path(sys.argv[sys.argv.index("--preview") + 1]))
