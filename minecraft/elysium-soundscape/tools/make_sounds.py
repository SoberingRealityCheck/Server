"""Synthesises the ruin and grit sounds (our own, no samples): python3 make_sounds.py

A creak is friction that sticks and slips: a train of clicks whose rate wanders, ringing the object that is being
strained (a beam rings few, dull modes; sheet steel rings many, long, inharmonic ones). Rubble is a shower of small
impacts, the moan is wind over an opening (narrow noise whose pitch drifts). Every variant draws its own values from
ranges, and each gets a tail of decaying noise so it sounds far off among walls. Mono, because Minecraft only places
mono sounds in the world. Needs numpy and ffmpeg. Seeded, so a rebuild gives the same files.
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


def slips(rng, seconds, rate_low, rate_high):
    """Stick-slip clicks: the rate bends over the creak, each click a little early or late."""
    n = int(RATE * seconds)
    x = np.zeros(n)
    rate = rate_low * (rate_high / rate_low) ** (0.5 + 0.5 * wander(rng, n, 2.5))
    loud = np.clip(0.6 + 0.6 * wander(rng, n, 4), 0, 1) * np.sin(np.pi * np.linspace(0, 1, n)) ** 0.5
    at = 0.0
    while at < n:
        i = int(at)
        x[i] = loud[i] * rng.uniform(0.5, 1)
        at += RATE / rate[i] * rng.uniform(0.85, 1.15)
    return x


def creak(rng):                                          # a timber taking weight
    x = slips(rng, span(rng, 0.6, 2.2), span(rng, 12, 30), span(rng, 60, 130))
    x = ring(rng, x, span(rng, 190, 420), [1, 2.3, 3.9, 5.4], span(rng, 0.012, 0.03))
    return distance(rng, x / abs(x).max(), span(rng, 1.0, 2.0), rng.uniform(0.25, 0.5), span(rng, 2500, 4500))


def groan(rng):                                          # a steel frame or sheet moving
    x = slips(rng, span(rng, 1.8, 4.5), span(rng, 25, 55), span(rng, 90, 210))
    x = ring(rng, x, span(rng, 120, 280), [1, 1.58, 2.31, 3.17, 4.63, 6.1], span(rng, 0.15, 0.45))
    return distance(rng, x / abs(x).max(), span(rng, 2.5, 4.0), rng.uniform(0.5, 0.9), span(rng, 1400, 3000))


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


def moan(rng):                                           # wind across a broken window high up
    seconds = span(rng, 5, 10)
    n = int(RATE * seconds)
    t = np.arange(n) / RATE
    x = np.zeros(n)
    for voice in range(rng.integers(1, 4)):
        base = span(rng, 180, 520) * (1 + 0.5 * voice)
        f = base * 2 ** (wander(rng, n, 0.5) * rng.uniform(0.08, 0.25))
        phase = 2 * np.pi * np.cumsum(f) / RATE
        rough = shaped_noise(rng, n, 1, span(rng, 8, 25))         # multiplies the tone into a narrow band
        x += np.sin(phase) * (1 + 0.6 * np.clip(rough, -2, 2)) * np.clip(0.5 + wander(rng, n, 0.6), 0, 1) / (1 + voice)
    x += shaped_noise(rng, n, 150, 900, 0.5) * 0.08
    x *= np.minimum(1, t / (seconds * 0.3)) * np.minimum(1, (seconds - t) / (seconds * 0.4))
    return distance(rng, x / abs(x).max(), 2.5, 0.5, 2200)


def grit(rng):                                           # a gust carrying sand over the ground
    seconds = span(rng, 2.5, 5)
    n = int(RATE * seconds)
    env = np.sin(np.pi * np.linspace(0, 1, n) ** rng.uniform(0.6, 1.2)) ** 2
    flutter = 1 + 0.5 * wander(rng, n, 7)
    hiss = shaped_noise(rng, n, span(rng, 1500, 2800), span(rng, 6000, 9000), 0.2)
    body = shaped_noise(rng, n, 150, 700, 0.8)
    return (hiss * flutter + body * 0.6) * env


# kind: (maker, variants, loudness of the loudest 400 ms in dB RMS)
KINDS = {"creak": (creak, 6, -19), "groan": (groan, 6, -18), "clatter": (clatter, 5, -21),
         "rubble": (rubble, 5, -20), "moan": (moan, 5, -22), "grit": (grit, 4, -27)}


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
