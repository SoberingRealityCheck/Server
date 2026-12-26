"""Synthesises the creek sounds (our own, no samples): python3 make_water_sounds.py

Running water is mostly ringing air bubbles, each a short sine that rises in pitch as it surfaces, over a bed of
noise. All loops are periodic by construction (noise from a spectrum, bubbles wrapped round the end), so they
repeat without a seam. Mono, because Minecraft only places mono sounds in the world. Needs numpy and ffmpeg.
"""
import pathlib, subprocess
import numpy as np

RATE = 44100
OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_atlas/sounds/water"


def noise(rng, seconds, low, high, tilt):
    """Looping noise between two frequencies, falling off as frequency^-tilt."""
    n = RATE * seconds
    f = np.fft.rfftfreq(n, 1 / RATE)
    f[0] = 1
    shape = f ** -tilt / (1 + (low / f) ** 4) / (1 + (f / high) ** 4)
    x = np.fft.irfft(shape * np.exp(2j * np.pi * rng.random(len(f))), n)
    return x / x.std()


def bubbles(rng, seconds, per_second, low, high, ring):
    n = RATE * seconds
    x = np.zeros(n)
    for _ in range(int(per_second * seconds)):
        f = low * (high / low) ** rng.random()
        tau = ring * (600 / f) ** 0.5 * rng.uniform(0.6, 1.4)
        t = np.arange(int(5 * tau * RATE)) / RATE
        phase = 2 * np.pi * f * (t + rng.uniform(1, 4) * t * t)          # rising pitch: the "plip"
        x[(rng.integers(n) + np.arange(len(t))) % n] += (
            rng.uniform(0.1, 1) ** 2 * np.sin(phase) * np.exp(-t / tau) * np.minimum(1, t / 0.002))
    return x / x.std()


def swell(rng, seconds, depth):
    s = noise(rng, seconds, 0.2, 3, 0.5)
    return 1 + depth * np.tanh(s)


def save(name, x, rms_db, quality=8):
    x = x * (10 ** (rms_db / 20) / x.std())                               # gain only: no limiter, the plips keep their peaks
    assert abs(x).max() < 0.95, f"{name} would clip at {rms_db} dB"
    pcm = (x * 32767).astype("<i2").tobytes()
    OUT.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", str(quality), str(OUT / f"{name}.ogg")], input=pcm, check=True)


rng = np.random.default_rng(1)
# Two sounds with their own character, so they can be told apart where a creek runs into a fall:
#   stream    - sparse, higher, separate plips over very little hiss: light and tinkling
#   waterfall - a deep steady roar with a mass of small splashes under it
# Each is two layers of unlike lengths (no common factor), played together: the pair only lines up again after many
# minutes, so no run of plips comes round with the same background twice.
save("stream", bubbles(rng, 37, 55, 500, 2400, 0.016) * swell(rng, 37, 0.3), -21)
save("stream_bed", noise(rng, 23, 1200, 4500, 0.7), -36, 6)
save("waterfall", bubbles(rng, 29, 700, 180, 1800, 0.006), -25)
save("waterfall_bed", noise(rng, 19, 60, 2600, 0.9) * swell(rng, 19, 0.1), -19, 6)
