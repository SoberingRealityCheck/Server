"""Synthesises the ruin and grit sounds (our own, no samples): python3 make_sounds.py

Nothing here may pass for a voice (the owner's rule): no long held tone, no gliding pitch and no fast regular pulse,
which is what vocal cords make. So everything is separate knocks, cracks and grains: timber splits in a few uneven
snaps, steel shifts with dull inharmonic bangs that ring down, rubble is a shower of small impacts. Every variant
draws its own values from ranges, and each gets a tail of decaying noise so it sounds far off among walls. Mono,
because Minecraft only places mono sounds in the world. Needs numpy and ffmpeg. Seeded, so a rebuild gives the same
files.
"""
import pathlib, subprocess
import numpy as np

RATE = 44100
OUT = pathlib.Path(__file__).resolve().parent.parent / "src/main/resources/assets/elysium_soundscape/sounds"


def span(rng, low, high):
    return low * (high / low) ** rng.random()


def shaped_noise(rng, n, low, high, tilt=0.0):
    f = np.fft.rfftfreq(n, 1 / RATE)
    f[0] = 1
    shape = f ** -tilt / (1 + (low / f) ** 4) / (1 + (f / high) ** 4)
    x = np.fft.irfft(shape * np.exp(2j * np.pi * rng.random(len(f))), n)
    return x / x.std()


def wander(rng, n, per_second):
    """A smooth random curve in -1..1 that changes about per_second times a second."""
    knots = max(int(n / RATE * per_second), 1) + 3
    t = np.linspace(0, knots - 3, n)
    k, i = rng.uniform(-1, 1, knots), t.astype(int)
    u = t - i
    u = u * u * (3 - 2 * u)
    return k[i] * (1 - u) + k[i + 1] * u


def convolve(x, ir):
    n = len(x) + len(ir) - 1
    size = 1 << n.bit_length()
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(ir, size), size)[:n]


def ring(rng, x, base, ratios, decay):
    """x through a struck object: damped sines at base * ratio."""
    t = np.arange(int(RATE * decay * 4)) / RATE
    ir = sum(rng.uniform(0.3, 1) / (1 + k * 0.4) * np.exp(-t / (decay / (1 + k * 0.5))) *
             np.sin(2 * np.pi * base * r * rng.uniform(0.97, 1.03) * t) for k, r in enumerate(ratios))
    return convolve(x, ir)


def distance(rng, x, tail, wet, top):
    """A tail of dull decaying noise after a short gap, and the highs taken off: far away, between walls."""
    n = int(RATE * tail)
    ir = shaped_noise(rng, n, 80, top, 0.3) * np.exp(-np.arange(n) / RATE / (tail / 5))
    ir[: int(RATE * rng.uniform(0.02, 0.07))] = 0
    ir /= np.sqrt((ir ** 2).sum())
    y = convolve(x, ir) * wet
    y[: len(x)] += x
    f = np.fft.rfftfreq(len(y), 1 / RATE)
    return np.fft.irfft(np.fft.rfft(y) / (1 + (f / (top * 1.6)) ** 4) / (1 + (45 / np.maximum(f, 1)) ** 4), len(y))


def knocks(rng, seconds, count, length, low, high):
    """A few short bursts of noise at uneven times, far enough apart to be heard one by one."""
    n = int(RATE * seconds)
    x = np.zeros(n)
    at = 0.0
    for _ in range(count):
        i, m = int(at * RATE), int(RATE * span(rng, *length))
        if i + m >= n:
            break
        x[i:i + m] += shaped_noise(rng, m, low, high) * np.exp(-np.arange(m) / (m / 5)) * span(rng, 0.25, 1)
        at += span(rng, 0.09, 0.6)
    return x


def creak(rng):                                          # a timber splitting under weight
    x = knocks(rng, span(rng, 0.8, 2.0), rng.integers(2, 7), (0.006, 0.03), 300, span(rng, 2500, 5000))
    x = ring(rng, x, span(rng, 190, 420), [1, 2.3, 3.9, 5.4], span(rng, 0.008, 0.018))
    return distance(rng, x / abs(x).max(), span(rng, 1.0, 2.0), rng.uniform(0.25, 0.5), span(rng, 2500, 4500))


def groan(rng):                                          # a steel frame shifting: one to three dull bangs
    x = knocks(rng, span(rng, 1.5, 2.5), rng.integers(1, 4), (0.01, 0.05), 60, span(rng, 900, 2500))
    x = ring(rng, x, span(rng, 90, 210), [1, 1.47, 2.09, 2.56, 3.39, 4.08], span(rng, 0.2, 0.5))
    return distance(rng, x / abs(x).max(), span(rng, 2.5, 4.0), rng.uniform(0.4, 0.7), span(rng, 1800, 3500))


def clatter(rng):                                        # something loose knocking: a few bounces, closer each time
    n = int(RATE * 1.6)
    x = np.zeros(n)
    at, gap, level = 0.0, span(rng, 0.14, 0.45), 1.0
    for _ in range(rng.integers(2, 7)):
        i = int(at * RATE)
        if i >= n - 200:
            break
        x[i:i + 120] += shaped_noise(rng, 120, 500, 6000) * np.hanning(120) * level
        at, gap, level = at + gap, gap * rng.uniform(0.55, 0.85), level * rng.uniform(0.5, 0.8)
    x = ring(rng, x, span(rng, 240, 900), [1, 1.71, 2.9, 4.2], span(rng, 0.05, 0.22))
    return distance(rng, x / abs(x).max(), span(rng, 1.5, 3.0), rng.uniform(0.35, 0.7), span(rng, 2500, 5000))


def rubble(rng):                                         # masonry coming loose and settling
    seconds = span(rng, 1.0, 3.2)
    n = int(RATE * seconds)
    x = np.zeros(n + RATE)
    for _ in range(int(seconds * span(rng, 18, 60))):
        when = rng.beta(1.3, 3)                          # thick at the start, a few stragglers
        m = int(RATE * span(rng, 0.004, 0.035))
        i = int(when * n)
        grain = shaped_noise(rng, m, span(rng, 120, 900), span(rng, 1200, 5000)) * np.exp(-np.arange(m) / (m / 5))
        x[i:i + m] += grain * rng.uniform(0.05, 1) ** 2 * (1.2 - when)
    thud = shaped_noise(rng, n, 30, 160) * np.exp(-np.arange(n) / RATE / (seconds / 6))
    x[:n] += thud * 0.12
    return distance(rng, x / abs(x).max(), span(rng, 1.2, 2.5), rng.uniform(0.2, 0.45), span(rng, 3000, 5500))


def frames(rng):                                         # wind through the empty grid of a gutted building
    seconds = span(rng, 10, 16)
    n = int(RATE * seconds)
    t = np.arange(n) / RATE
    f = np.fft.rfftfreq(n, 1 / RATE)
    gust = 0.6 + 0.4 * wander(rng, n, 0.25)
    x = np.zeros(n)
    # many openings at once, each a fixed narrow band of the same wind: pitches never move and are not in tune with
    # each other, and each comes and goes on its own, so there is no melody and no vowel
    for base in np.geomspace(150, 1600, rng.integers(9, 14)):
        pitch, width = base * rng.uniform(0.9, 1.1), base * rng.uniform(0.008, 0.02)
        band = np.fft.irfft(np.exp(-0.5 * ((f - pitch) / width) ** 2 + 2j * np.pi * rng.random(len(f))), n)
        x += band / band.std() * np.clip(0.3 + wander(rng, n, 0.35), 0, 1) * (150 / base) ** 0.35
    x = x / x.std() + shaped_noise(rng, n, 200, 2500, 0.6) * 0.6            # the air itself
    x *= gust * np.minimum(1, t / (seconds * 0.3)) * np.minimum(1, (seconds - t) / (seconds * 0.35))
    return distance(rng, x / abs(x).max(), 2.0, 0.35, 2800)


def grit(rng):                                           # sand ticking over the ground: many tiny grains
    seconds = span(rng, 2.5, 5)
    n = int(RATE * seconds)
    env = np.sin(np.pi * np.linspace(0, 1, n) ** rng.uniform(0.6, 1.2)) ** 2
    grains = np.zeros(n)
    at = rng.integers(0, n, int(seconds * span(rng, 400, 900)))
    np.add.at(grains, at, rng.uniform(-1, 1, len(at)) * rng.uniform(0, 1, len(at)) ** 3)
    grains = convolve(grains, shaped_noise(rng, 90, span(rng, 1800, 3000), 8000) * np.hanning(90))[:n]
    hiss = shaped_noise(rng, n, 3000, span(rng, 6000, 9000), 0.2)
    return (grains / grains.std() + hiss * 0.25) * env * (1 + 0.5 * wander(rng, n, 7))


# kind: (maker, variants, loudness of the loudest 400 ms in dB RMS)
KINDS = {"creak": (creak, 6, -19), "groan": (groan, 6, -18), "clatter": (clatter, 5, -21),
         "rubble": (rubble, 5, -20),
         "frames": (frames, 5, -27), "grit": (grit, 4, -27)}


def save(name, x, loud_db):
    w = int(RATE * 0.4)
    power = np.convolve(x ** 2, np.ones(w) / w, "valid") if len(x) > w else np.array([np.mean(x ** 2)])
    x = x * (10 ** (loud_db / 20) / np.sqrt(power.max()))
    x *= min(1, 0.89 / abs(x).max())                     # peaks under -1 dBFS
    quiet = np.nonzero(abs(x) > 10 ** (-60 / 20))[0]
    x = x[: quiet[-1] + 1]
    x[-2000:] *= np.linspace(1, 0, 2000)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-",
                    "-c:a", "libvorbis", "-q:a", "4", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                    str(OUT / f"{name}.ogg")], input=(x * 32767).astype("<i2").tobytes(), check=True)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for k, (kind, (make, count, loud)) in enumerate(KINDS.items()):
        for i in range(count):
            save(f"{kind}{i}", make(np.random.default_rng([k, i, 7])), loud)
