"""Synthesise the slag terraces' sounds (no samples used). Needs numpy and ffmpeg.

    python3 bake/bake_slag_sounds.py

Only noise and struck-metal partials: nothing here has a steady pitch in the range of a voice.
"""
import json
import pathlib
import subprocess

import numpy as np

RATE = 44100
ASSETS = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/elysium_atlas"
OUT = ASSETS / "sounds/slag_terraces"


def write(name, wave, peak):
    wave = wave / np.abs(wave).max() * peak
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "3", str(OUT / f"{name}.ogg")],
                   input=wave.astype(np.float32).tobytes(), check=True)


def time(seconds):
    return np.arange(int(RATE * seconds)) / RATE


def band_noise(rng, n, low, high):
    """Noise with a soft-edged band; periodic, so it loops."""
    spectrum = np.fft.rfft(rng.standard_normal(n))
    f = np.fft.rfftfreq(n, 1 / RATE)
    spectrum *= np.exp(-((f - (low + high) / 2) / ((high - low) / 2)) ** 4)
    out = np.fft.irfft(spectrum, n)
    return out / np.abs(out).max()


def echo(wave, taps):
    out = wave.copy()
    for delay, gain in taps:
        d = int(delay * RATE)
        out[d:] += gain * wave[:-d]
    return out


def strike(rng, hz, seconds, damping):
    """A struck plate: partials that do not line up, each dying at its own rate."""
    t = time(seconds)
    out = sum(a * np.sin(2 * np.pi * hz * k * t + rng.uniform(0, 6)) * np.exp(-t * damping * d)
              for k, a, d in ((1.0, 1.0, 1.0), (1.47, 0.7, 1.3), (2.09, 0.6, 1.7), (2.56, 0.45, 2.2), (3.89, 0.3, 3.0)))
    return out * np.minimum(1, t / 0.002) * np.minimum(1, (seconds - t) / 0.1)


def loop(rng):
    """Twenty-four seconds that join end to start: a furnace under the ground, gas escaping, coals cracking."""
    length = 24.0
    t = time(length)
    n = len(t)
    roll = 0.7 + 0.3 * np.sin(2 * np.pi * 2 * t / length) * np.sin(2 * np.pi * 5 * t / length + 1)
    out = 1.0 * band_noise(rng, n, 22, 75) * roll
    out += 0.35 * band_noise(rng, n, 60, 240) * (0.6 + 0.4 * np.sin(2 * np.pi * 3 * t / length + 2))
    hiss = np.clip(np.sin(2 * np.pi * 4 * t / length + 0.7), 0, None) ** 4
    out += 0.16 * band_noise(rng, n, 2500, 7000) * hiss
    for _ in range(260):                                        # crackle
        at = rng.integers(0, n)
        k = rng.integers(60, 500)
        grain = rng.standard_normal(k) * np.exp(-np.arange(k) / (k / 5))
        out[(at + np.arange(k)) % n] += grain * rng.uniform(0.02, 0.1)
    return out


def tick(rng):
    """Metal shrinking as it cools: a few sharp pings."""
    out = np.zeros(int(RATE * 2.5))
    start = 0.0
    for _ in range(rng.integers(2, 6)):
        note = strike(rng, rng.uniform(1900, 3600), 0.35, 16)
        at = int(start * RATE)
        out[at:at + len(note)] += note * rng.uniform(0.3, 1.0)
        start += rng.uniform(0.08, 0.4)
    return echo(out, ((0.19, 0.3), (0.37, 0.15)))


def clank(rng):
    """Something heavy settling a long way off."""
    out = np.zeros(int(RATE * 5.0))
    note = strike(rng, rng.uniform(62, 96), 3.0, 1.6)
    out[:len(note)] += note
    low = band_noise(rng, len(note), 40, 400) * np.exp(-time(3.0) * 9)
    out[:len(note)] += 1.5 * low
    return echo(out, ((0.31, 0.45), (0.74, 0.3), (1.3, 0.18)))


def crumble(rng):
    """A spill of loose slag down a face."""
    t = time(2.4)
    out = np.zeros_like(t)
    for _ in range(int(rng.integers(90, 160))):
        at = int(abs(rng.normal(0.5, 0.45)) % 2.2 * RATE)
        k = int(rng.integers(150, 1400))
        grain = band_noise(rng, k, 300, rng.uniform(1500, 5000)) * np.exp(-np.arange(k) / (k / 4))
        out[at:at + k] += grain * rng.uniform(0.1, 1.0) * np.exp(-at / RATE * 1.4)
    return out


def blow(rng):
    """A vent opening up: a low thud and a long rush of gas."""
    t = time(3.2)
    rush = band_noise(rng, len(t), 300, 2600) * np.minimum(1, t / 0.25) * np.exp(-t * 0.9)
    roar = band_noise(rng, len(t), 40, 220) * np.minimum(1, t / 0.08) * np.exp(-t * 1.4)
    return (rush + 1.2 * roar) * np.minimum(1, (3.2 - t) / 0.6)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    rng = np.random.default_rng(2612)
    write("loop", loop(rng), 0.4)
    cooling = []
    for i in range(3):
        for name, make, peak in (("tick", tick, 0.35), ("clank", clank, 0.45), ("crumble", crumble, 0.4)):
            write(f"{name}{i}", make(rng), peak)
            cooling.append(f"{name}{i}")
    for i in range(3):
        write(f"blow{i}", blow(rng), 0.6)
    path = ASSETS / "sounds.json"
    sounds = json.loads(path.read_text()) if path.exists() else {}
    ref = lambda n: f"elysium_atlas:slag_terraces/{n}"
    sounds["ambient.slag.loop"] = {"sounds": [{"name": ref("loop"), "stream": True}]}
    sounds["ambient.slag.cooling"] = {"sounds": [{"name": ref(n), "attenuation_distance": 24} for n in cooling]}
    sounds["block.slag_vent.blow"] = {"subtitle": "subtitles.elysium_atlas.slag_vent", "sounds": [ref(f"blow{i}") for i in range(3)]}
    path.write_text(json.dumps(sounds, indent=2) + "\n")
    lang = ASSETS / "lang/en_us.json"
    names = json.loads(lang.read_text())
    names["subtitles.elysium_atlas.slag_vent"] = "Vent blows"
    lang.write_text(json.dumps(names, indent=2, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
