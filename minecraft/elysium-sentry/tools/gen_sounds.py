#!/usr/bin/env python3
"""The drone's sounds.

    python3 tools/gen_sounds.py PACK_DIR     # PACK_DIR: the unzipped Freesound pack (see CREDITS.md)

Voice (warning, spotting, standing down, idle chatter) is cut from the CC0 "Oblivion drone sounds" pack by
drzhnn: trimmed, mono, levelled. Gunfire, hits and breaking are synthesised here. Needs numpy and ffmpeg.
"""
import json, subprocess, sys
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

def write(name, x, level):
    pcm = (x / np.abs(x).max() * level * 32767).astype("<i2").tobytes()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "4", str(OUT / f"sounds/{name}.ogg")], input=pcm, check=True)

# event -> (clips it picks from at random, loudness)
VOICE = dict(charge=(["05-klaxon"], .9), alert=(["01-activation"], .7), lost=(["07-confirmation"], .5),
             idle=(["04-blip", "06-blip", "03-processing-data", "08-data-transmission"], .25))

def main():
    pack = Path(sys.argv[1])
    sounds = {}
    for name, (stems, level) in VOICE.items():
        for stem in stems:
            x = clip(pack, stem)
            write(stem, x, level)
            print(f"{name}: {stem} {len(x) / SR:.2f} s")
        sounds[name] = stems
    for name, fn, level in (("fire", fire, .75), ("hurt", hurt, .6), ("death", death, .7)):
        write(name, fn(), level)
        sounds[name] = [name]
    out = {n: dict(subtitle=f"subtitles.elysium_sentry.{n}", sounds=[f"elysium_sentry:{f}" for f in files])
           for n, files in sounds.items()}
    (OUT / "sounds.json").write_text(json.dumps(out, indent=2) + "\n")

if __name__ == "__main__":
    main()
