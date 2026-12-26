"""Synthesise the spore fields' sounds (no samples used). Needs numpy and ffmpeg.

    python3 bake/bake_spore_sounds.py
"""
import json
import pathlib
import subprocess

import numpy as np

RATE = 44100
ASSETS = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_atlas"
OUT = ASSETS / "sounds/spore_field"


def write(name, wave, peak):
    wave = wave / np.abs(wave).max() * peak
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "3", str(OUT / f"{name}.ogg")],
                   input=wave.astype(np.float32).tobytes(), check=True)


def time(seconds):
    return np.arange(int(RATE * seconds)) / RATE


def band_noise(rng, n, low, high):
    spectrum = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / RATE)
    spectrum *= np.exp(-((f - (low + high) / 2) / ((high - low) / 2)) ** 2)
    out = np.fft.irfft(spectrum, n)
    return out / np.abs(out).max()


def loop(rng):
    """Twenty seconds that join end to start: every partial and swell makes a whole number of cycles."""
    length = 20.0
    t = time(length)
    out = np.zeros_like(t)
    for hz, level, swells, phase in ((55, 1.0, 3, 0.0), (82.5, 0.5, 2, 2.1), (110.25, 0.3, 5, 4.0), (165.0, 0.12, 4, 1.2)):
        hz = round(hz * length) / length
        out += level * np.sin(2 * np.pi * hz * t + phase) * (0.65 + 0.35 * np.sin(2 * np.pi * swells * t / length + phase))
    # slow breaths of air through gills (FFT filtering keeps the noise periodic)
    breath = np.clip(np.sin(2 * np.pi * 3 * t / length), 0, None) ** 2
    out += 1.4 * band_noise(rng, len(t), 250, 700) * breath + 0.25 * band_noise(rng, len(t), 1800, 3200) * breath ** 2
    return out


def chime(rng, root):
    """A few glassy drops from a pentatonic set, each with a long soft tail."""
    out = np.zeros(int(RATE * 4.5))
    start = 0.0
    for _ in range(rng.integers(2, 6)):
        hz = root * 2 ** (rng.choice([0, 2, 4, 7, 9, 12, 14]) / 12)
        t = time(2.2)
        note = sum(a * np.sin(2 * np.pi * hz * k * t) * np.exp(-t * d) for k, a, d in ((1, 1, 2.6), (2.76, 0.35, 5), (5.4, 0.12, 9)))
        note *= np.minimum(1, t / 0.006) * np.minimum(1, (2.2 - t) / 0.2)
        at = int(start * RATE)
        out[at:at + len(t)] += note * rng.uniform(0.5, 1.0)
        start += rng.uniform(0.12, 0.45)
    for delay, gain in ((0.23, 0.35), (0.41, 0.22), (0.67, 0.13)):      # the vault answers
        d = int(delay * RATE)
        out[d:] += gain * out[:-d].copy()
    return out


def burst(rng):
    """A soft heavy whump, then the hiss of spores."""
    t = time(1.4)
    thump = np.sin(2 * np.pi * np.cumsum(140 * np.exp(-t * 7) + 45) / RATE) * np.exp(-t * 8)
    hiss = band_noise(rng, len(t), 900, 4200) * np.exp(-t * 3.2) * np.minimum(1, t / 0.03)
    return (thump + 0.55 * hiss) * np.minimum(1, t / 0.004) * np.minimum(1, (1.4 - t) / 0.2)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(1718)
    write("loop", loop(rng), 0.35)
    chimes = []
    for i, root in enumerate((392.0, 440.0, 523.25, 587.33, 659.25)):
        write(f"chime{i}", chime(rng, root), 0.4)
        chimes.append(f"chime{i}")
    for i in range(3):
        write(f"burst{i}", burst(rng), 0.8)
    path = ASSETS / "sounds.json"
    sounds = json.loads(path.read_text()) if path.exists() else {}
    ref = lambda n: f"elysium_atlas:spore_field/{n}"
    sounds["ambient.spore_field.loop"] = {"sounds": [{"name": ref("loop"), "stream": True}]}
    sounds["ambient.spore_field.chime"] = {"sounds": [{"name": ref(n), "attenuation_distance": 24} for n in chimes]}
    sounds["block.launch_puff.burst"] = {"subtitle": "subtitles.elysium_atlas.launch_puff", "sounds": [ref(f"burst{i}") for i in range(3)]}
    path.write_text(json.dumps(sounds, indent=2) + "\n")


if __name__ == "__main__":
    main()
