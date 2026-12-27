#!/usr/bin/env python3
"""Cuts the calls from real recordings into src/main/resources/assets/elysium_moments/sounds and writes sounds.json.

usage: sounds.py [CACHE_DIR]      needs ffmpeg, numpy and scipy, and downloads the recordings once

Elk and one crane: Yellowstone sound library, National Park Service, public domain. The rest: Freesound, CC0 (see CREDITS.md).
"""
import json, os, subprocess, sys, urllib.request
import numpy as np
from scipy import signal

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../src/main/resources/assets/elysium_moments")
CACHE = sys.argv[1] if len(sys.argv) > 1 else "/tmp/moment-sounds"
RATE = 44100
NPS = "https://www.nps.gov/nps-audiovideo/legacy/mp3/imr/avElement/yell-"
FREE = "https://cdn.freesound.org/previews/"
SOURCES = {
    "bugle1": NPS + "ElkBugle1.mp3", "bugle2": NPS + "ElkBugle2.mp3", "bulls": NPS + "YELLElkBullandCows20151018T012.mp3",
    "chorus": NPS + "YELLElkChorus150922T04ms01.mp3", "crane": NPS + "YELLFLBCSACR20075171.mp3",
    "cranes": FREE + "483/483905_2629893-hq.mp3", "pigeons": FREE + "616/616623_97550-hq.mp3",
}
# name of the take: recording, start, end (seconds)
BUGLES = [("bugle1", 2.5, 8.9), ("bugle2", 1.7, 5.6), ("bugle2", 12.4, 16.6), ("bulls", 1.2, 7.6), ("bulls", 16.4, 20.0), ("chorus", 0.9, 4.9), ("chorus", 13.8, 17.7)]
CALLS = [("cranes", 0.0, 1.35), ("cranes", 1.7, 2.95), ("cranes", 3.1, 4.4), ("cranes", 5.4, 6.7), ("cranes", 7.3, 8.8), ("cranes", 9.4, 10.8),
         ("crane", 5.9, 8.6), ("crane", 11.4, 13.0)]
rng = np.random.default_rng(7)


def load(name):
    path = os.path.join(CACHE, name + ".mp3")
    if not os.path.exists(path):
        os.makedirs(CACHE, exist_ok=True)
        with urllib.request.urlopen(urllib.request.Request(SOURCES[name], headers={"User-Agent": "Mozilla/5.0"})) as r, open(path, "wb") as f: f.write(r.read())
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"], capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).astype(float)


def clean(x, low):
    """Drops the rumble and the steady hiss of the recording, which would give the call away as a clip."""
    x = signal.sosfiltfilt(signal.butter(4, low, "high", fs=RATE, output="sos"), x)
    f, t, z = signal.stft(x, RATE, nperseg=2048)
    floor = np.percentile(np.abs(z), 20, axis=1, keepdims=True)
    gain = np.clip((np.abs(z) - 2.2 * floor) / (np.abs(z) + 1e-9), 0.03, 1)
    return signal.istft(z * signal.medfilt2d(gain, (3, 5)), RATE, nperseg=2048)[1]


def cut(x, a, b, fade=0.12):
    x = x[int(a * RATE):int(b * RATE)].copy()
    n = min(int(fade * RATE), len(x) // 3)
    x[:n] *= np.linspace(0, 1, n) ** 2
    x[-n:] *= np.linspace(1, 0, n) ** 2
    return x


def level(x, peak=0.85): return x * peak / np.abs(x).max()


def far(x):
    """The same call over a valley: the highs lost on the way, and a slope answering late."""
    x = signal.sosfilt(signal.butter(2, 2300, "low", fs=RATE, output="sos"), x)
    out = np.zeros(len(x) + int(1.8 * RATE))
    out[:len(x)] = x
    for delay, gain in ((0.19, 0.3), (0.43, 0.24), (0.71, 0.17), (1.12, 0.1)):
        i = int(delay * RATE)
        out[i:i + len(x)] += signal.sosfilt(signal.butter(2, 1500, "low", fs=RATE, output="sos"), x) * gain
    return out


def pitched(x, k): return signal.resample(x, int(len(x) / k))


def scatter(calls, seconds, count, when, loud):
    """Many birds: takes at random times, pitches and distances."""
    out = np.zeros(int((seconds + 3) * RATE))
    for _ in range(count):
        x = pitched(calls[rng.integers(len(calls))], rng.uniform(0.9, 1.12)) * loud * rng.uniform(0.1, 1) ** 1.6
        i = int(when() * RATE)
        n = min(len(x), len(out) - i)
        out[i:i + n] += x[:n]
    return out[:int(seconds * RATE)]


def clack(seed):
    """Two racks of antler meeting: a few hard, dry knocks close together."""
    r = np.random.default_rng(seed)
    t = np.arange(int(0.16 * RATE)) / RATE
    out = np.zeros(int(0.9 * RATE))
    at = 0.0
    for i in range(r.integers(2, 6)):
        x = sum(r.uniform(0.3, 1) * np.sin(2 * np.pi * f * r.uniform(0.92, 1.08) * t) * np.exp(-t * r.uniform(45, 95)) for f in (610, 1130, 1720, 2650, 3900))
        x += r.normal(0, 1, len(t)) * np.exp(-t * 420) * 1.4
        k = int(at * RATE)
        out[k:k + len(t)] += x * (1 if i == 0 else r.uniform(0.25, 0.7))
        at += r.uniform(0.035, 0.16)
    return out


def save(name, x, rate=RATE):
    os.makedirs(os.path.join(OUT, "sounds"), exist_ok=True)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-map_metadata", "-1", "-c:a", "libvorbis",
                    "-q:a", "3", os.path.join(OUT, "sounds", name + ".ogg")], input=level(x).astype(np.float32).tobytes(), check=True)


def main():
    got = {n: load(n) for n in SOURCES}
    events = {}

    def event(name, subtitle, takes):
        for i, x in enumerate(takes): save(f"{name}{i + 1}", x)
        events[name] = {"subtitle": f"subtitles.elysium_moments.{subtitle}", "sounds": [f"elysium_moments:{name}{i + 1}" for i in range(len(takes))]}

    whole = {n: clean(got[n], 330) for n in ("bugle1", "bugle2", "bulls", "chorus")}
    bugles = [level(cut(whole[n], a, b)) for n, a, b in BUGLES]
    event("bugle", "bugle", bugles)
    event("bugle_far", "bugle", [far(x) for x in bugles])
    event("antlers", "antlers", [clack(s) for s in range(5)])
    crane = {n: clean(got[n], 380) for n in ("crane", "cranes")}
    calls = [level(cut(crane[n], a, b, 0.06)) for n, a, b in CALLS]
    event("crane_call", "crane", calls)
    ends = lambda x: cut(x, 0, len(x) / RATE, 1.2)
    event("crane_roost", "cranes", [ends(scatter(calls, 9, 26, lambda: rng.uniform(0, 8.4), 0.6)) for _ in range(3)])
    wings = clean(got["pigeons"], 160)
    low = [pitched(cut(wings, a, a + 2.4, 0.4), k) for a, k in ((0.6, 0.55), (1.8, 0.5), (2.8, 0.6), (3.8, 0.52))]
    beats = scatter(low, 16, 70, lambda: abs(rng.normal(0, 1)) * 3.6 + rng.uniform(0, 1.6) if rng.random() < 0.9 else rng.uniform(0, 12), 0.5)
    voices = scatter(calls, 16, 150, lambda: min(15.5, rng.gamma(2.2, 2.1)), 0.5)
    event("crane_liftoff", "crane_liftoff", [ends(np.concatenate([np.zeros(200), level(beats, 0.6) + level(voices, 0.75)]))])
    with open(os.path.join(OUT, "sounds.json"), "w") as f: json.dump(events, f, indent=1)
    print("wrote", sum(len(e["sounds"]) for e in events.values()), "sounds")


if __name__ == "__main__":
    main()
