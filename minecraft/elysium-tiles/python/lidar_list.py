"""Make src/lidar.txt.gz: every USGS 1 m elevation file, one line "zone x y path", newest survey first in each square.

usage: lidar_list.py OUT.gz        takes about 4 minutes

New file names say where they are (USGS_1M_{zone}_x{x}y{y}_...). Older ones leave out the zone, so for those we read
it from the file's header.
"""
import gzip, re, struct, sys, time, urllib.parse, urllib.request
from concurrent.futures import ThreadPoolExecutor

BUCKET = "https://prd-tnm.s3.amazonaws.com/"
PROJECTS = "StagedProducts/Elevation/1m/Projects/"


def get(url, first=None, last=None):
    request = urllib.request.Request(url, headers={"Range": f"bytes={first}-{last}"} if last else {})
    for attempt in range(6):
        try:
            return urllib.request.urlopen(request, timeout=60).read()
        except OSError:
            time.sleep(1 + 2 * attempt)
    raise SystemExit(f"cannot read {url}")


def listing(prefix, folders=False):
    """(key, year uploaded) of every file under a prefix, or the folders in it."""
    token, found = None, []
    while True:
        url = f"{BUCKET}?list-type=2&prefix={urllib.parse.quote(prefix)}" + ("&delimiter=/" if folders else "")
        page = get(url + (f"&continuation-token={urllib.parse.quote(token)}" if token else "")).decode()
        if folders:
            found += re.findall(r"<CommonPrefixes><Prefix>([^<]*)", page)
        else:
            found += re.findall(r"<Key>([^<]*)</Key><LastModified>(\d{4})", page)
        token = re.search(r"<NextContinuationToken>([^<]*)", page)
        if not token:
            return found
        token = token.group(1)


def zone(key):
    """UTM zone from a GeoTIFF header, or None."""
    url = BUCKET + urllib.parse.quote(key)
    read = lambda at, n: get(url, at, at + max(n, 16384) - 1)[:n]
    head = read(0, 16384)
    at = lambda i, n: head[i:i + n] if i + n <= len(head) else read(i, n)
    if head[:4] != b"II*\0":
        return None
    start = struct.unpack("<I", head[4:8])[0]
    count = struct.unpack("<H", at(start, 2))[0]
    for tag, _, n, value in struct.iter_unpack("<HHII", at(start + 2, 12 * count)):
        if tag == 34735:  # the map keys, in groups of four numbers; 3072 is the map system
            keys = struct.unpack(f"<{n}H", at(value, 2 * n))
            code = next((keys[i + 3] for i in range(4, n, 4) if keys[i] == 3072), 0)
            return code - 26900 if 26901 <= code <= 26923 else None


def year(project, uploaded):
    years = [int(y) for y in re.findall(r"(?<!\d)(20[0-2]\d)(?!\d)", project)]
    years += [2000 + int(y) for y in re.findall(r"_[A-Z](\d\d)(?:_|$)", project)]
    return max(years) if years else min(2012, int(uploaded))


def main(out):
    pool = ThreadPoolExecutor(32)
    files = sum(pool.map(lambda p: listing(p + "TIFF/"), listing(PROJECTS, folders=True)), [])
    files = [f for f in files if f[0].lower().endswith(".tif")]

    def line(file):
        path = file[0][len(PROJECTS):]
        place = re.search(r"_x(\d+)y(\d+)", path, re.I)
        named = re.search(r"/USGS_1M_(\d+)_x", path, re.I)
        where = int(named.group(1)) if named else zone(file[0])
        if place and where:
            return where, int(place.group(1)), int(place.group(2)), -year(path.split("/")[0], file[1]), path

    lines = sorted(filter(None, pool.map(line, files)))
    text = "".join(f"{z} {x} {y} {path}\n" for z, x, y, _, path in lines)
    with open(out, "wb") as f:
        f.write(gzip.compress(text.encode(), 9, mtime=0))
    print(f"{len(lines)} of {len(files)} files listed")


if __name__ == "__main__":
    main(sys.argv[1])
