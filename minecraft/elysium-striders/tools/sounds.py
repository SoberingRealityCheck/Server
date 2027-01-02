#!/usr/bin/env python3
"""Makes the strider's voice and footfalls from recordings of whales, a seal, bison, mud pots and steam vents.

usage: sounds.py [CACHE_DIR]      needs ffmpeg, numpy and scipy, and downloads the recordings once

All recordings are the National Park Service's own, public domain (see CREDITS.md). Chains and lanterns are the game's own sounds, by name.
"""
import json, os, subprocess, sys, urllib.request
import numpy as np
from scipy import signal

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../src/main/resources/assets/elysium_striders")
CACHE = sys.argv[1] if len(sys.argv) > 1 else "/tmp/strider-sounds"
RATE = 44100
YELL, GLBA = "https://www.nps.gov/nps-audiovideo/legacy/mp3/imr/avElement/yell-", "https://www.nps.gov/nps-audiovideo/audiovideo/"
SOURCES = {
    "whale": GLBA + "cde82ded-68b8-4c67-b6c3-9ab190908357.mp3", "seal": GLBA + "c014d5aa-ed06-4d04-9f12-517fd2041065.mp3",
    "bison": YELL + "YELLMM8K2005918Bison.mp3", "pots": YELL + "YELLArtistPaintPots141124.mp3", "fountain": YELL + "FountainPaintPot.mp3",
    "cave": YELL + "DragonsMouth.mp3", "steam": YELL + "NorrisBlackGrowler.mp3",
}
rng = np.random.default_rng(26)
tapes = {}


def tape(name):
    if name not in tapes:
        path = os.path.join(CACHE, name + ".mp3")
        if not os.path.exists(path):
            os.makedirs(CACHE, exist_ok=True)
            with urllib.request.urlopen(urllib.request.Request(SOURCES[name], headers={"User-Agent": "Mozilla/5.0"})) as r: data = r.read()
            with open(path, "wb") as f: f.write(data)
        raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-ac", "1", "-ar", str(RATE), "-f", "f32le", "-"], capture_output=True, check=True).stdout
        tapes[name] = np.frombuffer(raw, np.float32).astype(float)
    return tapes[name]


def band(x, lo, hi):
    if lo: x = signal.sosfiltfilt(signal.butter(4, lo, "high", fs=RATE, output="sos"), x)
    return signal.sosfiltfilt(signal.butter(4, hi, "low", fs=RATE, output="sos"), x) if hi else x


def clean(x, over=2.0):
    """Takes the steady hiss of the recording out, which would give a call away as a clip."""
    _, _, z = signal.stft(x, RATE, nperseg=4096)
    floor = np.percentile(np.abs(z), 25, axis=1, keepdims=True)
    gain = np.clip((np.abs(z) - over * floor) / (np.abs(z) + 1e-9), 0.02, 1)
    return signal.istft(z * signal.medfilt2d(gain, (3, 5)), RATE, nperseg=4096)[1]


def fade(x, a, b):
    x = x.copy(); a, b = min(int(a * RATE), len(x) // 2), min(int(b * RATE), len(x) // 2)
    x[:a] *= np.sin(np.linspace(0, np.pi / 2, a)) ** 2; x[-b:] *= np.cos(np.linspace(0, np.pi / 2, b)) ** 2
    return x


def slow(x, by):
    """A bigger chest: the tape run slower, lower and longer."""
    return np.interp(np.arange(0, len(x) - 1, by), np.arange(len(x)), x)


def prompt(x):
    """From where it starts to sound."""
    return x[max(0, int(np.argmax(np.abs(x) > .25 * np.abs(x).max())) - 400):]


def cut(name, a, b): return tape(name)[int(a * RATE):int(b * RATE)]
def level(x, peak): return x * peak / (np.abs(x).max() + 1e-9)


def mix(*parts):
    """parts: (sound, start in seconds, loudness)"""
    out = np.zeros(max(int(at * RATE) + len(x) for x, at, _ in parts))
    for x, at, loud in parts: out[int(at * RATE):int(at * RATE) + len(x)] += level(x, loud)
    return out


def chest(x, size=1.0):
    """The body of the animal ringing with it."""
    out = x.copy()
    for ms, much in ((11, .35), (19, .28), (31, .2), (47, .14)):
        d = int(ms * size * RATE / 1000); out[d:] += x[:-d] * much
    return band(out, 32, 2600)


def pops(name, n):
    """The n clearest single bubbles of a recording."""
    x = band(tape(name), 60, None)
    e = signal.sosfiltfilt(signal.butter(2, 30, fs=RATE, output="sos"), np.abs(x))
    at, _ = signal.find_peaks(e, distance=int(.45 * RATE), prominence=np.percentile(e, 97))
    at = at[(at > RATE) & (at < len(x) - RATE)]
    at = at[np.argsort(-e[at])][:n]
    return [fade(x[i - int(.05 * RATE):i + int(.3 * RATE)], .01, .18) for i in at]


def main():
    takes = {}
    call = clean(band(cut("whale", 1.0, 5.6), 300, 3000), 2.5)
    roars = [clean(band(cut("seal", 10.1, 13.9), 60, 900), 1.6), clean(band(cut("seal", 6.15, 9.2), 60, 900), 1.6)]
    hums = []
    # A long, low breath of a hum with the whale's rising call somewhere over it; each take at its own pace.
    for i, (v, w, at, loud) in enumerate(((.34, .55, .8, .5), (.29, .62, .3, .3), (.38, .5, 1.6, .55), (.42, .58, .2, .4), (.31, .47, 2.2, .22))):
        voice, under = slow(call, v)[: int(7.5 * RATE)], slow(roars[i % 2], w)[: int(7 * RATE)]
        hums.append(chest(mix((fade(under, 1.2, 2.2), 0, .55), (fade(voice, 1.0, 2.6), at, loud)), 1 + .1 * i))
    takes["hum"] = [fade(x, .4, 1.5) for x in hums]
    bubbles = pops("pots", 30) + pops("fountain", 24)
    def boil(seconds, each, by=(.4, .8)):
        t, parts = 0.05, []
        while t < seconds:
            b = bubbles[rng.integers(len(bubbles))]
            parts.append((slow(b, rng.uniform(*by)), t, rng.uniform(.25, 1))); t += rng.exponential(each) + .03
        return mix(*parts)
    grunts = [clean(cut("bison", a, b), 1.5) for a, b in ((20.4, 21.9), (22.9, 25.0), (25.9, 28.1), (9.6, 11.1))]
    takes["seethe"] = [fade(mix((boil(3.2, .16), 0, .8), (fade(band(cut("cave", 20 + 9 * i, 24 + 9 * i), 40, 900), .6, 1.2), 0, .35),
                                (chest(fade(slow(grunts[i], .5), .5, 1.2)), .5, .45)), .15, .9) for i in range(4)]
    takes["hurt"] = [chest(fade(slow(prompt(g), v), .02, .6), 1.2) for g, v in ((grunts[0], .68), (grunts[1], .72), (grunts[3], .62))]
    takes["death"] = [fade(mix((chest(slow(fade(roars[0], .1, 1.5), .42), 1.4), 0, .9), (slow(call, .25)[: int(6 * RATE)], 1, .3)), .1, 4)]
    steam = tape("steam")
    def hiss(a, seconds, die):
        x = band(steam[int(a * RATE):int((a + seconds) * RATE)], 500, 11000)
        return fade(x * np.exp(-np.arange(len(x)) / RATE / die), .02, .5)
    # The boil goes under the steam, slows, stops; then the first calm breath.
    dying = boil(2.6, .09); dying *= np.linspace(1, 0, len(dying)) ** 1.5
    takes["quench"] = [fade(mix((hiss(6, 5, 1.3), 0, .85), (dying, 0, .7), (fade(hums[3], 1.5, 2), 2.6, .55)), .01, 2)]
    takes["hiss"] = [hiss(a, 1.1, .28) for a in (8, 14, 20)]
    def thud(v, hi): return band(slow(bubbles[rng.integers(12)], v), 28, hi)
    takes["plunge"] = [fade(mix((thud(.22, 320), 0, 1), (boil(.8, .11, (.3, .6)), .12, .5)), .005, .4) for _ in range(5)]
    takes["draw"] = [fade(mix((boil(.5, .07, (.45, 1.0)), 0, .8), (slow(bubbles[rng.integers(20)], .35), .15, .6)), .01, .35) for _ in range(4)]
    takes["tread"] = [fade(thud(.2, 240), .003, .3) for _ in range(4)]

    os.makedirs(OUT + "/sounds", exist_ok=True)
    loud = {"hum": .8, "seethe": .75, "hiss": .6, "tread": .9}
    sheet = {}
    for name, xs in takes.items():
        for i, x in enumerate(xs):
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "3", "-map_metadata", "-1", "-fflags", "+bitexact",
                            f"{OUT}/sounds/{name}{i}.ogg"], input=level(x, loud.get(name, .85)).astype(np.float32).tobytes(), check=True)
        sheet[name] = {"subtitle": f"subtitles.elysium_striders.{name}", "sounds": [f"elysium_striders:{name}{i}" for i in range(len(xs))]}
    sheet["climb"] = {"subtitle": "subtitles.elysium_striders.climb", "sounds": [{"name": "minecraft:block.chain.step", "type": "event", "volume": 1.0}]}
    sheet["dress"] = {"subtitle": "subtitles.elysium_striders.dress", "sounds": [{"name": "minecraft:block.chain.place", "type": "event"}]}
    with open(OUT + "/sounds.json", "w") as f: json.dump(sheet, f, indent=2); f.write("\n")


if __name__ == "__main__": main()
