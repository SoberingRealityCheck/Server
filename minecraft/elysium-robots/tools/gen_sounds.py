#!/usr/bin/env python3
"""Every sound of the walker, sentinel and mites, synthesised from seeded ranges: several takes of each event.

    python3 tools/gen_sounds.py [--seed N]

The voices are the machine mobs' foghorn chords (../tools/machine_sounds.py): short, steady, out of tune, clipped.
Nothing here comes from the game or a recording. Needs numpy and ffmpeg.
"""
import json, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import numpy as np

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE.parent / "tools"))
from machine_sounds import SR, bandpass, clank, click, comb, encode, env, horn, mix, motor, t_of, tone
ASSETS = HERE / "src/main/resources/assets/elysium_robots"

def quiet(s): return np.zeros(int(SR * s))
def noise(rng, dur, lo, hi, fall): return bandpass(rng.standard_normal(int(SR * dur)), lo, hi) * np.exp(-t_of(int(SR * dur)) / fall)
def thud(rng, hz, dur=.5, fall=.12):
    """a weight coming down: a low note that sags a little, and grit"""
    t = t_of(int(SR * dur))
    return np.sin(2 * np.pi * hz * (t + .012 * (1 - np.exp(-t / .03)))) * np.exp(-t / fall) + .25 * noise(rng, dur, 60, 900, fall * .6)[:len(t)]
def hall(x, rng, wet=.35):
    """an outdoor slap: a few late, dull copies"""
    y = np.concatenate([x, quiet(.9)])
    for i in range(5):
        d = int(SR * (.09 + .13 * i + rng.uniform(0, .05)))
        y[d:d + len(x)] += bandpass(x, 80, 1600 / (1 + .5 * i)) * wet * .62 ** i
    return y

def warn(rng):
    r = rng.uniform(62, 74); return hall(np.concatenate([horn(rng, r, "call", .3), quiet(.08), horn(rng, r, "call", .3)]), rng)
def lock(rng):
    r = rng.uniform(300, 330); return hall(horn(rng, r, "pain", .62), rng, .2)
def lance(rng):
    crack = noise(rng, .5, 700, 9000, .05); body = np.tanh(3 * thud(rng, 52, .8, .16))
    return hall(mix((body, 0, 1), (crack, 0, .9), (horn(rng, 110, "pain", .22), 0, .5)), rng, .5)
def cannon(rng):
    return hall(mix((np.tanh(4 * thud(rng, rng.uniform(44, 52), .8, .14)), 0, 1), (noise(rng, .4, 300, 3500, .07), 0, .6), (clank(rng, 190), .12, .3)), rng, .4)
def burst(rng): return hall(mix((np.tanh(3 * thud(rng, 40, 1, .2)), 0, 1), (noise(rng, .9, 150, 2600, .2), 0, .8)), rng, .4)
def slam(rng): return hall(mix((np.tanh(5 * thud(rng, rng.uniform(34, 42), .8, .16)), 0, 1), (clank(rng, rng.uniform(90, 130)), 0, .5), (noise(rng, .6, 100, 1400, .15), .02, .5)), rng, .35)
def ram(rng): return mix((horn(rng, 58, "call", .55), 0, 1), (motor(.9, 46), .1, .5))
def step(rng):
    servo = tone(np.full(int(SR * .16), rng.uniform(170, 240)), .4) * env(int(SR * .16), .02, .05)
    return mix((thud(rng, rng.uniform(48, 64), .4, .07), .0, 1), (clank(rng, rng.uniform(140, 220)), 0, .22), (servo, 0, .10))
def groan(rng):
    r = rng.uniform(50, 66); first = horn(rng, r, "calm", rng.uniform(.5, .9))
    return hall(mix((first, 0, 1), (clank(rng, rng.uniform(110, 180)), rng.uniform(.2, .6), .25)), rng)
def ticking(rng):
    y = quiet(1.6)
    for i in range(rng.integers(4, 9)):
        c = click(rng); at = int(SR * i * rng.uniform(.13, .17)); y[at:at + len(c)] += c
    return mix((comb(y, 4, .5), 0, 1), (motor(.7, rng.uniform(80, 100)), .2, .25))
def vent(rng): return mix((clank(rng, rng.uniform(260, 340)), 0, 1), (noise(rng, .5, 1800, 9000, .12), 0, .7))
def hurt(rng): return mix((horn(rng, rng.uniform(80, 95), "pain", .16), 0, 1), (clank(rng, rng.uniform(150, 260)), 0, .6))
def death(rng): return mix((horn(rng, 84, "pain", .09), 0, 1), (clank(rng, 170), .08, .8), (clank(rng, 120), .2, .6), (noise(rng, .3, 200, 2500, .08), .3, .5))
def chirp(rng):
    out = [horn(rng, rng.choice([410, 455, 505, 560]) * rng.uniform(.98, 1.02), rng.choice(["calm", "pain"]), rng.uniform(.04, .09)) for _ in range(rng.integers(1, 4))]
    return np.concatenate([p for o in out for p in (o, quiet(.03))])
def weld(rng):
    n = int(SR * .3); gate = np.repeat(rng.random(30) > .4, n // 30 + 1)[:n]
    return bandpass(rng.standard_normal(n) * gate, 1500, 9000) * env(n) + .15 * tone(np.full(n, 100.), 1) * gate * env(n)

EVENTS = dict(warn=(warn, 4, "Machine takes aim"), lock=(lock, 3, "Sentinel locks on"), lance=(lance, 3, "Lance fires"), cannon=(cannon, 3, "Cannon fires"),
              burst=(burst, 3, "Shell bursts"), slam=(slam, 4, "Something heavy lands"), ram=(ram, 3, "Walker charges"), step=(step, 8, "Heavy footstep"),
              groan=(groan, 7, "Walker groans"), ticking=(ticking, 6, "Sentinel ticks"), vent=(vent, 4, "Something hot is hit"), hurt=(hurt, 5, "Machine struck"),
              death=(death, 3, "Machine breaks"), chirp=(chirp, 10, "Mite chirps"), weld=(weld, 5, "Mite welds"))
LEVEL = dict(step=.7, ticking=.5, weld=.45, chirp=.6, groan=.8)

if __name__ == "__main__":
    seed = int(sys.argv[sys.argv.index("--seed") + 1]) if "--seed" in sys.argv else 7
    out = ASSETS / "sounds"; out.mkdir(parents=True, exist_ok=True)
    for old in out.glob("*.ogg"): old.unlink()
    index, jobs = {}, []
    for k, (event, (make, takes, _)) in enumerate(EVENTS.items()):
        for i in range(takes):
            x = make(np.random.default_rng([seed, k, i]))
            jobs.append((x / np.abs(x).max() * .9 * LEVEL.get(event, 1), out / f"{event}_{i}.ogg"))
        far = {"attenuation_distance": 64} if event in ("warn", "lance", "cannon", "lock", "slam") else {}
        index[event] = dict(subtitle=f"subtitles.elysium_robots.{event}", sounds=[dict(name=f"elysium_robots:{event}_{i}", **far) for i in range(takes)])
    with ThreadPoolExecutor() as pool: list(pool.map(lambda j: encode(*j), jobs))
    (ASSETS / "sounds.json").write_text(json.dumps(index, indent=1) + "\n")
    lang = ASSETS / "lang/en_us.json"
    names = json.loads(lang.read_text())
    names |= {f"subtitles.elysium_robots.{e}": s for e, (_, _, s) in EVENTS.items()}
    lang.write_text(json.dumps(names, indent=1) + "\n")
    print(len(jobs), "takes")
