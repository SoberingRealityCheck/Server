#!/usr/bin/env python3
"""Build the machine-mob sound pack: vanilla mob sounds run through a mechanical filter, with robot noises on top.

    python3 tools/machine_sounds.py [OUT.zip] [--preview DIR]      default: dist/elysium-machine-sounds.zip

The voices are synth foghorn chords and the other noises are synthesised here. The vanilla sounds are
fetched when you run it, from the misode/mcmeta mirror of the game assets. The result contains Mojang audio, so never commit it or attach it to a release:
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

def motor(dur, f):
    """a steady motor with gear ticks"""
    n = int(SR * dur)
    teeth = 0.6 + 0.4 * np.sign(np.sin(2 * np.pi * f / 9 * t_of(n)))
    return tone(np.full(n, f), 0.35) * teeth * env(n, .03, .08)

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

# ---------------------------------------------------------------- the horns
# Short, steady synth foghorn chords, slightly out of tune with any scale, with some analog-style grit.
# To tune by ear: ROOT is each mob's note in Hz, CHORDS are pitches in cents above it (100 = one semitone),
# and the tanh drive in horn() is the amount of crunch.
ROOT = dict(blaze=147, breeze=196, guardian=131, elder_guardian=73, shulker=165, shulker_bullet=247, ghast=98)
CHORDS = dict(calm=(0, 655, 1250), call=(0, 345, 1055), pain=(0, 140, 645))

def bandpass(x, lo, hi):
    f = np.fft.rfft(x, len(x) + 2048)
    hz = np.fft.rfftfreq(len(x) + 2048, 1 / SR)
    f *= 1 / (1 + (lo / (hz + 1e-6)) ** 4) / (1 + (hz / hi) ** 4)
    return np.fft.irfft(f)[:len(x)]

def horn(rng, root, chord, dur):
    """each note is two saws a few cents apart (slow beating), through a horn-shaped filter and clipped"""
    t = t_of(int(SR * dur))
    y = np.zeros(len(t))
    for i, cents in enumerate(CHORDS[chord]):
        f = root * 2 ** (cents / 1200)
        for detune in (-6, 7):
            ph = f * 2 ** (detune / 1200) * t + rng.random()
            y += (2 * (ph % 1) - 1) / (1 + .35 * i)
    y = bandpass(y, root * .8, 1500) + .5 * bandpass(y, 500, 900)       # body plus a nasal honk
    y += .02 * np.abs(y).max() * rng.standard_normal(len(y))             # hiss, so the clipping has grain
    y = y / (np.abs(y).max() + 1e-9)
    y = np.tanh(3.2 * (y + .18)) - np.tanh(3.2 * .18)                    # lopsided clipping: the analog crunch
    return bandpass(y, 45, 4200) * env(len(t), .025, .09)

def call(rng, mob, event):
    """the horn phrase for this event, or None. Every note holds its pitch."""
    r, gap = ROOT[mob], np.zeros(int(SR * .07))
    if event.startswith(("hurt", "hit", "deflect")):
        return horn(rng, r * 2 ** (rng.choice([-40, 0, 40]) / 1200), "pain", .2)
    if event.startswith(("ambient", "idle")):
        first = horn(rng, r, "calm", rng.uniform(.3, .55))
        if rng.random() < .5:
            return first
        return np.concatenate([first, gap, horn(rng, r * 2 ** (rng.choice([-155, 145]) / 1200), "calm", .25)])
    if event in ("shoot", "warn", "charge", "inhale", "curse"):     # two identical blasts: take cover
        blast = horn(rng, r, "call", .16)
        return np.concatenate([blast, gap, blast])
    return None

def wreck(x, y, rng, mob):
    """dying is breaking, so no long tones: a horn blip cut off dead, a thump, torn metal, sparks, falling parts"""
    size = dict(elder_guardian=.6, ghast=.65, guardian=.85, shulker_bullet=1.6).get(mob, 1.0)   # lower is bigger
    blip = horn(rng, ROOT[mob], "pain", .09)
    blip[-200:] *= np.linspace(1, 0, 200)                                   # power gone, no tail
    t = t_of(int(SR * .25))
    thump = np.tanh(3 * np.sin(2 * np.pi * 62 * size * t) * np.exp(-t / .06) + rng.standard_normal(len(t)) * np.exp(-t / .025))
    sparks = np.zeros(int(SR * .3))
    for _ in range(14):
        i = int(len(sparks) * rng.random() ** 2 * .9)                       # most of them right away
        c = click(rng)[:len(sparks) - i]
        sparks[i:i + len(c)] += c * rng.uniform(.3, 1)
    body = y[:int(SR * .3)]
    body = body * env(len(body), .002, .18)
    parts = [(thump, .06, 1), (blip, 0, .8), (body, 0, .6), (clank(rng, 250 * size), .07, .7), (sparks, .09, .55)]
    for _ in range(3):
        parts.append((clank(rng, rng.uniform(420, 900) * size)[:int(SR * .12)] * env(int(SR * .12), .001, .05),
                      rng.uniform(.18, .5), rng.uniform(.15, .35)))
    first = parts.pop(1)                                                    # mix() sets levels against the blip
    return mix(first, *parts)

def machine(x, mob, event, rng):
    low = mob in ("elder_guardian", "ghast")
    pitch = 0.5 if low else 1.0
    y = mechanise(x, rng, low)
    if event == "attack":                      # the guardian's charge-up is a timing cue: filter only
        return mix((y, 0, 1))
    if event.startswith("death"):
        return wreck(x, y, rng, mob)
    blasts = call(rng, mob, event)
    if blasts is not None:                     # the horn leads and the vanilla sound sits under it
        knock = clank(rng, rng.uniform(330, 520) * pitch)
        if event.startswith(("hurt", "hit", "deflect")):
            return mix((blasts, .01, 1), (y, 0, .7), (knock, 0, .5))
        return mix((blasts, .03, 1), (y, 0, .5), (click(rng), 0, .4))
    if event in ("burn", "whirl", "slide"):
        return mix((y, 0, 1), (motor(max(.3, min(len(x) / SR, 1.5)), 210 * pitch), 0, .18))
    return mix((y, 0, 1), (click(rng), 0, .6), (clank(rng, 420 * pitch), .03, .25))   # open, close, jump, land, flop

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
                    y *= min(1.6, rms(x) / (rms(y) + 1e-9))     # about as loud as vanilla
                    y *= min(1.0, .85 / (np.abs(y).max() + 1e-9))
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
