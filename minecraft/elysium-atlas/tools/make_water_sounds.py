"""Cuts the creek sounds out of recordings of real water: python3 make_water_sounds.py CACHE_DIR

Each take is the steadiest stretch of a recording, freed of rumble, evened out where the water swells, and
crossfaded into itself so it repeats without a seam. All takes come out equally loud; how loud water is in the
game is up to CreekSounds. One channel only, because Minecraft only places mono sounds in the world, and because
adding up two microphones makes water sound hollow. Needs numpy, scipy, curl and ffmpeg.

All recordings are CC0 (public domain) from https://freesound.org/s/NUMBER, checked 2026-12-26. The site's
high-quality previews are used, as its originals need an account.
"""
import pathlib
import re
import subprocess
import sys

import numpy as np
from scipy.ndimage import gaussian_filter1d
from scipy.signal import butter, sosfiltfilt

RATE = 44100
OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/sounds/water"
FADE = 3          # seconds over which a loop's end runs into its start
LOUDNESS = -24    # LUFS

# take: (preview address, author, what it is, seconds to keep). Unlike lengths, so neighbours never come round together.
TAKES = {
    "river0": ("828/828405_10711943", "Sandy-Ogilvie", "gentle stream above a waterfall", 31),
    "river1": ("510/510058_11146726", "nvisiblesound", "gently flowing water, Panther Creek", 29),
    "river2": ("432/432797_1485007", "lohmann333", "medium rapids, softly gurgling", 23),
    "creek0": ("342/342194_6110723", "nervousneal", "creek with large rocks in the woods", 30),
    "creek1": ("642/642774_457982", "nicoproson", "mid size river from the bank, small rapids", 27),
    "creek2": ("826/826443_12262933", "RealSquink", "small stream bubbling down a mountain", 25),
    "rapids0": ("454/454154_612689", "kyles", "river rapids, close", 31),
    "rapids1": ("414/414905_428137", "DanGasior", "rapid, wide mountain river", 28),
    "rapids2": ("615/615248_6371307", "Fenodyrie", "stream running noisily over stones, Sweden", 26),
    "cascade0": ("698/698306_9250976", "Nox_Sound", "small waterfall, close", 29),
    "cascade1": ("660/660251_11673893", "Tom_Kaszuba", "small waterfall flowing into a river", 26),
    "waterfall0": ("660/660257_11673893", "Tom_Kaszuba", "waterfall, close", 25),
    "waterfall1": ("555/555458_12400492", "snds_good", "waterfall in Gortin Glen in winter, close", 27),
    "waterfall2": ("463/463265_1535323", "Julien_Matthey", "medium waterfall", 31),
}


def load(cache, preview):
    file = cache / (preview.split("/")[1].split("_")[0] + ".mp3")
    if not file.exists():
        subprocess.run(["curl", "-sfL", "-o", file, f"https://cdn.freesound.org/previews/{preview}-hq.mp3"], check=True)
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", file, "-af", "pan=mono|c0=c0", "-ar", str(RATE), "-f", "f32le", "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, np.float32).astype(float)


def steadiest(x, seconds):
    """Where the stretch starts whose tenth-second loudness strays least, in level and in brightness."""
    w = RATE // 10
    y = x[:len(x) // w * w].reshape(-1, w)
    power = np.abs(np.fft.rfft(y * np.hanning(w), axis=1)) ** 2 + 1e-12
    bands = 10 * np.log10(np.stack([power[:, a:b].sum(1) for a, b in ((8, 40), (40, 150), (150, 400), (400, 1000))], 1))
    n = seconds * 10
    # half a second off either end: recordings are often faded or bumped there
    starts = range(5, max(6, len(bands) - n - 5), 5)
    return min(starts, key=lambda s: np.abs(bands[s:s + n] - np.median(bands[s:s + n], 0)).max(1).mean()
               + 0.2 * np.abs(bands[s:s + n] - np.median(bands[s:s + n], 0)).max()) * w


def loop(x, seconds):
    x = sosfiltfilt(butter(2, 70, "highpass", fs=RATE, output="sos"), x)
    start, n, fade = steadiest(x, seconds + FADE), seconds * RATE, FADE * RATE
    x = x[start:start + n + fade]
    assert len(x) == n + fade, "the recording is too short"
    # Even out slow swells; the game adds its own.
    w = RATE // 20
    power = gaussian_filter1d((x[:len(x) // w * w].reshape(-1, w) ** 2).mean(1), 15, mode="nearest")
    level = np.sqrt(np.interp(np.arange(len(x)), (np.arange(len(power)) + 0.5) * w, power))
    x = x * (np.median(level) / level)
    t = np.linspace(0, np.pi / 2, fade)
    head = x[:fade] * np.sin(t) + x[n:] * np.cos(t)
    return np.concatenate([head, x[fade:n]])


def loudness(x):
    log = subprocess.run(["ffmpeg", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-", "-af", "ebur128", "-f", "null", "-"],
                         input=x.astype("<f4").tobytes(), capture_output=True, check=True).stderr.decode()
    return float(re.findall(r"I:\s+(-?[\d.]+) LUFS", log)[-1])


def main():
    cache = pathlib.Path(sys.argv[1])
    cache.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    for name, (preview, _, _, seconds) in TAKES.items():
        x = loop(load(cache, preview), seconds)
        x *= 10 ** ((LOUDNESS - loudness(x)) / 20)
        peak = np.abs(x).max()
        assert peak < 1, f"{name} clips: {peak:.2f}"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                        "-c:a", "libvorbis", "-q:a", "4", OUT / f"{name}.ogg"], input=x.astype("<f4").tobytes(), check=True)
        print(f"{name}: {seconds} s, peak {peak:.2f}, seam {abs(x[0] - x[-1]) / x.std():.2f}")


if __name__ == "__main__":
    main()
