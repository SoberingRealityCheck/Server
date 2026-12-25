"""Region units and named groups.

The region layer (bake/bake_regions.py) stores one unit per RESOLVE Ecoregions 2017 ecoregion, named "eco:<ECO_ID>".
A group below with "lon": [min, max) (and optionally "lat") cuts a piece out of its ecoregion (the border is warped); each piece
is its own unit, "eco:<ECO_ID>:<group>". ECO_ID 0 ("Rock and Ice") takes the nearest ecoregion.
Variants name units or groups; group names expand to their units (unit_names). Unit 0 = no ecoregion (sea).
"""
REGIONS = {
    "western_alps":    {"eco": [689], "lon": [-180, 10.0], "why": "Alps west of the Engadin: Savoy, Valais, Bernese Oberland, Ticino."},
    "eastern_alps":    {"eco": [689], "lon": [10.0, 180],  "why": "Tyrol, Dolomites, Carinthia, Styria. Drier, more larch and pine."},
    "atlantic":        {"eco": [664], "why": "European Atlantic mixed forests: oceanic, mild, wet. Brittany to Belgium."},
    "west_european":   {"eco": [686], "why": "Western European broadleaf forests: beech and oak uplands, Jura, Vosges, Black Forest, Bavaria."},
    "central_european": {"eco": [654], "why": "Central European mixed forests: continental, colder winters, pine and spruce in the mix."},
    "po_plain":        {"eco": [675], "why": "Po Basin: flat, hot summers, poplar and oak floodplain."},
    "apennines":       {"eco": [644], "why": "Apennine beech and oak montane forests."},
    "dinaric":         {"eco": [660, 794], "why": "Dinaric and Illyrian karst: limestone, beech and black pine."},
    "mediterranean":   {"eco": [795, 799, 806], "why": "Sclerophyll coast: holm oak, maquis, garrigue, lavender."},
    # Florida's peninsula is palm and pine flatwoods, unlike the longleaf sandhills of the rest of 399: its own profile
    "florida_peninsula": {"eco": [399], "lon": [-83.6, 180], "lat": [-90, 30.3], "as": 1399, "why": "Peninsular Florida south of the Suwannee."},
}


def profile_id(unit):
    """Which ecoregion profile a unit uses: its ecoregion's, unless its group names another with "as"."""
    parts = unit.split(":")
    return str(REGIONS.get(parts[2], {}).get("as", parts[1])) if len(parts) > 2 else parts[1]


# Landscapes RESOLVE folds into a larger ecoregion but that look nothing like it. Cells of `of` inside
# `box` ([lon_min, lat_min, lon_max, lat_max]) become their own ecoregion id, so they take their own profile.
CARVE = {
    1367: {"of": 367, "name": "Black Hills",     "box": [[-104.9, 43.3, -103.0, 44.75]]},
    1396: {"of": 396, "name": "Badlands",        "box": [[-102.95, 43.45, -101.5, 44.05], [-103.75, 46.75, -103.15, 47.75]]},
    2396: {"of": 396, "name": "Prairie Potholes", "box": [[-101.2, 45.0, -98.0, 49.6]]},
}


def split_groups():
    """ECO_ID -> [(group, lon_min, lon_max, lat_min, lat_max)] for ecoregions split into groups."""
    out = {}
    for g, r in REGIONS.items():
        if "lon" in r:
            for e in r["eco"]: out.setdefault(e, []).append((g, *r["lon"], *r.get("lat", (-90, 90))))
    return out


def unit_names(name):
    """Units a variant's region entry covers: a unit name stays itself, a group name expands."""
    if name.startswith("eco:"): return [name]
    if name not in REGIONS: raise KeyError(name)
    r = REGIONS[name]
    return [f"eco:{e}:{name}" if "lon" in r else f"eco:{e}" for e in r["eco"]]
