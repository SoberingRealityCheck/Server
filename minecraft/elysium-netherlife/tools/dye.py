"""Recolors the green parts of a picture, keeping their light and shade. Plain Python, so the jar builds anywhere."""
import struct, zlib


def read(data):
    """width, height, rows of RGBA"""
    at, idat, palette, clear = 8, b"", None, b""
    while at < len(data):
        n, kind = struct.unpack(">I4s", data[at:at + 8])
        body = data[at + 8:at + 8 + n]
        if kind == b"IHDR": w, h, depth, color, _, _, laced = struct.unpack(">IIBBBBB", body)
        elif kind == b"PLTE": palette = body
        elif kind == b"tRNS": clear = body
        elif kind == b"IDAT": idat += body
        at += n + 12
    if laced or depth != 8 and color != 3: raise ValueError("a PNG of a kind not read here")
    each = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[color]
    raw, line = zlib.decompress(idat), (w * each * depth + 7) // 8
    step, before, rows = max(1, each * depth // 8), bytearray(line), []
    for y in range(h):
        how, row = raw[y * (line + 1)], bytearray(raw[y * (line + 1) + 1:(y + 1) * (line + 1)])
        for i in range(line):
            a, b, c = row[i - step] if i >= step else 0, before[i], before[i - step] if i >= step else 0
            if how == 1: p = a
            elif how == 2: p = b
            elif how == 3: p = (a + b) // 2
            elif how == 4: p = min((a, b, c), key=lambda v: abs(a + b - c - v))
            else: p = 0
            row[i] = (row[i] + p) & 255
        before = row
        out = []
        for x in range(w):
            if color == 3:
                i = row[x * depth // 8] >> (8 - depth - x * depth % 8) & ((1 << depth) - 1)
                out.append((*palette[i * 3:i * 3 + 3], clear[i] if i < len(clear) else 255))
            elif color == 6: out.append(tuple(row[x * 4:x * 4 + 4]))
            elif color == 2: out.append((*row[x * 3:x * 3 + 3], 255))
            elif color == 4: out.append((row[x * 2],) * 3 + (row[x * 2 + 1],))
            else: out.append((row[x],) * 3 + (255,))
        rows.append(out)
    return w, h, rows


def write(w, h, rows):
    chunk = lambda kind, body: struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    raw = b"".join(b"\0" + bytes(v for p in row for v in p) for row in rows)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


def amber(p):
    m = max(p[:3])
    return (min(255, round(m * 1.05)), round(m * 0.6), round(m * 0.14), p[3])


def wood(p):
    l = 0.3 * p[0] + 0.59 * p[1] + 0.11 * p[2]
    return (round(l * 0.58), round(l * 0.41), round(l * 0.25), p[3])


def faint(p): return (*(round(v * 0.4) for v in amber(p)[:3]), p[3])


def dye(data, ramp, rest=None, every=False):
    """ramp: the color of the shadows, the middle and the lights. rest: what becomes of the other colors; every: that, for all of it"""
    w, h, rows = read(data)
    if every: return write(w, h, [[rest(p) for p in row] for row in rows])
    green = lambda p: p[3] and p[1] >= p[0] * 0.92 and p[1] > p[2]
    light = lambda p: 0.3 * p[0] + 0.59 * p[1] + 0.11 * p[2]
    seen = sorted(light(p) for row in rows for p in row if green(p))
    lo, hi = seen[len(seen) // 50], seen[-1 - len(seen) // 50]
    def turn(p):
        if not green(p): return rest(p) if rest and p[3] else p
        t = min(1, max(0, (light(p) - lo) / (hi - lo))) * 2
        a, b = ramp[int(t >= 1)], ramp[int(t >= 1) + 1]
        return (*(round(u + (v - u) * (t - int(t >= 1))) for u, v in zip(a, b)), p[3])
    return write(w, h, [[turn(p) for p in row] for row in rows])


def veins(data):
    """The dark lines of a picture, alone, in amber"""
    w, h, rows = read(data)
    seen = [p for row in rows for p in row if p[3]]
    mid = sum(sum(p[:3]) for p in seen) / len(seen)
    dark = lambda p: p[3] and (p[3] > 1 if len(seen) < w * h else sum(p[:3]) < mid)
    return write(w, h, [[(255, 178, 64, 255) if dark(p) else (255, 178, 64, 0) for p in row] for row in rows])


def bark_skin(log):
    """The rootling's skin, 64 square, and its glowing eyes: laid out for the model in tools/art.py"""
    w, h, bark = read(log)
    at = lambda x, y, k=1.0: (*(min(255, round(v * k)) for v in bark[y % h][x % w][:3]), 255)
    none = (0, 0, 0, 0)
    skin, eyes = [[none] * 64 for _ in range(64)], [[none] * 64 for _ in range(64)]
    for y in range(16):
        for x in range(16, 48): skin[y][x] = at(x, y)
    for y in range(16, 32):
        for x in range(64): skin[y][x] = at(x, y)
    for y in range(33, 45):
        for x in range(24): skin[y][x] = at(x, y, 0.75 if (x + y) % 5 else 1.2)     # the snout
    for y in range(37, 44):
        for x in range(27, 43): skin[y][x] = at(x + 5, y, 0.9)                      # the lids
    # legs and feet are roots: a few strands each
    for y in range(12):
        for x in (1, 3, 4) if y % 5 else (1, 2, 3, 4): skin[y][x] = at(x, y)
    for y in range(49, 57):
        for x in range(5):
            if (x + (y > 52) * (1 if x > 2 else -1)) % 2 == 0: skin[y][x] = at(x, y)
    for left in (17, 26):
        for y in range(23, 27):
            for x in range(left, left + 5):
                pupil = (x - left in (3, 4)) == (left == 17) and (left == 17 or x - left < 2) and y > 23
                skin[y][x] = (18, 10, 6, 255) if pupil else (232, 150, 44, 255) if y > 23 else (255, 196, 92, 255)
                if not pupil: eyes[y][x] = skin[y][x]
    return write(64, 64, skin), write(64, 64, eyes)
