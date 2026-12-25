"""Compile-time only: copies of the game classes named in the access widener, with every class, field and method in
them made public, so javac accepts what the widener allows at run time. usage: widen.py GAME_JAR WIDENER OUT_DIR"""
import os
import struct
import sys
import zipfile


def public(flags):
    return (flags & ~0x0006) | 1


def patch(data):
    b = bytearray(data)
    p, n, i, utf = 10, struct.unpack_from(">H", b, 8)[0], 1, {}
    while i < n:
        tag = b[p]
        if tag == 1:
            size = struct.unpack_from(">H", b, p + 1)[0]
            utf[i] = bytes(b[p + 3:p + 3 + size])
            p += 3 + size
        elif tag in (7, 8, 16, 19, 20): p += 3
        elif tag == 15: p += 4
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18): p += 5
        elif tag in (5, 6): p += 9; i += 1
        else: raise SystemExit(f"constant tag {tag}")
        i += 1

    def flags(at):
        struct.pack_into(">H", b, at, public(struct.unpack_from(">H", b, at)[0]))

    flags(p)
    p += 6
    p += 2 + 2 * struct.unpack_from(">H", b, p)[0]
    for _ in range(2):  # fields, then methods
        count = struct.unpack_from(">H", b, p)[0]
        p += 2
        for _ in range(count):
            flags(p)
            attrs = struct.unpack_from(">H", b, p + 6)[0]
            p += 8
            for _ in range(attrs): p += 6 + struct.unpack_from(">I", b, p + 2)[0]
    attrs = struct.unpack_from(">H", b, p)[0]
    p += 2
    for _ in range(attrs):
        size = struct.unpack_from(">I", b, p + 2)[0]
        if utf[struct.unpack_from(">H", b, p)[0]] == b"InnerClasses":
            for k in range(struct.unpack_from(">H", b, p + 6)[0]): flags(p + 8 + 8 * k + 6)
        p += 6 + size
    return bytes(b)


jar, widener, out = sys.argv[1:]
names = {line.split()[2] for line in open(widener) if line.startswith("accessible")}
names |= {n.split("$")[0] for n in names}
with zipfile.ZipFile(jar) as z:
    for name in sorted(names):
        target = os.path.join(out, name + ".class")
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, "wb") as f: f.write(patch(z.read(name + ".class")))
