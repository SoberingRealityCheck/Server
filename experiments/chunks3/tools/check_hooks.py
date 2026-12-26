"""Check each mixin's hooks against the 26.2 jar: target class, hooked method names, INVOKE targets."""
import pathlib, re, subprocess, collections
ROOT = pathlib.Path(__file__).resolve().parents[1] / "src/main/java"
CP = pathlib.Path("/opt/mc/compile-client.cp").read_text().strip()
cache = {}
def members(cls):  # names of all methods/fields declared in cls or its supertypes
    if cls in cache: return cache[cls]
    r = subprocess.run(["/opt/jdk25/lib/jvm/bin/javap", "-p", "-s", "-cp", CP, cls], capture_output=True, text=True)
    if r.returncode: cache[cls] = None; return None
    out, last = set(), None
    header = next((l for l in r.stdout.splitlines() if l.rstrip().endswith("{") and ("class " in l or "interface " in l)), "")
    supers = re.sub(r"<[^<>]*>", "", re.sub(r"<[^<>]*>", "", re.sub(r"<[^<>]*>", "", header)))
    for part in re.findall(r"(?:extends|implements) ([\w.$, ]+)", supers):
        for sup in part.split(","):
            sup = sup.strip().split()[0]
            if sup != "java.lang.Object": out |= members(sup) or set()
    for line in r.stdout.splitlines():
        s = line.strip()
        if s.startswith("descriptor:") and last:
            out.add((last, s.split(": ")[1]))
        elif s.endswith(";") and "(" in s:
            head = s.split("(")[0].split()[-1]
            last = "<init>" if head.split(".")[-1] == cls.split(".")[-1].split("$")[-1] or head == cls else head
        elif s == "static {};": last = "<clinit>"
        elif s.endswith(";"): last = s[:-1].split()[-1]
    cache[cls] = out; return out

total = collections.Counter(); bad = collections.defaultdict(list)
for f in sorted(ROOT.rglob("*.java")):
    t = f.read_text()
    m = re.search(r"@Mixin\((.*?)\)\s*(?:@\w+\s*)*(?:public |abstract |final )*(?:class|interface)", t, re.S)
    if not m: continue
    total["mixins"] += 1
    imports = {i.split(".")[-1]: i for i in re.findall(r"^import ([\w.]+);", t, re.M)}
    targets = []
    for n in re.findall(r"([\w.]+)\.class", m[1]):
        head, *rest = n.split(".")
        targets.append("$".join([imports.get(head, n if head[0].islower() else head)] + ([] if head[0].islower() else rest)))
    targets += re.findall(r'"([\w.$]+)"', m[1])
    for cls in targets:
        mem = members(cls)
        if mem is None:
            bad[f.stem].append(f"class gone: {cls}"); continue
        names = {n for n, _ in mem}
        hooks = []
        for block in re.findall(r'method\s*=\s*(\{.*?\}|"[^"]*"(?:\s*\+\s*"[^"]*")*)', t, re.S):
            hooks += re.findall(r'"([^"]+)"', block)
        for h in hooks:
            total["hooks"] += 1
            name = re.sub(r"^L[\w/$]+;", "", h).split("(")[0].rstrip("*")
            desc = h[h.index("("):] if "(" in h else None
            if name and not name.startswith("lambda$") and name not in names: bad[f.stem].append(f"method gone: {name}")
            elif desc and (name, desc) not in mem: bad[f.stem].append(f"signature changed: {name}{desc}")
        for owner, name, desc in re.findall(r'"L([\w/$]+);([\w<>$]+)(\(.*?\)[\w/\[\[;$]+)"', t):
            total["call sites"] += 1
            o = members(owner.replace("/", "."))
            if o is not None and (name, desc) not in o and name in {n for n, _ in o}: bad[f.stem].append(f"call target changed: {owner.split('/')[-1]}.{name}")
            elif o is None or name not in {n for n, _ in o}: bad[f.stem].append(f"call target gone: {owner.split('/')[-1]}.{name}")
        for n in re.findall(r"@Shadow[^;{]*?\b(\w+)\s*[;(=]", t):
            total["shadows"] += 1
            if n not in names: bad[f.stem].append(f"shadowed member gone: {n}")
print(dict(total))
print("mixins with at least one broken hook:", len(bad))
kinds = collections.Counter(x.split(":")[0] for v in bad.values() for x in v); print(dict(kinds))
for k, v in bad.items(): print(" ", k, "|", "; ".join(sorted(set(v)))[:170])
