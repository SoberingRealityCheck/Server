#!/usr/bin/env python3
"""birds.yaml as the game reads it: for each bird of each region the days on which its numbers change, and a line for the Field Guide.

usage: arrivals.py [BIRD ...]   prints the calendar of these birds, region by region (needs PyYAML)"""
import datetime, re, sys
from pathlib import Path
import yaml

HERE = Path(__file__).resolve().parent
MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"]
CHANGE = 11  # days from the first birds to half of them, and again to the last: Calendar.java has the same
KINDS = ("birdsandflocks:", "naturalist:bird", "naturalist:duck", "naturalist:turkey", "naturalist:vulture")


def is_bird(species): return any(e.startswith(KINDS) for e in species["entity"])


def day(text):
    """"Apr 28" as a day of the year from 0"""
    d = datetime.datetime.strptime(f"{text.strip()} 2001", "%b %d %Y")
    return d.timetuple().tm_yday - 1


def spoken(d):
    d = datetime.date(2001, 1, 1) + datetime.timedelta(days=round(d) % 365)
    return f"{'early' if d.day <= 10 else 'mid' if d.day <= 20 else 'late'} {MONTHS[d.month - 1]}"


def stays(text):
    """([(from, to), ...], {"few": share, ...}) for one "when" of birds.yaml, or None for all year"""
    if text == "all year": return None
    spans, shares = [], {}
    for part in text.split(","):
        m = re.fullmatch(r"(few|winters|summers) ([\d.]+)", part.strip())
        if m: shares[m[1]] = float(m[2])
        else:
            a, b = part.split(" - ")
            spans.append((day(a), day(b)))
    if len(spans) not in (1, 2) or set(shares) - ({"few"} if len(spans) == 1 else {"winters", "summers"}): raise ValueError(f"cannot read '{text}'")
    if not all(0 < s < 1 for s in shares.values()): raise ValueError(f"shares are between 0 and 1: '{text}'")
    return spans, shares


def at(when, latitude, late):
    """The spans and shares of a region: a plain "when", or one worked out between the nearest latitudes given."""
    if isinstance(when, str): return stays(when)
    known = sorted((lat, stays(t)) for lat, t in when.items())
    if any(s[1] or len(s[0]) != 1 for _, s in known): raise ValueError("dates by latitude are one plain stay each")
    latitude = min(max(latitude, known[0][0]), known[-1][0])
    for (a, (sa, _)), (b, (sb, _)) in zip(known, known[1:] or known):
        if a <= latitude <= b:
            t = (latitude - a) / (b - a) if b > a else 0
            come, go = (sa[0][i] + (sb[0][i] - sa[0][i]) * t for i in (0, 1))
            return [(come + late, go - late / 2)], {}


def entry(spans, shares):
    """{"turns": [[day, share of the birds that are there from then on], ...], "when": the guide's words}"""
    if len(spans) == 1:
        (come, go), few = spans[0], shares.get("few", 0)
        turns, winter = [[come, 1], [go, few]], go < come
        rest = "summer" if winter else "winter"
        if few >= 0.25: when = f"Most come in {spoken(come)} and leave in {spoken(go)}. Some stay all {rest}."
        elif few: when = f"Comes in {spoken(come)} and leaves in {spoken(go)}. A few stay all {rest}."
        elif winter: when = f"A winter visitor, here from {spoken(come)} to {spoken(go)}."
        else: when = f"Here from {spoken(come)} to {spoken(go)}."
    else:
        (a, b), (c, d) = spans
        turns = [[a, 1], [b, shares.get("summers", 0)], [c, 1], [d, shares.get("winters", 0)]]
        when = f"Passes through from {spoken(a)} to {spoken(b)}, and again from {spoken(c)} to {spoken(d)}."
        some = [s for s in ("summer", "winter") if shares.get(s + "s")]
        if some: when += f" A few stay for the {' or the '.join(some)}."
    days = sorted(t[0] for t in turns)
    for x, y in zip(days, days[1:] + [days[0] + 365]):
        if y - x < 2 * CHANGE: raise ValueError(f"less than {2 * CHANGE} days between two changes")
    return {"turns": sorted([round(d % 365, 1), s] for d, s in turns), "when": when}


def calendar(lives, book=None):
    """{(species, region): entry, or None for all year}. lives: {bird: its regions}. Fails if a bird or a region is missing from birds.yaml."""
    book = book or yaml.safe_load((HERE / "birds.yaml").read_text())
    resident, out, bad = set(book["stays"].split()), {}, []
    for bird in sorted(set(lives) - resident - set(book["birds"])): bad.append(f"{bird} is not in birds.yaml")
    for bird in sorted((resident | set(book["birds"])) - set(lives)): bad.append(f"birds.yaml has {bird}, which lives in no region")
    for bird in sorted(resident & set(book["birds"])): bad.append(f"birds.yaml has {bird} twice")
    for bird, regions in lives.items():
        if bird in resident: out.update({(bird, r): None for r in regions})
        if bird not in book["birds"]: continue
        rules, west, said = {}, False, set()
        for key, when in book["birds"][bird].items():
            if key == "toward": west = {"west": True}[when]
            elif key == "rest": rules["rest"] = when
            else: rules.update({int(r): when for r in str(key).split()})
        for r in regions:
            if r not in rules and "rest" not in rules:
                bad.append(f"{bird}: birds.yaml doesn't say when it is in {r}")
                continue
            said.add(r if r in rules else "rest")
            try:
                found = at(rules.get(r, rules.get("rest")), book["latitude"][r], book["late"].get(r, 0))
                out[bird, r] = found and {**entry(*found), **({"west": True} if west else {})}
            except (ValueError, KeyError) as e: bad.append(f"{bird} in {r}: {e!r}")
        bad += [f"{bird}: birds.yaml has {r}, where it doesn't live" for r in rules if r not in said]
    if bad: raise ValueError("\n".join(bad))
    return out


if __name__ == "__main__":
    import build
    species, lives = build.library(), {}
    for f in (HERE / "regions").glob("*.yaml"):
        for s in yaml.safe_load(f.read_text())["animals"]:
            if is_bird(species[s]): lives.setdefault(s, []).append(int(f.stem))
    done = calendar(lives)
    come = {k: v for k, v in done.items() if v}
    print(f"{len(lives)} birds, {len(done)} with their regions, {len(come)} of these come and go")
    for (b, r), v in sorted(done.items()):
        if b in sys.argv[1:]: print(b, r, v["when"] if v else "All year.")
