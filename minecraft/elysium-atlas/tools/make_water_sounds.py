"""Synthesises the creek sounds (our own, no samples): python3 make_water_sounds.py

Running water is mostly ringing air bubbles, each a short sine that rises in pitch as it surfaces, over a bed of
noise. Both loops are periodic by construction (noise from a spectrum, bubbles wrapped round the end), so they
repeat without a seam. Mono, because Minecraft only places mono sounds in the world. Needs numpy and ffmpeg.
"""
import pathlib, subprocess
import numpy as np

RATE, SECONDS = 44100, 12
N = RATE * SECONDS
OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/sounds/water"


def noise(rng, low, high, tilt):
    """Looping noise between two frequencies, falling off as frequency^-tilt."""
    f = np.fft.rfftfreq(N, 1 / RATE)
    f[0] = 1
    shape = f ** -tilt / (1 + (low / f) ** 4) / (1 + (f / high) ** 4)
    x = np.fft.irfft(shape * np.exp(2j * np.pi * rng.random(len(f))), N)
    return x / x.std()


def bubbles(rng, per_second, low, high, ring):
    x = np.zeros(N)
    for _ in range(int(per_second * SECONDS)):
        f = low * (high / low) ** rng.random()
        tau = ring * (600 / f) ** 0.5 * rng.uniform(0.6, 1.4)
        t = np.arange(int(5 * tau * RATE)) / RATE
        phase = 2 * np.pi * f * (t + rng.uniform(1, 4) * t * t)          # rising pitch: the "plip"
        x[(rng.integers(N) + np.arange(len(t))) % N] += (
            rng.uniform(0.1, 1) ** 2 * np.sin(phase) * np.exp(-t / tau) * np.minimum(1, t / 0.002))
    return x / x.std()


def swell(rng, depth):
    s = noise(rng, 0.2, 3, 0.5)
    return 1 + depth * np.tanh(s)


def save(name, x, rms_db):
    x = x * (10 ** (rms_db / 20) / x.std())                               # gain only: no limiter, the plips keep their peaks
    assert abs(x).max() < 0.95, f"{name} would clip at {rms_db} dB"
    pcm = (x * 32767).astype("<i2").tobytes()
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "8", str(OUT / f"{name}.ogg")], input=pcm, check=True)


rng = np.random.default_rng(1)
save("trickle", bubbles(rng, 90, 350, 1800, 0.012) * swell(rng, 0.3) * 0.9 + noise(rng, 500, 3500, 0.7) * 0.28, -20.2)
save("fall", noise(rng, 120, 5000, 0.6) * swell(rng, 0.2) * 0.9 + bubbles(rng, 420, 250, 2500, 0.010) * 0.6, -15.8)
