#!/usr/bin/env python3
"""Compile Chunks3 for Minecraft 26.2 with plain javac (26.x jars are unobfuscated, nothing to remap).

Needs the /opt/mc and /opt/jdk25 layout from render-loop/mc-cache/setup.sh. Elsewhere (a Mac with the game installed)
set C3_CLASSPATH to the 26.2 client jar, its libraries, Fabric Loader and the Fabric API modules, joined with ":",
C3_JAVAC to a JDK 25 javac, and C3_SHADER_JARS to a folder with the Iris and Sodium jars.
Writes .build/chunks3.jar, or .build/javac.log and a per-file error count.
"""
import collections, os, pathlib, re, shutil, subprocess, sys, zipfile

here = pathlib.Path(__file__).resolve().parent
out = here / ".build"
classes = out / "classes"
src, res = here / "src/main/java", here / "src/main/resources"
cp = os.environ.get("C3_CLASSPATH") or pathlib.Path("/opt/mc/compile-client.cp").read_text().strip()
# Iris and Sodium: compiled against only, never packed. The mod runs without either.
shader_jars = sorted(pathlib.Path(os.environ.get("C3_SHADER_JARS", "/tmp/irisjars")).glob("*.jar"))
if not shader_jars:
    sys.exit("need the Iris and Sodium jars for 26.2 to compile against: put them in /tmp/irisjars or set C3_SHADER_JARS")
cp = ":".join([cp, *map(str, shader_jars)])

shutil.rmtree(classes, ignore_errors=True)
classes.mkdir(parents=True)
files = [str(f) for f in src.rglob("*.java")]
# The code still says @javax.annotation.Nullable; a local stand-in avoids pulling in jsr305.
stub = out / "stubs/javax/annotation/Nullable.java"
stub.parent.mkdir(parents=True, exist_ok=True)
stub.write_text("package javax.annotation; public @interface Nullable {}")
run = subprocess.run([os.environ.get("C3_JAVAC", "/opt/jdk25/lib/jvm/bin/javac"), "--release", "25", "-proc:none", "-Xmaxerrs", "100000",
                      "-Xlint:none", "-d", str(classes), "-cp", cp, str(stub), *files],
                     capture_output=True, text=True)
(out / "javac.log").write_text(run.stderr)
if run.returncode:
    errors = collections.Counter(re.findall(r"^(.*?\.java):\d+: error:", run.stderr, re.M))
    for f, n in errors.most_common():
        print(f"{n:4} {pathlib.Path(f).relative_to(src)}")
    sys.exit(f"{sum(errors.values())} errors in {len(errors)} files (.build/javac.log)")

values = {"mod_id": "chunks3", "mod_version": "0.2.0-elysium.1", "mod_name": "Chunks3",
          "mod_license": "LGPL-3.0-only", "loader_version": "0.19.5", "minecraft_version": "26.2",
          "java_version": "25", "sodium_fabric_breaks": "0.0.0", "iris_fabric_breaks": "0.0.0"}
with zipfile.ZipFile(out / "chunks3.jar", "w", zipfile.ZIP_DEFLATED) as jar:
    for root in (classes, res):
        for f in root.rglob("*"):
            if not f.is_file():
                continue
            name = f.relative_to(root).as_posix()
            if name.endswith(".json") and root == res:
                text = re.sub(r"\$\{(\w+)\}", lambda m: values.get(m[1], m[0]), f.read_text())
                jar.writestr(name, text.replace("JAVA_21", "JAVA_25"))
            else:
                jar.write(f, name)
    for licence in ("COPYING", "COPYING.LESSER", "CREDITS.md"):
        jar.write(here / licence, licence)
print(f"wrote {out / 'chunks3.jar'}")
