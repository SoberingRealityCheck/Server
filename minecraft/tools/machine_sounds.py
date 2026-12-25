#!/usr/bin/env python3
"""Build the machine-mob sound pack: vanilla mob sounds run through a mechanical filter, with robot noises on top.

    python3 tools/machine_sounds.py [OUT.zip] [--preview DIR]      default: dist/elysium-machine-sounds.zip

Voices are animal calls processed to sound like machines; the other robot noises are synthesised here. The vanilla sounds are fetched when you run it, from the misode/mcmeta
mirror of the game assets. The result contains Mojang audio, so never commit it or attach it to a release:
this repository is public. Needs numpy and ffmpeg (with libvorbis).
"""
import argparse, hashlib, json, subprocess, tempfile, urllib.request, zipfile
from pathlib import Path
import numpy as np

HERE = Path(__file__).resolve().parents[1]
CACHE = HERE / ".cache" / "vanilla-sounds-26.2"
RAW = "https://raw.githubusercontent.com/misode/mcmeta/26.2-assets/assets/minecraft/"
MOBS = ("blaze", "breeze", "guardian", "elder_guardian", "shulker", "shulker_bullet", "ghast")
SR = 44100

def fetch(rel):
    p = CACHE / rel
    if not p.exists():
        p.parent.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen(RAW + rel, timeout=60) as r:
            p.write_bytes(r.read())
    return p

def decode(path):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-ac", "1", "-ar", str(SR), "-f", "f32le", "-"],
                         check=True, capture_output=True).stdout
    return np.frombuffer(raw, np.float32).astype(float)

def encode(x, path, codec="libvorbis"):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ac", "1", "-ar", str(SR), "-i", "-",
                    "-c:a", codec, "-q:a", "4", str(path)], input=x.astype(np.float32).tobytes(), check=True)

# ---------------------------------------------------------------- the filter on the vanilla sound
def t_of(n): return np.arange(n) / SR
def rms(x): return float(np.sqrt(np.mean(x * x))) if len(x) else 0.0

def comb(x, ms, g):
    """short feedback delay: the sound of something ringing inside a metal housing"""
    d = int(SR * ms / 1000)
    y = np.concatenate([x, np.zeros(d * 8)])
    for i in range(d, len(y), d):
        n = min(d, len(y) - i)
        y[i:i + n] += g * y[i - d:i - d + n]
    return y

def mechanise(x, rng, low=False):
    ring = x * np.sin(2 * np.pi * (55 if low else 110) * t_of(len(x)))      # robot-voice wobble
    y = 0.6 * x + 0.55 * ring
    y = comb(y, rng.uniform(7.5, 9.0) if low else rng.uniform(3.5, 5.0), 0.55)
    held = np.repeat(y[::3], 3)[:len(y)]                                     # a little lo-fi speaker
    y = 0.75 * y + 0.25 * held
    y = np.tanh(2.0 * y / (np.abs(y).max() + 1e-9)) * np.abs(y).max() / np.tanh(2.0)
    return y * (rms(x) / (rms(y[:len(x)]) + 1e-9))

# ---------------------------------------------------------------- robot noises
def env(n, attack=0.005, release=0.05):
    a, r = max(1, int(SR * attack)), max(1, int(SR * release))
    e = np.ones(n)
    e[:a] *= np.linspace(0, 1, a)[:n]
    e[-r:] *= np.linspace(1, 0, r)[-n:]
    return e

def tone(freq, square=0.0):
    ph = 2 * np.pi * np.cumsum(freq) / SR
    return (1 - square) * np.sin(ph) + square * np.sign(np.sin(ph))

def click(rng):
    n = int(SR * 0.012)
    return rng.standard_normal(n) * np.exp(-t_of(n) / 0.0018)

def clank(rng, base):
    n = int(SR * 0.35)
    t = t_of(n)
    y = sum(np.sin(2 * np.pi * base * r * rng.uniform(.98, 1.02) * t) * np.exp(-t / d)
            for r, d in ((1, .12), (2.76, .08), (5.4, .045), (8.93, .025)))
    y[:len(click(rng))] += 1.5 * click(rng)
    return y

def servo(rng, dur, lo, hi):
    n = int(SR * dur)
    f = np.interp(t_of(n), [0, dur * .35, dur * .65, dur], [lo, hi, hi * .93, lo * rng.uniform(.9, 1.3)])
    teeth = 0.6 + 0.4 * np.sign(np.sin(2 * np.pi * np.cumsum(f / 9) / SR))   # gear ticks follow the motor speed
    return tone(f, 0.35) * teeth * env(n, .03, .08)

def chirps(rng, count, base):
    out = []
    for _ in range(count):
        n = int(SR * rng.uniform(.035, .09))
        out += [tone(np.full(n, base * rng.choice([1, 1.25, 1.5, 2, 2.5])), 0.5) * env(n, .002, .006),
                np.zeros(int(SR * rng.uniform(.012, .05)))]
    return np.concatenate(out)

def sweep(rng, dur, f0, f1, ticks=False):
    n = int(SR * dur)
    f = f0 * (f1 / f0) ** (t_of(n) / dur)
    y = tone(f, 0.3) * env(n, .02, .1)
    if ticks:
        y *= 0.55 + 0.45 * np.sign(np.sin(2 * np.pi * np.cumsum(f / 14) / SR))
    return y

def ping(dur, f):
    t = t_of(int(SR * dur))
    return np.sin(2 * np.pi * f * t) * np.exp(-t / (dur / 4)) * env(len(t), .004, .05)

def stutter(x):
    """repeat a sliver near the start, like a skipping voice chip"""
    a, g = int(SR * .05), int(SR * .035)
    if len(x) < a + g:
        return x
    grain = x[a:a + g] * env(g, .003, .003)
    return np.concatenate([x[:a], grain, grain, grain, x[a:]])

def mix(*layers):
    """(signal, start seconds, level relative to the loudest part of the first layer)"""
    first = layers[0][0]
    peak = np.abs(first).max() + 1e-9
    n = max(int(SR * s) + len(x) for x, s, _ in layers)
    out = np.zeros(n)
    out[:len(first)] += first
    for x, s, lv in layers[1:]:
        i = int(SR * s)
        out[i:i + len(x)] += x * (lv * peak / (np.abs(x).max() + 1e-9))
    top = np.abs(out).max()
    return out * min(1.0, 0.97 / (top + 1e-9))

def machine(x, mob, event, rng):
    low = mob in ("elder_guardian", "ghast")
    pitch = 0.5 if low else 1.0
    y = mechanise(x, rng, low)
    dur = len(x) / SR
    if event == "attack":                      # the guardian's charge-up is a timing cue: filter only
        return mix((y, 0, 1))
    if event == "curse":
        return mix((y, 0, 1), (ping(.9, 880), 0, .7), (ping(.9, 880), .55, .4))
    if event.startswith("death"):
        return mix((y, 0, 1), (clank(rng, 240 * pitch), 0, .5), (sweep(rng, min(1.6, dur + .5), 700 * pitch, 45, True), .08, .45),
                   (clank(rng, 150 * pitch), min(1.3, dur), .35))
    if event.startswith(("hurt", "hit", "deflect")):
        return mix((stutter(y), 0, 1), (clank(rng, rng.uniform(330, 520) * pitch), 0, .6))
    if event.startswith(("ambient", "idle")):
        extra = (chirps(rng, int(rng.integers(2, 5)), 700 * pitch) if rng.random() < .5
                 else servo(rng, rng.uniform(.3, .6), 140 * pitch, 420 * pitch))
        return mix((y, 0, 1), (extra, rng.uniform(.05, .3), .35))
    if event in ("shoot", "charge", "warn", "inhale"):
        whine = sweep(rng, max(.18, min(dur, 1.2) * .6), 250 * pitch, 1500 * pitch)
        return mix((y, 0, 1), (click(rng), 0, .7), (whine, 0, .3), (click(rng), len(whine) / SR, .6))
    if event in ("burn", "whirl", "slide"):
        return mix((y, 0, 1), (servo(rng, max(.3, min(dur, 1.5)), 190, 260), 0, .18))
    return mix((y, 0, 1), (click(rng), 0, .6), (clank(rng, 420 * pitch), .03, .25))   # open, close, jump, land, flop

# ---------------------------------------------------------------- the voice
# After the way ARC Raiders' machines are described: animal calls, processed until they sound like a machine
# trying to say something, over mechanical noise. Every call here is a vanilla animal sound.
VOICE = dict(blaze="fox", breeze="parrot", guardian="dolphin", elder_guardian="polar_bear",
             shulker="frog", shulker_bullet="frog", ghast="camel")

def bandpass(x, lo, hi):
    f = np.fft.rfft(x, len(x) + 2048)
    hz = np.fft.rfftfreq(len(x) + 2048, 1 / SR)
    f *= 1 / (1 + (lo / (hz + 1e-6)) ** 4) / (1 + (hz / hi) ** 4)
    return np.fft.irfft(f)[:len(x)]

def droid(x, rng, pitch, fall=False):
    """pitch jumps in steps (or slides down, when dying), then ring modulation and a small speaker"""
    loud = np.nonzero(np.abs(x) > 0.05 * np.abs(x).max())[0]
    x = x[loud[0]:loud[0] + int(SR * 1.3)] if len(loud) else x
    step, pos, rates = int(SR * .07), 0.0, []
    while pos < len(x) - 1:
        k = len(rates) / 14
        semis = -14 * min(k, 1) if fall else rng.choice([-5, -2, 0, 0, 3, 5, 7])
        rate = pitch * 2 ** (semis / 12)
        rates.append(np.full(step, rate))
        pos += rate * step
    read = np.cumsum(np.concatenate(rates))
    y = np.interp(read[read < len(x) - 1], np.arange(len(x)), x)
    y = y * (0.45 + 0.75 * np.sin(2 * np.pi * rng.uniform(190, 320) * pitch * t_of(len(y))))
    y = np.round(y / (np.abs(y).max() + 1e-9) * 24) / 24
    y = bandpass(comb(y, rng.uniform(2.0, 3.2), 0.5), 320 * pitch, 5200)
    return y * env(len(y), .008, .08)

def rotor(rng, dur, pitch):
    """the hum of something holding itself in the air"""
    t = t_of(int(SR * dur))
    saw = sum((2 * ((f * pitch * t) % 1) - 1) for f in (83, 127.5))
    return bandpass(saw, 60, 1400) * (0.6 + 0.4 * np.sin(2 * np.pi * 23 * t)) * env(len(t), .08, .15)

def voice(mob, event, rng):
    """the call to lay over this event, or None"""
    kind = ("death" if event.startswith("death") else "hurt" if event.startswith(("hurt", "hit", "deflect"))
            else "ambient" if event.startswith(("ambient", "idle")) else
            "alert" if event in ("shoot", "warn", "charge", "inhale", "curse") else None)
    if kind is None:
        return None
    sounds = json.loads(fetch("sounds.json").read_text())
    animal = VOICE[mob]
    group = next((sounds[k] for k in (f"entity.{animal}.{dict(alert='ambient').get(kind, kind)}", f"entity.{animal}.ambient")
                  if k in sounds))["sounds"]
    pick = group[int(rng.integers(len(group)))]
    src = (pick if isinstance(pick, str) else pick["name"]).split(":")[-1]
    pitch = dict(elder_guardian=.6, ghast=.7, breeze=1.15, shulker=.9).get(mob, 1.0) * (1.25 if kind == "alert" else 1)
    return droid(decode(fetch(f"sounds/{src}.ogg")), rng, pitch, fall=kind == "death")

# ---------------------------------------------------------------- the pack
def build(out, preview=None):
    sounds = json.loads(fetch("sounds.json").read_text())
    pack, made, samples = {}, {}, {}
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z, tempfile.TemporaryDirectory() as tmp:
        z.writestr("pack.mcmeta", json.dumps({"pack": {"description": "Elysium: old machine sounds",
                                                       "min_format": 88, "max_format": [88, 99]}}, indent=1))
        for key, val in sorted(sounds.items()):
            part = key.split(".")
            if part[0] != "entity" or part[1] not in MOBS:
                continue
            mob, event, entries = part[1], ".".join(part[2:]), []
            for e in val["sounds"]:
                e = {"name": e} if isinstance(e, str) else dict(e)
                if e.get("type") == "event":
                    raise SystemExit(f"{key}: event reference not handled")
                src = e["name"].split(":")[-1]
                if (key, src) not in made:
                    name = f"machine/{mob}/{event}/{src.split('/')[-1]}"
                    rng = np.random.default_rng(int(hashlib.sha1((key + src).encode()).hexdigest()[:8], 16))
                    x = decode(fetch(f"sounds/{src}.ogg"))
                    y = machine(x, mob, event, rng)
                    call = voice(mob, event, rng)
                    if call is not None:               # idle: the call leads. Otherwise it rides on the cue.
                        if event.startswith(("ambient", "idle")):
                            hum = rotor(rng, len(call) / SR + .5, .5 if mob in ("elder_guardian", "ghast") else 1)
                            y = mix((call, .12, 1), (y, 0, .45), (hum, 0, .3))
                        else:
                            y = mix((y, 0, 1), (call, .03, .8))
                        y *= min(1.6, rms(x) / (rms(y) + 1e-9))
                        y *= min(1.0, .97 / (np.abs(y).max() + 1e-9))
                    encode(y, Path(tmp) / "a.ogg")
                    z.write(Path(tmp) / "a.ogg", f"assets/elysium/sounds/{name}.ogg", zipfile.ZIP_STORED)
                    made[key, src] = "elysium:" + name
                    samples.setdefault((mob, event), (x, y))
                e["name"] = made[key, src]
                entries.append(e)
            pack[key] = {"replace": True, "sounds": entries, **({"subtitle": val["subtitle"]} if "subtitle" in val else {})}
        z.writestr("assets/minecraft/sounds.json", json.dumps(pack, indent=1))
    print(f"{len(pack)} sound events, {len(made)} files -> {out}")
    if preview:
        preview.mkdir(parents=True, exist_ok=True)
        gap = lambda s: np.zeros(int(SR * s))
        for mob in ("blaze", "breeze", "guardian", "elder_guardian", "shulker", "ghast"):
            clips = []
            for event in (("ambient", "idle_ground"), ("hurt",), ("shoot", "curse", "open"), ("death",)):
                got = next((samples[mob, e] for e in event if (mob, e) in samples), None)
                if got:
                    clips += [got[0], gap(.35), got[1], gap(1.0)]
            encode(np.concatenate(clips), preview / f"{mob}.mp3", "libmp3lame")

if __name__ == "__main__":
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("out", nargs="?", type=Path, default=HERE / "dist" / "elysium-machine-sounds.zip")
    ap.add_argument("--preview", type=Path, help="also write one vanilla-then-machine mp3 per mob here")
    a = ap.parse_args()
    a.out.parent.mkdir(parents=True, exist_ok=True)
    build(a.out, a.preview)
