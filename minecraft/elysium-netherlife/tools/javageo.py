"""Reads the shape out of a mod's Java entity model: Citadel's AdvancedModelBox (Alex's Mobs) or vanilla's PartDefinition.

shape(source) gives {"size": [w, h], "parts": [{"name", "at", "turn", "boxes", "parts"}]}. A box is u, v, corner, size, how far it is
drawn out each way, and 1 if mirrored: the same form as elysium-north's geo files.
"""
import re

PI = 3.14159265


def num(s):
    s = re.sub(r"\(float\)|Math\.toRadians|Maths\.rad", "", s.strip())
    if s == "f": return 0.0          # a grow factor handed to the constructor, 0 for the creature itself
    s = re.sub(r"(?<=[\d.])[FfDd]\b", "", s).replace("Math.PI", str(PI)).replace("Mth.PI", str(PI))
    if not re.fullmatch(r"[-+*/(). \dEe]+", s): raise ValueError(s)
    return float(eval(s, {"__builtins__": {}}))


def args(src, at):
    """The arguments of the call whose bracket opens at src[at], and where it ends."""
    depth, out, start = 0, [], at + 1
    for i in range(at, len(src)):
        c = src[i]
        if c in "({": depth += 1
        elif c in ")}":
            depth -= 1
            if not depth:
                last = src[start:i].strip()
                return out + ([last] if last else []), i + 1
        elif c == "," and depth == 1:
            out.append(src[start:i].strip()); start = i + 1
    raise ValueError("no end")


def chain(src):
    """name, arguments of each call in a.b(..).c(..)"""
    i = 0
    while m := re.compile(r"\.?\s*(\w+)\s*\(").search(src, i):
        a, i = args(src, m.end() - 1)
        yield m[1], a


def part(name): return {"name": name, "at": [0, 0, 0], "turn": [0, 0, 0], "boxes": [], "parts": []}


def box(uv, n, grow, mirror):
    return [*uv, *(round(v, 4) for v in n[:3]), *(int(v) for v in n[3:6]), *([grow] * 3), int(mirror)]


def citadel(src):
    size = [int(num(re.search(rf"tex(?:ture)?{k}\s*=\s*([\d.]+)", src)[1])) for k in ("Width", "Height")]
    parts, top = {}, []
    end = src.find("updateDefaultPose")
    body = src[:end if end > 0 else None]
    body = re.sub(r"//[^\n]*", "", body).replace("this.", "").replace("\n", " ")
    for st in body.split(";"):
        st = st.strip()
        if m := re.search(r"(\w+)\s*=\s*new AdvancedModelBox\((.*)\)$", st):
            p = parts[m[1]] = part(m[1]); p["up"] = None; p["uv"] = [0, 0]; p["mirror"] = False
            a = [x.strip() for x in m[2].split(",")]
            if len(a) == 4: p["uv"] = [int(num(a[1])), int(num(a[2]))]      # two forms: (this, name) and (this, u, v, ..)
            elif len(a) == 3 and not a[1].startswith('"'): p["uv"] = [int(num(a[1])), int(num(a[2]))]
        elif m := re.search(r"setRotat(?:ion|e)Angle\(\s*(\w+)\s*,(.*)\)$", st):
            if m[1] in parts: parts[m[1]]["turn"] = [round(num(v), 5) for v in m[2].split(",")]
        elif m := re.search(r"(\w+)\.mirror\s*=\s*(\w+)", st): parts[m[1]]["mirror"] = m[2] == "true"
        elif (m := re.match(r"(\w+)\.(\w+)\(", st)) and m[1] in parts:
            p = parts[m[1]]
            for call, a in chain(st[len(m[1]):]):
                if call in ("setPos", "setRotationPoint"): p["at"] = [round(num(v), 4) for v in a]
                elif call == "addChild": parts[a[0]]["up"] = m[1]
                elif call in ("setTextureOffset", "texOffs"): p["uv"] = [int(num(v)) for v in a]
                elif call == "addBox":
                    mirror = a[-1] == "true" if a[-1] in ("true", "false") else p["mirror"]
                    n = [num(v) for v in a if v not in ("true", "false")]
                    p["boxes"].append(box(p["uv"], n, n[6] if len(n) > 6 else 0, mirror))
    for p in parts.values():
        up = p.pop("up"); p.pop("uv"); p.pop("mirror")
        (parts[up]["parts"] if up else top).append(p)
    return {"size": size, "parts": top}


def vanilla(src):
    src = re.sub(r"//[^\n]*", "", src)
    m = re.search(r"LayerDefinition\.create\(\s*\w+\s*,\s*(\d+)\s*,\s*(\d+)\s*\)", src)
    size = [int(m[1]), int(m[2])]
    start = src.index("new MeshDefinition")
    body = src[start:m.start()]
    top = []; known = {}
    for m in re.finditer(r"(?:PartDefinition\s+(\w+)\s*=\s*)?(\w+)\.addOrReplaceChild\(", body):
        a, _ = args(body, m.end() - 1)
        p = part(a[0].strip('"'))
        uv, mirror = [0, 0], False
        for call, b in chain(a[1]):
            if call == "texOffs": uv = [int(num(v)) for v in b]
            elif call == "mirror": mirror = not b or b[0] == "true"
            elif call == "addBox":
                grow = 0
                if "CubeDeformation" in b[-1]: grow = num(re.search(r"\((.*?)[,)]", b[-1])[1]); b = b[:-1]
                p["boxes"].append(box(uv, [num(v) for v in b[:6]], grow, mirror))
        for call, b in chain(a[2]):
            n = [num(v) for v in b]
            if call in ("offset", "offsetAndRotation"): p["at"] = [round(v, 4) for v in n[:3]]
            if call == "offsetAndRotation": p["turn"] = [round(v, 5) for v in n[3:]]
            if call == "rotation": p["turn"] = [round(v, 5) for v in n]
        (known[m[2]]["parts"] if m[2] in known else top).append(p)
        if m[1]: known[m[1]] = p
    return {"size": size, "parts": top}


def shape(src): return citadel(src) if "AdvancedModelBox" in src else vanilla(src)


def bedrock(geo):
    """The same form from a Bedrock geometry file (GeckoLib mods), whose y points up and whose places are all counted from the feet."""
    g = geo["minecraft:geometry"][0]
    d, parts, top = g["description"], {}, []
    for b in g["bones"]:
        up, at = parts.get(b.get("parent")), b.get("pivot", [0, 0, 0])
        was = up["pivot"] if up else [0, 24, 0]
        p = parts[b["name"]] = part(b["name"])
        p["pivot"] = at
        p["at"] = [round(at[0] - was[0], 4), round(was[1] - at[1], 4), round(at[2] - was[2], 4)]
        p["turn"] = [round(v * PI / 180, 5) for v in b.get("rotation", [0, 0, 0])]
        for i, c in enumerate(b.get("cubes", [])):
            o, s, into, mid = c["origin"], c["size"], p, at
            if any(c.get("rotation", [])):
                mid, into = c["pivot"], part(f"{b['name']}_{i}")
                into["at"] = [round(mid[0] - at[0], 4), round(at[1] - mid[1], 4), round(mid[2] - at[2], 4)]
                into["turn"] = [round(v * PI / 180, 5) for v in c["rotation"]]
                p["parts"].append(into)
            n = [o[0] - mid[0], mid[1] - o[1] - s[1], o[2] - mid[2], *s]
            into["boxes"].append(box([int(v) for v in c["uv"]], n, c.get("inflate", 0), c.get("mirror", b.get("mirror", False))))
        (up["parts"] if up else top).append(p)
    for p in parts.values(): p.pop("pivot", None)
    return {"size": [d["texture_width"], d["texture_height"]], "parts": top}
