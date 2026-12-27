#!/usr/bin/env python3
"""Sum up a walk of SpawnTest (-Dearthtest.spawns=...): which animals a player met, as herds.

usage: sightings.py LOG [LOG ...]
Animals of one kind within 32 blocks of each other are one sighting. Birds are counted apart.
"""
import collections, re, statistics, sys

MEET = re.compile(r"meet (\S+) (\d+) (\S+) (-?\d+) (-?\d+) (\S+) (\S+)")
WALKED = re.compile(r"(\S+): walked \((\d+) blocks")
NIGHT = re.compile(r"night (\S+) \{(.*)\}")


def herds(animals):
    left, found = list(animals), []
    while left:
        herd, edge = [], [left.pop()]
        while edge:
            a = edge.pop()
            herd.append(a)
            near = [b for b in left if b[1] == a[1] and abs(a[2] - b[2]) <= 32 and abs(a[3] - b[3]) <= 32]
            left = [b for b in left if b not in near]
            edge += near
        found.append((min(a[0] for a in herd), herd))
    return sorted(found, key=lambda f: f[0])


for path in sys.argv[1:]:
    met, length, night = collections.defaultdict(list), {}, collections.defaultdict(list)
    for line in open(path, errors="replace"):
        if m := MEET.search(line):
            met[m[1]].append((int(m[2]), m[3], int(m[4]), int(m[5]), m[6]))
        elif m := WALKED.search(line):
            length[m[1]] = int(m[2])
        elif m := NIGHT.search(line):
            night[m[1]].append(dict((k, int(v)) for k, v in (p.split("=") for p in m[2].split(", ") if p)))
    print(f"== {path}")
    for place in dict.fromkeys([*length, *met]):
        birds = [a for a in met[place] if a[1].startswith("birdsandflocks:")]
        found = herds([a for a in met[place] if a not in birds])
        print(f"{place}: {length.get(place, '?')} blocks, {len(met[place]) - len(birds)} land animals in {len(found)} sightings, {len(birds)} birds")
        for at, herd in found:
            looks = collections.Counter(a[4].split(":")[-1].split("/")[0] for a in herd)
            print(f"   at {at:4}  {len(herd):2} {herd[0][1].split(':')[1]} ({', '.join(f'{n} {k}' for k, n in looks.items())})")
        if night[place]:
            kinds = sorted({k for n in night[place] for k in n})
            print("   at night, mean of", len(night[place]), {k: round(statistics.mean(n.get(k, 0) for n in night[place]), 1) for k in kinds})
