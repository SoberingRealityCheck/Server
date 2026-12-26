#!/usr/bin/env python3
"""Build the `earth` pack for 1:1 jobs: the Chunks3 engine, the earth generator, its content mods and Illuminate.

    python3 earth_pack.py CHECKOUT ILLUMINATE_CHECKOUT OUT.mrpack
    python3 render.py pack earth OUT.mrpack

CHECKOUT is a checkout of this repo that has experiments/earth and experiments/chunks3. Needs /opt/mc and /opt/jdk25
(render-loop's mc-cache/setup.sh), numpy, scipy, pyyaml and Pillow. Our own jars get fixed names, so a job can replace just one of them:
chunks3.jar, chunks3test.jar, earthgen.jar, elysium_atlas.jar, elysium_flora.jar, elysium_fauna.jar.
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

CACHE = Path("/opt/mc/cache")
JDK = "/opt/jdk25/lib/jvm"
# Content mods the ecoregion tables draw on, then what the shader needs. Distant Horizons stays out:
# Chunks3 draws its own far land and switches its shader support off when it finds DH.
CONTENT = ("fabric-api-", "Terralith", "tectonic", "lithostitched", "BiomesOPlenty", "GlitchCore", "TerraBlender", "WilderWild",
           "FrozenLib", "terrestria", "Nullscape", "naturalist", "geckolib", "cloth-config", "yet_another")
CLIENT_ONLY = ("sodium-fabric-", "iris-fabric-")
SHADER_OPTIONS = {"ILL_WORLD_METRES_PER_BLOCK": "1", "ILL_EARTH_FRAME": "0"}


def run(*command: object, cwd: Path, **env: str) -> None:
    clean = {k: v for k, v in os.environ.items() if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS")}
    subprocess.run([str(c) for c in command], cwd=cwd, env=clean | {"JAVA_HOME": JDK} | env, check=True)


def build_jars(repo: Path, out: Path) -> None:
    shaders = out / "shader-jars"
    shaders.mkdir()
    for prefix in CLIENT_ONLY:
        shutil.copy(next(CACHE.glob(prefix + "*.jar")), shaders)
    chunks3 = repo / "experiments/chunks3"
    run(sys.executable, chunks3 / "build.py", cwd=repo, C3_SHADER_JARS=str(shaders))
    shutil.rmtree(shaders)
    shutil.copy(chunks3 / ".build/chunks3.jar", out)
    run(chunks3 / "tools/build_test_mod.sh", out / "chunks3test.jar", cwd=repo)
    run(repo / "minecraft/elysium-atlas/build.sh", cwd=repo, OUT=str(out / "elysium_atlas.jar"),
        MC_CLIENT_JAR="/opt/mc/minecraft-client.jar")
    run(repo / "experiments/earth/build.sh", out / "earthgen.jar", out / "elysium_atlas.jar", cwd=repo)
    for name in ("elysium_flora.jar", "elysium_fauna.jar"):
        shutil.copy(repo / "minecraft/overrides/mods" / name, out)


def public_mods(repo: Path) -> tuple[dict, list[dict]]:
    """Index entries, by link and hash, for the mods the pack takes from Modrinth."""
    import yaml

    pack = yaml.safe_load((repo / "minecraft/pack.yaml").read_text())
    files = []
    for prefix in CONTENT + CLIENT_ONLY:
        entry = next(m for m in pack["mods"] if m.get("file", "").startswith(prefix))
        blob = (CACHE / entry["file"]).read_bytes()
        if hashlib.sha512(blob).hexdigest() != entry["sha512"].lower():
            raise SystemExit(f"{entry['file']} in {CACHE} does not match pack.yaml")
        server = "unsupported" if prefix in CLIENT_ONLY else "required"
        files.append({"path": f"mods/{entry['file']}", "hashes": {"sha512": entry["sha512"].lower()},
                      "env": {"client": "required", "server": server}, "downloads": [entry["url"]], "fileSize": len(blob)})
    return pack, files


def main() -> None:
    if len(sys.argv) != 4:
        raise SystemExit(__doc__)
    repo, illuminate, out = (Path(a).resolve() for a in sys.argv[1:])
    pack, files = public_mods(repo)
    commit = lambda d: subprocess.run(["git", "-C", d, "rev-parse", "--short", "HEAD"], capture_output=True, text=True, check=True).stdout.strip()
    with tempfile.TemporaryDirectory() as tmp:
        jars = Path(tmp)
        build_jars(repo, jars)
        run(sys.executable, "tools/build.py", "--better-night", next((repo / "minecraft/client-overrides/resourcepacks").glob("Better_Night*.zip")),
            cwd=illuminate)
        shader = illuminate / "dist" / f"Illuminate-{(illuminate / 'VERSION').read_text().strip()}.zip"
        index = {"formatVersion": 1, "game": "minecraft", "name": "Elysium 1:1 test", "files": files,
                 "versionId": f"server-{commit(repo)}-illuminate-{commit(illuminate)}",
                 "dependencies": {"minecraft": pack["minecraft"], "fabric-loader": pack["loader_version"]}}
        with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
            z.writestr("modrinth.index.json", json.dumps(index, indent=1))
            for jar in sorted(jars.glob("*.jar")):
                z.write(jar, f"overrides/mods/{jar.name}")
            for config in ("biomesoplenty", "terrestria", "wilderwild"):
                for p in sorted((repo / "minecraft/overrides/config" / config).rglob("*")):
                    if p.is_file():
                        z.write(p, f"overrides/config/{config}/{p.relative_to(repo / 'minecraft/overrides/config' / config)}")
            z.write(shader, f"client-overrides/shaderpacks/{shader.name}")
            z.writestr(f"client-overrides/shaderpacks/{shader.name}.txt",
                       "".join(f"{k}={v}\n" for k, v in SHADER_OPTIONS.items()))
    print(f"wrote {out}: {index['versionId']}, {out.stat().st_size / 1e6:.0f} MB")


if __name__ == "__main__":
    main()
