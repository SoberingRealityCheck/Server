#!/usr/bin/env python3
"""Long views of the mod's own terrain without the game: what Distant Horizons would have to show.

    ../build.sh, then
    python3 longview.py --atlas DIR --at X,Z [--yaw 180] [--eye 6] [--out view.jpg] [--reuse]

Heights come from the built classes (atlas, rivers, run-time landforms, massifs). Not shown: Tectonic noise, cliffs'
rock paint, real trees (stand-ins by biome name), shader light, clouds. Use it to compare shapes, not looks.
Yaw is Minecraft's (180 north, -90 east). Without --yaw it draws north, east, south, west.
"""
import argparse, glob, os, struct, subprocess, tempfile
import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as ndi

HERE = os.path.dirname(os.path.abspath(__file__))
WORK = os.path.join(HERE, "..", ".build")


def dump(a, x, z, out):
    java = os.path.join(os.environ.get("JAVA_HOME", ""), "bin", "java") if os.environ.get("JAVA_HOME") else "java"
    jars = [WORK + "/classes", os.environ.get("MC_CLIENT_JAR", WORK + "/mc-merged.jar"), WORK + "/loader.jar", WORK + "/mixin.jar",
            WORK + "/mc/META-INF/versions/26.2/server-26.2.jar"]
    jars += glob.glob(WORK + "/fapi/**/*.jar", recursive=True) + glob.glob(WORK + "/mc/META-INF/libraries/**/*.jar", recursive=True)
    classes = WORK + "/longview"
    cp = ":".join(jars)
    subprocess.run([java + "c", "--release", "25", "-proc:none", "-nowarn", "-d", classes, "-cp", cp, HERE + "/LongView.java"], check=True)
    subprocess.run([java, "-cp", classes + ":" + cp, "dev.elysium.atlas.LongView", a.atlas, str(x), str(z), str(a.radius), str(a.step), str(a.seed), out],
                   check=True, stdout=subprocess.DEVNULL)


def load(path):
    b = open(path, "rb").read()
    n = struct.unpack(">i", b[:4])[0]; m = n * n
    g = np.frombuffer(b, ">f4", m, 4).reshape(n, n).astype(np.float32)
    w = np.frombuffer(b, ">f4", m, 4 + 4 * m).reshape(n, n).astype(np.float32)
    bi = np.frombuffer(b, ">i2", m, 4 + 8 * m).reshape(n, n).astype(np.int32)
    names = b[4 + 10 * m + 2:].decode().split("\n")
    return g, w, bi, names


def paint(g, w, bi, names, step):
    gy, gx = np.gradient(g, step); slope = np.hypot(gx, gy)
    ground = np.zeros((len(names), 3), np.float32); cover = np.zeros(len(names), np.float32)
    for i, nm in enumerate(names):
        nm = nm.split(":")[-1]
        dry = any(k in nm for k in ("desert", "badlands", "mesa", "shrubland", "steppe", "canyon"))
        ground[i] = (176, 122, 84) if any(k in nm for k in ("badlands", "mesa", "canyon", "red")) else (168, 142, 96) if dry else (112, 134, 72)
        cover[i] = 0.55 if any(k in nm for k in ("forest", "taiga", "wood", "jungle", "grove")) else 0.06 if dry else 0.12
    bi = np.clip(bi, 0, len(names) - 1)
    col = ground[bi]
    rng = np.random.default_rng(7)
    patch = ndi.gaussian_filter(rng.random(g.shape).astype(np.float32), 24 / step)
    patch = (patch - patch.mean()) / patch.std()
    fine = rng.random(g.shape).astype(np.float32)
    water = w > g
    tree = (patch > np.quantile(patch, 0.5) + (0.5 - cover[bi]) * 1.6) & (slope < 1.0) & ~water & (fine < 0.6)
    bands = np.array(((178, 104, 70), (196, 140, 96), (150, 88, 66), (188, 156, 120)), np.float32)
    rock = slope > 0.85
    col[rock] = bands[(g[rock] // 7).astype(int) % 4]
    col[tree] = (54, 86, 46)
    sh = (gx * 0.5 + gy * 0.35 + 0.75) / np.sqrt(gx * gx + gy * gy + 1)
    col = col * np.clip(0.35 + 0.75 * sh, 0.35, 1.2)[..., None]
    col[water] = (58, 104, 150)
    top = np.maximum(g, w) + np.where(tree, 7 + 9 * fine, 0)
    return top.astype(np.float32), np.clip(col, 0, 255).astype(np.uint8)


def view(g, top, col, step, px, py, yaw, eye_up, pitch, W, H, far):
    n = g.shape[0]
    eye = g[py, px] + 1.62 + eye_up
    foc = H / 2 / np.tan(np.radians(35))                      # Minecraft's default 70 degree vertical FOV
    hor = H / 2 - np.tan(np.radians(pitch)) * foc             # pitch as in game: positive looks down
    t = np.clip(np.arange(H) / max(hor, 1), 0, 1)[:, None]
    img = np.zeros((H, W, 3), np.uint8)
    img[:] = (np.array((92, 138, 212)) * (1 - t) + np.array((186, 206, 232)) * t).astype(np.uint8)[:, None, :]
    haze = np.array((170, 190, 220), np.float32)
    a = np.radians(yaw)
    fx, fz = -np.sin(a), np.cos(a)
    off = (np.arange(W) - W / 2) / foc
    dx, dz = fx - off * fz, fz + off * fx
    ybuf = np.full(W, H, np.int32); yy = np.arange(H)[:, None]; d = 3.0
    while d < far:
        ix = np.clip((px + dx * d / step).astype(np.int32), 0, n - 1)
        iz = np.clip((py + dz * d / step).astype(np.int32), 0, n - 1)
        h = top[iz, ix] if d > 70 else g[iz, ix]
        ys = np.clip((hor - (h - eye) / d * foc).astype(np.int32), 0, H)
        r, c = np.nonzero((yy >= ys[None, :]) & (yy < ybuf[None, :]))
        if r.size:
            f = 1 - np.exp(-d / 7000)
            img[r, c] = (col[iz, ix] * (1 - f) + haze * f).astype(np.uint8)[c]
        ybuf = np.minimum(ybuf, ys); d += max(1.0, d * 0.003)
    return img


def label(img, text):
    im = Image.fromarray(img); d = ImageDraw.Draw(im)
    d.rectangle((0, 0, d.textlength(text) + 12, 18), fill=(0, 0, 0)); d.text((6, 3), text, fill=(255, 255, 255))
    return np.asarray(im)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--atlas", required=True); p.add_argument("--at", required=True, help="X,Z of the viewpoint")
    p.add_argument("--yaw", type=float, action="append"); p.add_argument("--eye", type=float, default=6, help="blocks above the ground")
    p.add_argument("--pitch", type=float, default=-4); p.add_argument("--radius", type=int, default=4096)
    p.add_argument("--step", type=int, default=4); p.add_argument("--seed", type=int, default=11)
    p.add_argument("--out", default="view.jpg"); p.add_argument("--dump", help="keep the height dump here")
    p.add_argument("--reuse", action="store_true", help="draw from --dump without sampling again")
    a = p.parse_args()
    x, z = (int(float(v)) for v in a.at.split(","))
    path = a.dump or os.path.join(tempfile.mkdtemp(), "h.bin")
    if not a.reuse:
        dump(a, x, z, path)
    g, w, bi, names = load(path)
    top, col = paint(g, w, bi, names, a.step)
    c = g.shape[0] // 2
    yaws = a.yaw or [180.0, -90.0, 0.0, 90.0]
    W, H = (1280, 720) if len(yaws) == 1 else (800, 450)
    shots = [label(view(g, top, col, a.step, c, c, y, a.eye, a.pitch, W, H, a.radius), f"yaw {y:g}, eye +{a.eye:g}") for y in yaws]
    if len(shots) % 2 and len(shots) > 1:
        shots.append(np.zeros_like(shots[0]))
    rows = [np.hstack(shots[i:i + 2]) for i in range(0, len(shots), 2)]
    Image.fromarray(np.vstack(rows)).save(a.out, quality=88)
    print(a.out, f"ground Y {g.min():.0f}..{g.max():.0f}, at viewpoint {g[c, c]:.0f}")


if __name__ == "__main__":
    main()
