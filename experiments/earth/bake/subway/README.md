# Subway lines

Makes `data/subways.gz`: every mapped subway tunnel as moves that Create track accepts, with depths and stations.

1. `find.py > cells`: the map cells that have subway tracks (Overture).
2. `fetch_towns.py cx,cz ...`: their town files, into `$TOWNS` (default `/tmp/towns`).
3. `cities.py WORK ../../data/subways.gz < cells`: per city `lines.py` (tracks into routes; a line that crosses another stays
   whole), `bake.py` (lays them, `route.py`, and finds depths on the real ground, so it needs a tile service such as
   `cloudflare/earth/nearby.py`), then `pack.py`. New York takes about 6 minutes once its ground is there.

Stations look the way they do because of where they stand, so a city can be added without changing the others. Laying a city
again may move its lines: only do that where nobody has been.

Check with `tools/town/SubwayCheck.java` (`-Dland=CACHE,URL -Dtide=12`): every station needs two open ways to the street.
