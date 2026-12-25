#!/usr/bin/env python3
"""The drone's sounds.

    python3 tools/gen_sounds.py PACK_DIR [--seed N]   # PACK_DIR: the unzipped Freesound pack (see CREDITS.md)

Voice (warning, spotting, standing down, idle chatter) is cut from the CC0 "Oblivion drone sounds" pack by
drzhnn: trimmed, mono, levelled. Gunfire, hits, breaking and thrusters are synthesised here. Needs numpy
and ffmpeg.

Every event gets several files and the game picks one at random. Each file is drawn from ranges with its own
seed, so change --seed for a new set, or a count in EVENTS for more of them. The warning is the exception on
purpose: every take is the same klaxon, only its pitch and echo move, so players learn it.
"""
import argparse, json, subprocess, zlib
from pathlib import Path
import numpy as np

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_sentry"
SR = 44100
rng = np.random.default_rng(3)

def t(sec): return np.arange(int(sec * SR)) / SR

def horn(f, sec, drive=3.0):
    """two saws a little off each other, clipped: an analog-sounding crunch"""
    x = sum(2 * ((t(sec) * f * m) % 1) - 1 for m in (1.0, 1.012, 0.5))
    x = np.tanh(x * drive)
    x = np.convolve(x, np.ones(9) / 9, "same")
    env = np.minimum(1, np.minimum(t(sec) / .01, (sec - t(sec)) / .04))
    return x * env

def noise(sec, decay, low=1):
    x = rng.standard_normal(len(t(sec)))
    return np.convolve(x, np.ones(low) / low, "same") * np.exp(-t(sec) / decay)

def gap(sec): return np.zeros(int(sec * SR))

def fire():
    """one whole minigun burst: reports too close together to count, over a buzzing drone, then the tail"""
    sec, rate = .85, 62
    x = np.zeros(int((sec + .35) * SR))
    for i in range(int(sec * rate)):
        shot = np.tanh(noise(.05, .007, 3) * 2.5 + np.sin(2 * np.pi * 120 * t(.05)) * np.exp(-t(.05) / .012) * 2)
        at = int((i / rate + rng.uniform(-.001, .001)) * SR) if i else 0
        x[at:at + len(shot)] += shot * rng.uniform(.75, 1)
    buzz = horn(rate, sec, 4) + horn(rate * 2, sec, 2) * .5
    x[:len(buzz)] += buzz * .8
    tail = noise(.35, .11, 40) * 2.5
    x[int(sec * SR):int(sec * SR) + len(tail)] += tail[:len(x) - int(sec * SR)]
    return np.tanh(x * .9)

def hurt():
    ring = sum(np.sin(2 * np.pi * f * t(.2)) for f in (420, 1130, 1790)) * np.exp(-t(.2) / .04)
    return ring * .5 + noise(.2, .02, 3)

def death():
    return np.concatenate([horn(233, .08) * .5, noise(.12, .03, 25) * 3, noise(.2, .07, 60) * 3])

def clip(pack, stem):
    """a clip from the pack as mono samples, silence cut from both ends"""
    src = next(pack.glob(f"*__{stem}.wav"))
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(src), "-f", "s16le", "-ar", str(SR), "-ac", "1", "-"],
                         capture_output=True, check=True).stdout
    x = np.frombuffer(raw, "<i2").astype(float)
    loud = np.flatnonzero(np.abs(x) > np.abs(x).max() * .03)
    return x[loud[0]:loud[-1] + 1]

def repitch(x, by):
    """faster and higher when by > 1, like tape"""
    return np.interp(np.arange(0, len(x) - 1, by), np.arange(len(x)), x)

def band(x, low, high):
    """keep low..high Hz, soft edges"""
    f = np.fft.rfftfreq(len(x), 1 / SR)
    keep = 1 / (1 + (low / np.maximum(f, 1)) ** 6) / (1 + (f / high) ** 6)
    return np.fft.irfft(np.fft.rfft(x) * keep, len(x))

def fade(x, edge=.006):
    n = min(int(edge * SR), len(x) // 2)
    x = x.copy()
    x[:n] *= np.linspace(0, 1, n)
    x[-n:] *= np.linspace(1, 0, n)
    return x

def echoes(x, delay, keep, count, dull):
    """repeats off far walls: each one quieter and with less top than the last"""
    d = int(delay * SR)
    out = np.zeros(len(x) + d * count)
    out[:len(x)] = x
    rep = x
    for i in range(1, count + 1):
        rep = band(rep, 25, dull / i ** .5) * keep
        out[i * d:i * d + len(rep)] += rep
    return out

def reverb(x, rng, rt60, wet, predelay, top):
    """a large open space: the sound smeared over decaying noise, the highs dying first"""
    n = int(rt60 * SR)
    at = np.arange(n) / SR
    ir = band(rng.standard_normal(n), 30, top) * 10 ** (-3 * at / rt60)
    ir += band(rng.standard_normal(n), 30, top / 4) * 10 ** (-3 * at / (rt60 * 1.3))
    ir *= np.minimum(1, at / .03)
    ir /= np.sqrt((ir ** 2).sum())
    ir = np.concatenate([np.zeros(int(predelay * SR)), ir])
    size = 1 << (len(x) + len(ir)).bit_length()
    tail = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:len(x) + len(ir)]
    dry = np.concatenate([x, np.zeros(len(ir))])
    tail *= np.sqrt((x ** 2).sum() / (tail ** 2).sum())    # wet is then a share of the dry energy
    out = dry + tail * wet
    end = np.flatnonzero(np.abs(out) > np.abs(out).max() * .004)[-1] + 1
    return fade(out[:end], .02)

def foghorn(clips, rng):
    """the warning. The first second stays clean; the echo and the hall follow it"""
    x = repitch(clips["05-klaxon"], rng.uniform(.94, 1.05))
    x = x / np.abs(x).max()
    x = echoes(x, rng.uniform(.38, .62), rng.uniform(.38, .52), int(rng.integers(3, 6)), rng.uniform(1400, 2600))
    return reverb(x, rng, rng.uniform(3.2, 4.4), rng.uniform(.55, .8), rng.uniform(.06, .12), rng.uniform(2200, 3600))

def grain(clips, rng, stems):
    """a short piece of one clip, at its own pitch, sometimes run through a tinny radio or a ring modulator"""
    src = clips[stems[rng.integers(len(stems))]]
    n = min(len(src), int(rng.uniform(.09, .5) * SR))
    step = SR // 100                                        # start where there is something to hear
    loud = [i for i in range(0, len(src) - n + 1, step) if np.abs(src[i:i + n]).mean() > np.abs(src).mean() * .7]
    at = loud[rng.integers(len(loud))] if loud else 0
    x = repitch(src[at:at + n], 2 ** (rng.integers(-4, 6) / 12))
    x = x / max(np.abs(x).max(), 1)
    colour = rng.random()
    if colour < .2:
        x = band(x, rng.uniform(500, 900), rng.uniform(2500, 4200))
    elif colour < .35:
        x = x * np.sin(2 * np.pi * rng.uniform(40, 160) * np.arange(len(x)) / SR)
    return fade(x) * rng.uniform(.6, 1)

def phrase(clips, rng, stems, grains):
    """a sentence in the drone's own language: a few pieces, unevenly spaced, some stuttered"""
    parts = []
    for _ in range(int(rng.integers(*grains))):
        g = grain(clips, rng, stems)
        if rng.random() < .2:
            g = np.tile(fade(g[:int(rng.uniform(.04, .09) * SR)]), int(rng.integers(2, 5)))
        parts += [g, gap(rng.uniform(.01, .12))]
    return np.concatenate(parts[:-1])

def whole(clips, rng, stem):
    """a clip as it came, a little higher or lower"""
    return repitch(clips[stem], rng.uniform(.93, 1.08))

CHATTER = ["03-processing-data", "04-blip", "06-blip", "08-data-transmission"]

def idle(clips, rng, i):
    if i < len(CHATTER):
        return clips[CHATTER[i]]
    return phrase(clips, rng, CHATTER + ["07-confirmation"], (2, 6))

def alert(clips, rng, i):
    """always opens with the activation sound; most takes add a few words after it"""
    x = clips["01-activation"] if i == 0 else whole(clips, rng, "01-activation")
    if i < 2:
        return x
    after = phrase(clips, rng, ["01-activation", "08-data-transmission", "06-blip"], (1, 4))
    return np.concatenate([x / np.abs(x).max(), gap(rng.uniform(.03, .15)), after * .8])

def lost(clips, rng, i):
    """the confirmation tone, sometimes muttering on the way off"""
    x = clips["07-confirmation"] if i == 0 else whole(clips, rng, "07-confirmation")
    if i < 2:
        return x
    after = phrase(clips, rng, ["04-blip", "03-processing-data"], (1, 3))
    return np.concatenate([x / np.abs(x).max(), gap(rng.uniform(.1, .3)), after * .5])

def thrust(clips, rng, i):
    """one kick of a thruster: a low thump and a hiss that dies away"""
    sec = rng.uniform(.3, .65)
    at = t(sec)
    hiss = band(rng.standard_normal(len(at)), rng.uniform(250, 700), rng.uniform(2200, 6000))
    hiss *= np.minimum(1, at / rng.uniform(.008, .03)) * np.exp(-at / rng.uniform(.09, .2))
    thump = np.sin(2 * np.pi * rng.uniform(55, 95) * at) * np.exp(-at / rng.uniform(.03, .07))
    return fade(np.tanh(hiss * rng.uniform(1.2, 2.2) + thump * rng.uniform(.6, 1.1)))

# event -> (how many takes, how to make take i, loudness)
EVENTS = dict(
    charge=(5, lambda c, r, i: foghorn(c, r), .9),
    alert=(7, alert, .7),
    lost=(6, lost, .5),
    idle=(16, idle, .25),
    thrust=(8, thrust, .5),
)

def write(name, x, level):
    pcm = (x / np.abs(x).max() * level * 32767).astype("<i2").tobytes()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "4", str(OUT / f"sounds/{name}.ogg")], input=pcm, check=True)

def main():
    args = argparse.ArgumentParser()
    args.add_argument("pack", type=Path)
    args.add_argument("--seed", type=int, default=3)
    a = args.parse_args()
    clips = {s: clip(a.pack, s) for s in ["01-activation", "05-klaxon", "07-confirmation"] + CHATTER}
    sounds = {}
    for name, (count, make, level) in EVENTS.items():
        for old in (OUT / "sounds").glob(f"{name}_*.ogg"):
            old.unlink()
        sounds[name] = []
        for i in range(count):
            r = np.random.default_rng([a.seed, zlib.crc32(name.encode()), i])
            x = make(clips, r, i)
            write(f"{name}_{i}", x, level)
            sounds[name].append(f"{name}_{i}")
            print(f"{name}_{i}: {len(x) / SR:.2f} s")
    for name, fn, level in (("fire", fire, .75), ("hurt", hurt, .6), ("death", death, .7)):
        write(name, fn(), level)
        sounds[name] = [name]
    out = {n: dict(subtitle=f"subtitles.elysium_sentry.{n}", sounds=[f"elysium_sentry:{f}" for f in files])
           for n, files in sounds.items()}
    (OUT / "sounds.json").write_text(json.dumps(out, indent=2) + "\n")

if __name__ == "__main__":
    main()
