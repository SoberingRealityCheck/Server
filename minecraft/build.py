#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# dependencies = ["pyyaml"]
# ///
"""Compile pack.yaml into dist/pack.mrpack (a Modrinth modpack).

The .mrpack format is a zip containing modrinth.index.json -- a manifest
listing every file with its download URL, hashes, size, and which side
(client/server) it belongs on -- plus an optional overrides/ directory of
files copied verbatim into the instance.

pack.yaml pins a URL and sha512 per entry, but the format also requires
sha1 and byte size, which can only be obtained from the artifact itself.
So this script downloads each file once, verifies the pinned sha512, and
derives the rest. Downloads are cached in .cache/ keyed by sha512, so
repeat builds are offline and instant.

A sha512 mismatch aborts the build. That is the point: a changed or
tampered artifact fails here rather than reaching the server.

Usage:
    ./build.py              # build dist/pack.mrpack + MODLIST.md
    ./build.py --check      # verify everything, write nothing
    ./build.py --offline    # fail rather than download anything

Run via `uv run --script build.py` (or just `./build.py`, uv's shebang
handles it) -- uv installs PyYAML into an isolated env automatically,
no venv or pip install needed.
"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import re
import shutil
import sys
import urllib.error
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path, PurePosixPath

import yaml

HERE = Path(__file__).resolve().parent
PACK_FILE = HERE / "pack.yaml"
OVERRIDES_DIR = HERE / "overrides"
CLIENT_OVERRIDES_DIR = HERE / "client-overrides"
SERVER_OVERRIDES_DIR = HERE / "server-overrides"
# Where the Global Packs mod looks, relative to the client instance.
GLOBAL_DATA_DIR = "global_packs/required_data"
GLOBAL_RESOURCE_DIR = "global_packs/required_resources"
LOCAL_MODS_DIR = HERE / "local-mods"
CACHE_DIR = HERE / ".cache"
DIST_DIR = HERE / "dist"
OUTPUT = DIST_DIR / "pack.mrpack"
MODLIST = HERE / "MODLIST.md"

FABRIC_META_LOADER = "https://meta.fabricmc.net/v2/versions/loader"
MODRINTH_API = "https://api.modrinth.com/v2"

# pack.yaml's `env` shorthand -> the modrinth.index.json env object.
# "unsupported" tells an installer to skip the file entirely on that
# side, which is how one manifest serves both server and clients.
ENV_MAP = {
    "both": {"client": "required", "server": "required"},
    "client": {"client": "required", "server": "unsupported"},
    "server": {"client": "unsupported", "server": "required"},
}


class BuildError(Exception):
    """Anything that should stop the build with a readable message."""


def fetch(url: str, timeout: int = 60) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "elysium-pack-build/1.0"})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return resp.read()
    except urllib.error.URLError as exc:
        raise BuildError(f"could not fetch {url}: {exc}") from exc


def resolve_loader_version(pinned: str, offline: bool) -> str:
    """Return the Fabric Loader version, resolving 'latest' if asked."""
    if pinned != "latest":
        return pinned
    if offline:
        raise BuildError(
            "loader_version is 'latest' but --offline was given. "
            "Pin an explicit version in pack.yaml."
        )
    data = json.loads(fetch(FABRIC_META_LOADER))
    stable = [v["version"] for v in data if v.get("stable")]
    if not stable:
        raise BuildError("no stable Fabric Loader version found upstream")
    resolved = stable[0]
    print(f"  loader_version: latest -> {resolved}  (pin this in pack.yaml)")
    return resolved


def cached_bytes(entry: dict, offline: bool) -> bytes:
    """Return the artifact's bytes, downloading only if not already cached.

    Cache keyed by sha512 rather than filename: if a pinned hash changes,
    that is a different artifact and gets a different cache slot, so a
    stale download can never masquerade as the new one.
    """
    expected = entry["sha512"].lower()
    slot = CACHE_DIR / expected[:16] / entry["file"]

    if slot.exists():
        blob = slot.read_bytes()
        if hashlib.sha512(blob).hexdigest() == expected:
            return blob
        slot.unlink()  # corrupt cache entry, refetch below

    if offline:
        raise BuildError(f"{entry['name']}: not cached and --offline was given")

    print(f"  downloading {entry['name']}")
    blob = fetch(entry["url"])

    actual = hashlib.sha512(blob).hexdigest()
    if actual != expected:
        raise BuildError(
            f"{entry['name']}: sha512 mismatch\n"
            f"    expected {expected}\n"
            f"    actual   {actual}\n"
            f"    url      {entry['url']}\n"
            "  The upstream artifact changed. Verify the new file on "
            "Modrinth before updating the hash in pack.yaml."
        )

    slot.parent.mkdir(parents=True, exist_ok=True)
    slot.write_bytes(blob)
    return blob


def build_file_entry(entry: dict, dest_dir: str, env: str, offline: bool) -> dict:
    blob = cached_bytes(entry, offline)
    return {
        "path": f"{dest_dir}/{entry['file']}",
        "hashes": {
            "sha1": hashlib.sha1(blob).hexdigest(),
            "sha512": entry["sha512"].lower(),
        },
        "env": ENV_MAP[env],
        "downloads": [entry["url"]],
        "fileSize": len(blob),
    }


def local_override_bytes(entry: dict) -> bytes:
    """Read and verify a mod JAR shipped from the pack's overrides folder."""
    if not isinstance(entry.get("local_file"), str):
        raise BuildError(f"{entry['name']}: local_file must be a relative path")
    relative = PurePosixPath(entry["local_file"])
    if relative.is_absolute() or ".." in relative.parts:
        raise BuildError(f"{entry['name']}: local_file must stay inside overrides/")

    overrides_root = OVERRIDES_DIR.resolve()
    path = OVERRIDES_DIR.joinpath(*relative.parts).resolve()
    if not path.is_relative_to(overrides_root):
        raise BuildError(f"{entry['name']}: local_file must stay inside overrides/")
    if not path.is_file():
        raise BuildError(f"{entry['name']}: local override not found: {path}")
    blob = path.read_bytes()
    actual = hashlib.sha512(blob).hexdigest()
    if actual != entry["local_sha512"].lower():
        raise BuildError(
            f"{entry['name']}: local override sha512 mismatch\n"
            f"    expected {entry['local_sha512'].lower()}\n"
            f"    actual   {actual}\n"
            f"    file     {path}"
        )
    return blob


def validate(pack: dict) -> None:
    """Catch manifest mistakes before any network work happens."""
    for key in ("name", "version", "minecraft", "loader", "loader_version"):
        if not pack.get(key):
            raise BuildError(f"pack.yaml is missing required key: {key}")

    if pack["loader"] != "fabric":
        raise BuildError(
            f"loader is {pack['loader']!r}; this script only emits Fabric "
            "dependencies. Extend DEPENDENCY_KEY below to support others."
        )

    seen: dict[str, str] = {}
    for entry in pack.get("mods", []):
        for key in ("name", "file", "url", "sha512"):
            if not entry.get(key):
                raise BuildError(f"mod entry {entry.get('name', '?')} missing {key}")
        if entry.get("env") not in ENV_MAP:
            raise BuildError(
                f"{entry['name']}: env must be one of {sorted(ENV_MAP)}, "
                f"got {entry.get('env')!r}"
            )
        if entry["file"] in seen:
            raise BuildError(
                f"duplicate filename {entry['file']} "
                f"({seen[entry['file']]} and {entry['name']})"
            )
        seen[entry["file"]] = entry["name"]
        if "local_file" in entry:
            if not re.fullmatch(r"[0-9a-fA-F]{128}", str(entry.get("local_sha512", ""))):
                raise BuildError(
                    f"{entry['name']}: local_file requires a 128-digit SHA-512 "
                    "in local_sha512"
                )
            if entry["local_file"] != f"mods/{entry['file']}":
                raise BuildError(
                    f"{entry['name']}: local_file must be mods/{entry['file']}"
                )
            local_override_bytes(entry)

    for entry in pack.get("datapacks", []):
        for key in ("name", "file", "url", "sha512"):
            if not entry.get(key):
                raise BuildError(f"datapack {entry.get('name', '?')} missing {key}")

    # Filenames must be unique within a destination directory, not just
    # within `mods` -- two shaderpacks sharing a name would silently
    # overwrite each other in shaderpacks/.
    seen_shaders: dict[str, str] = {}
    for entry in pack.get("shaderpacks", []):
        for key in ("name", "file", "url", "sha512"):
            if not entry.get(key):
                raise BuildError(f"shaderpack {entry.get('name', '?')} missing {key}")
        if entry["file"] in seen_shaders:
            raise BuildError(
                f"duplicate shaderpack filename {entry['file']} "
                f"({seen_shaders[entry['file']]} and {entry['name']})"
            )
        seen_shaders[entry["file"]] = entry["name"]

    seen_resourcepacks: dict[str, str] = {}
    for entry in pack.get("resourcepacks", []):
        for key in ("name", "file", "url", "sha512"):
            if not entry.get(key):
                raise BuildError(f"resourcepack {entry.get('name', '?')} missing {key}")
        if entry["file"] in seen_resourcepacks:
            raise BuildError(
                f"duplicate resourcepack filename {entry['file']} "
                f"({seen_resourcepacks[entry['file']]} and {entry['name']})"
            )
        seen_resourcepacks[entry["file"]] = entry["name"]

    # server.properties holds exactly one resource-pack URL, so two
    # flagged entries have no correct answer. Fail loudly rather than
    # silently pushing whichever sorted first.
    for d in pack.get("datapacks", []):
        rp = d.get("resourcepack")
        if isinstance(rp, dict):
            for key in ("file", "url", "sha512"):
                if not rp.get(key):
                    raise BuildError(f"{d['name']}: resourcepack missing {key}")
    flagged = [d["name"] for d in pack.get("datapacks", [])
               if d.get("resourcepack")]
    if len(flagged) > 1:
        raise BuildError(
            "only one datapack may set `resourcepack: true` -- a server "
            f"can push a single resource pack. Flagged: {', '.join(flagged)}"
        )


def build_index(pack: dict, offline: bool) -> dict:
    files = []

    for entry in pack.get("mods", []):
        if "local_file" in entry:
            local_override_bytes(entry)
        else:
            files.append(build_file_entry(entry, "mods", entry["env"], offline))

    for entry in pack.get("datapacks", []):
        files.append(build_file_entry(entry, "world/datapacks", "server", offline))
        # A singleplayer world never reads that folder, so clients get a
        # second copy for the Global Packs mod to load into every world
        # (config in client-overrides/config/global_packs.toml).
        files.append(build_file_entry(entry, GLOBAL_DATA_DIR, "client", offline))
        # The assets: a server pushes them on join (write_resourcepack_env
        # below), and singleplayer gets them as a Global Packs resource pack.
        assets = entry.get("resourcepack")
        if isinstance(assets, dict):
            files.append(build_file_entry(
                {"name": f"{entry['name']} resource pack", **assets},
                GLOBAL_RESOURCE_DIR, "client", offline))
        elif assets:
            files.append(build_file_entry(entry, GLOBAL_RESOURCE_DIR, "client", offline))

    # Shader packs are always client-only: they are GLSL for the player's
    # GPU and the server has no renderer. Iris (a normal client mod)
    # loads them.
    for entry in pack.get("shaderpacks", []):
        files.append(build_file_entry(entry, "shaderpacks", "client", offline))

    # Resource packs are installed for clients but are not auto-enabled:
    # .mrpack has no mechanism to turn a player's resource pack on.
    for entry in pack.get("resourcepacks", []):
        files.append(build_file_entry(entry, "resourcepacks", "client", offline))

    return {
        "formatVersion": 1,
        "game": "minecraft",
        "versionId": pack["version"],
        "name": pack["name"],
        "summary": " ".join(pack.get("summary", "").split()),
        "files": files,
        "dependencies": {
            "minecraft": pack["minecraft"],
            "fabric-loader": pack["loader_version"],
        },
    }


def local_mod_jars() -> list[tuple[str, str, bytes]]:
    """Zip each folder in local-mods/ into a mod jar.

    Returns (prefix, jar name, bytes) for each one. A local mod is just
    a source tree: a fabric.mod.json plus whatever data or assets it
    carries. Which side gets it comes from the "environment" key in its
    fabric.mod.json. The jar is built the same way every time (sorted
    files, fixed timestamps) so a rebuild gives identical bytes.

    Why a jar and not a resource pack: Fabric loads every mod's assets
    for all players with no setting to turn on. A resource pack would be
    a toggle each player has to find.
    """
    side_prefix = {"client": "client-overrides", "server": "server-overrides"}
    out = []
    if not LOCAL_MODS_DIR.is_dir():
        return out
    for src in sorted(p for p in LOCAL_MODS_DIR.iterdir() if p.is_dir()):
        meta = json.loads((src / "fabric.mod.json").read_text())
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as jar:
            for path in sorted(src.rglob("*")):
                if path.is_file():
                    info = zipfile.ZipInfo(str(path.relative_to(src)), (2026, 1, 1, 0, 0, 0))
                    info.compress_type = zipfile.ZIP_DEFLATED
                    jar.writestr(info, path.read_bytes())
        prefix = side_prefix.get(meta.get("environment"), "overrides")
        out.append((prefix, f"{src.name}.jar", buf.getvalue()))
    return out


def write_mrpack(index: dict) -> None:
    # not in git: they hold art that may not be passed on (see pack.yaml)
    for jar, folder in (("elysium_north", "elysium-north"), ("elysium_netherlife", "elysium-netherlife")):
        if (OVERRIDES_DIR / f"mods/{jar}.jar").is_file():
            continue
        missing = f"overrides/mods/{jar}.jar is missing"
        # set only by the pull request check on GitHub, which can never have the jar; its pack is not for playing
        if os.environ.get("ELYSIUM_CHECK_ONLY") != "1":
            raise BuildError(f"{missing}: run {folder}/build.sh first")
        print(f"::warning::{missing}, so this pack is incomplete. It only checks the rest: do not play or publish it.")
    DIST_DIR.mkdir(exist_ok=True)
    if OUTPUT.exists():
        OUTPUT.unlink()

    with zipfile.ZipFile(OUTPUT, "w", zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("modrinth.index.json", json.dumps(index, indent=2))

        # overrides/ applies to both sides; client-overrides/ is layered
        # on top for clients only. Client-only config -- Iris settings,
        # for instance -- belongs in the latter so the server never sees
        # files it has no use for. server-overrides/ is the mirror image:
        # files only the server needs, like extra datapacks.
        for src, prefix in (
            (OVERRIDES_DIR, "overrides"),
            (CLIENT_OVERRIDES_DIR, "client-overrides"),
            (SERVER_OVERRIDES_DIR, "server-overrides"),
        ):
            if not src.is_dir():
                continue
            for path in sorted(src.rglob("*")):
                if path.is_file() and path.name != ".gitkeep":
                    zf.write(path, f"{prefix}/{path.relative_to(src)}")

        # Our own world datapacks, copied for singleplayer the same way.
        local_packs = SERVER_OVERRIDES_DIR / "world" / "datapacks"
        for path in sorted(local_packs.rglob("*")):
            if path.is_file() and path.name != ".gitkeep":
                zf.write(path, f"client-overrides/{GLOBAL_DATA_DIR}/{path.relative_to(local_packs)}")

        for prefix, name, data in local_mod_jars():
            zf.writestr(f"{prefix}/mods/{name}", data)


def write_resourcepack_env(pack: dict, index: dict, offline: bool) -> str | None:
    """Emit dist/resourcepack.env for the server-pushed resource pack.

    A combined data+resource pack needs its assets on the client, but
    Minecraft can deliver them itself: point the server at a URL and
    every player is prompted on join. That beats shipping a copy in the
    .mrpack, which lands the file in resourcepacks/ but cannot enable it
    -- leaving the player a manual toggle to discover.

    The URL and SHA1 are derived from the same pinned entry the server
    installs, so they cannot drift from it. docker-compose.yml reads this
    file; it is regenerated on every build.
    """
    flagged = [d for d in pack.get("datapacks", []) if d.get("resourcepack")]
    DIST_DIR.mkdir(exist_ok=True)
    target = DIST_DIR / "resourcepack.env"

    if not flagged:
        # Write an empty file rather than none: compose reads this path,
        # and a stale file from a previous build would keep pushing a
        # pack that is no longer in the manifest.
        target.write_text("# no datapack is flagged `resourcepack: true`\n")
        return None

    entry = flagged[0]
    # Minecraft's server.properties supports exactly one resource pack
    # URL, so validate() rejects a second flagged entry rather than
    # silently picking one.
    #
    # `resourcepack: true` means the datapack zip carries the assets
    # itself. A mapping (file/url/sha512) means the author ships the
    # resource pack as a separate download, so push that one instead.
    rp = entry["resourcepack"]
    if isinstance(rp, dict):
        rp_url = rp["url"]
        named = {**rp, "name": f"{entry['name']} resource pack"}
        sha1 = hashlib.sha1(cached_bytes(named, offline)).hexdigest()
    else:
        rp_url = entry["url"]
        sha1 = next(
            f["hashes"]["sha1"] for f in index["files"]
            if f["path"] == f"world/datapacks/{entry['file']}"
        )
    target.write_text(
        "# GENERATED by build.py -- do not edit.\n"
        "# Read by docker-compose.yml as an env_file.\n"
        f"# Source: {entry['name']} in pack.yaml\n"
        f"RESOURCE_PACK={rp_url}\n"
        f"RESOURCE_PACK_SHA1={sha1}\n"
    )
    return entry["name"]


def write_modlist(pack: dict, index: dict) -> None:
    """Regenerate the human-readable list. Never edit MODLIST.md by hand --
    it is derived from pack.yaml and overwritten on every build."""
    side = {"both": "client + server", "client": "client only", "server": "server only"}
    lines = [
        f"# {pack['name']} -- contents",
        "",
        "<!-- GENERATED by build.py from pack.yaml. Do not edit by hand. -->",
        "",
        f"Minecraft {pack['minecraft']} / Fabric Loader {pack['loader_version']}",
        f"Pack version {pack['version']}",
        "",
        "## Mods",
        "",
        "| Mod | Side | Why |",
        "|---|---|---|",
    ]
    for entry in pack.get("mods", []):
        reason = " ".join(entry.get("reason", "").split())
        lines.append(f"| {entry['name']} | {side[entry['env']]} | {reason} |")

    if pack.get("shaderpacks"):
        lines += ["", "## Shader packs", "",
                  "Client only, and **not enabled by default** -- turn one on "
                  "under Video Settings -> Shaders.", "",
                  "| Shader pack | Notes |", "|---|---|"]
        for entry in pack["shaderpacks"]:
            reason = " ".join(entry.get("reason", "").split())
            lines.append(f"| {entry['name']} | {reason} |")

    if pack.get("resourcepacks"):
        lines += ["", "## Resource packs", "",
                  "Client only. Turn them on or off under Options -> Resource "
                  "Packs; `client-overrides/options.txt` sets the ones on by "
                  "default.", "",
                  "| Resource pack | Notes |", "|---|---|"]
        for entry in pack["resourcepacks"]:
            reason = " ".join(entry.get("reason", "").split())
            lines.append(f"| {entry['name']} | {reason} |")

    if pack.get("datapacks"):
        lines += ["", "## Datapacks", "", "| Datapack | Side |", "|---|---|"]
        for entry in pack["datapacks"]:
            where = ("server + singleplayer (data and resource pack)"
                     if entry.get("resourcepack") else "server + singleplayer")
            lines.append(f"| {entry['name']} | {where} |")

    local = [(p.name, json.loads((p / "fabric.mod.json").read_text()))
             for p in sorted(LOCAL_MODS_DIR.iterdir())
             if p.is_dir()] if LOCAL_MODS_DIR.is_dir() else []
    if local:
        lines += ["", "## Built into the pack", "",
                  "Small mods made for this pack. Source is in `local-mods/`.", "",
                  "| Mod | Side | What it does |", "|---|---|---|"]
        for folder, meta in local:
            env = {"client": "client only", "server": "server only"}.get(
                meta.get("environment"), "client + server")
            lines.append(f"| {meta['name']} | {env} | {meta.get('description', '')} |")

    total = sum(f["fileSize"] for f in index["files"])
    lines += [
        "",
        f"{len(index['files'])} files, {total / 1_048_576:.1f} MiB total download.",
        "",
    ]
    MODLIST.write_text("\n".join(lines))


# --- Fabric dependency checking --------------------------------------
#
# Fabric resolves mod dependencies at launch and refuses to start if any
# are unsatisfiable. That check happens on the server, minutes after a
# build, and reports one failure at a time. Doing the same check here --
# against the real `fabric.mod.json` inside each jar, not a guess about
# what a version probably requires -- surfaces every conflict at once,
# before anything is deployed.

def parse_semver(v: str) -> tuple[int, ...] | None:
    """Numeric version components, or None if not parseable.

    Build metadata (`+26.2`) and prerelease tags (`-beta.1`) are dropped:
    semver orders on the numeric core, and mod versions here carry the
    Minecraft version as build metadata.

    Every component is kept, not just the first three. Minecraft mods
    routinely use four (Waystones ships 26.2.0.9, Balm 26.2.0.2), and
    truncating to three made every 26.2.0.x version compare equal --
    which silently passed `>=26.2.0.6` against 26.2.0.2.
    """
    core = v.split("+", 1)[0].split("-", 1)[0].strip()
    if not core:
        return None
    out = []
    for p in core.split("."):
        if not p.isdigit():
            return None
        out.append(int(p))
    return tuple(out)


def compare_versions(a: tuple[int, ...], b: tuple[int, ...]) -> int:
    """-1/0/1, zero-padding so 1.2 and 1.2.0 compare equal."""
    n = max(len(a), len(b))
    a = a + (0,) * (n - len(a))
    b = b + (0,) * (n - len(b))
    return (a > b) - (a < b)


def satisfies_predicate(version: str, pred: str) -> bool | None:
    """Does `version` satisfy one Fabric predicate? None = unparseable."""
    pred = pred.strip()
    if pred in ("*", ""):
        return True

    for op in (">=", "<=", "!=", "==", ">", "<", "=", "^", "~"):
        if pred.startswith(op):
            target_raw = pred[len(op):].strip()
            break
    else:
        op, target_raw = "=", pred

    # x-ranges: 1.2.x / 1.2.* match any patch within 1.2. Only the core
    # counts: in ZConfig's `1.0.0+26.x` the x is build metadata.
    if any(c in target_raw.split("+", 1)[0] for c in "xX*"):
        prefix = target_raw.replace("*", "x").replace("X", "x").split(".x")[0]
        return version.split("+")[0].startswith(prefix)

    a, b = parse_semver(version), parse_semver(target_raw)
    if a is None or b is None:
        return None

    c = compare_versions(a, b)
    if op == ">=":
        return c >= 0
    if op == "<=":
        return c <= 0
    if op == ">":
        return c > 0
    if op == "<":
        return c < 0
    if op == "!=":
        return c != 0
    if op in ("=", "=="):
        return c == 0
    if op == "^":
        # compatible-with: same major, at least the given version
        return c >= 0 and a[0] == b[0]
    if op == "~":
        # approximately: same major.minor, at least the given version
        return c >= 0 and a[:2] == b[:2]
    return None


def satisfies(version: str, spec) -> bool | None:
    """Fabric allows a string or a list (any-of). Space-separated
    predicates within one string are all-of."""
    if isinstance(spec, list):
        results = [satisfies(version, s) for s in spec]
        if any(r is True for r in results):
            return True
        return None if any(r is None for r in results) else False

    parts = str(spec).split()
    results = [satisfies_predicate(version, p) for p in parts]
    if any(r is False for r in results):
        return False
    return None if any(r is None for r in results) else True


def record_version(out: dict, mod_id: str, version: str) -> None:
    """Keep the highest version when an id appears more than once.

    Mods bundle their dependencies as nested jars, so the same id -- most
    often fabric-api -- shows up several times at different versions.
    Fabric resolves that by loading the highest one, so recording the
    last one seen would invent conflicts against a version that never
    actually loads.
    """
    have = out.get(mod_id)
    if have is None:
        out[mod_id] = version
        return
    a, b = parse_semver(have), parse_semver(version)
    if a is not None and b is not None and b > a:
        out[mod_id] = version


def read_fabric_metadata(blob: bytes, out: dict, depends: dict,
                         breaks: dict | None = None) -> None:
    """Collect ids/versions and declared dependencies from a mod jar.

    Recurses into nested jars: Fabric API ships its modules as jars
    inside the outer jar, and mods routinely depend on those module ids
    directly. Skipping them would report a pile of false conflicts.
    """
    try:
        zf = zipfile.ZipFile(io.BytesIO(blob))
    except zipfile.BadZipFile:
        return
    if "fabric.mod.json" not in zf.namelist():
        return
    try:
        meta = json.loads(zf.read("fabric.mod.json").decode("utf-8", "replace"))
    except (ValueError, KeyError):
        return

    mod_id, version = meta.get("id"), str(meta.get("version", ""))
    if mod_id:
        record_version(out, mod_id, version)
        for provided in meta.get("provides", []):
            record_version(out, provided, version)
        # Only top-level mods' dependencies are checked. A nested jar's
        # requirements are the bundling mod's problem to have satisfied,
        # and its own bundled copy is right there beside it.
        if meta.get("depends") and depends is not None:
            depends[mod_id] = meta["depends"]
        # `breaks` is a hard incompatibility: Fabric refuses to start if
        # the named mod is present at a matching version. It is a
        # separate field from `depends`, and reading only the latter is
        # how "World Map breaks Minimap <26.4.0" went unnoticed.
        if meta.get("breaks") and breaks is not None:
            breaks[mod_id] = meta["breaks"]

    for nested in meta.get("jars", []):
        path = nested.get("file")
        if path and path in zf.namelist():
            read_fabric_metadata(zf.read(path), out, depends, breaks)


def warn_java_drift(pack: dict) -> None:
    """Warn if pack.yaml's java version disagrees with the compose image.

    These are two declarations of the same fact in two files, which is a
    standing invitation to drift. Checking is cheap; a check run against
    the wrong Java version is worse than no check at all, because it
    looks authoritative.
    """
    compose = HERE.parent / "docker-compose.yml"
    if not compose.is_file():
        return
    match = re.search(r"itzg/minecraft-server:java(\d+)", compose.read_text())
    if not match:
        return
    image_java, pack_java = match.group(1), str(pack.get("java", ""))
    if pack_java and image_java != pack_java:
        print(f"\n  warning: pack.yaml says java {pack_java}, but "
              f"docker-compose.yml runs itzg/minecraft-server:java{image_java}."
              f"\n           Dependency results below assume java "
              f"{pack_java} and may be wrong.")


def check_dependencies(pack: dict, offline: bool) -> int:
    """Verify each side's mod set independently. Returns problem count.

    Client and server get different subsets, so a dependency satisfied on
    one side can be missing on the other -- exactly the failure mode
    where a `both` mod is marked `server` and clients crash at launch.
    """
    print("\nChecking Fabric dependencies against each jar's fabric.mod.json")
    warn_java_drift(pack)
    problems = 0

    for side in ("server", "client"):
        wanted = [m for m in pack["mods"] if m["env"] in (side, "both")]
        # The runtime environment mods can depend on but that no jar
        # provides. `java` must match the JRE actually running the server
        # -- the tag on the itzg image in docker-compose.yml -- or this
        # check reports conflicts against a Java version nothing uses.
        available: dict[str, str] = {
            "minecraft": pack["minecraft"],
            "fabricloader": pack["loader_version"],
            "java": str(pack.get("java", 21)),
        }
        declared: dict[str, dict] = {}
        breaks: dict[str, dict] = {}

        for entry in wanted:
            read_fabric_metadata(
                local_override_bytes(entry) if "local_file" in entry
                else cached_bytes(entry, offline),
                available, declared, breaks
            )

        print(f"\n  [{side}] {len(wanted)} mods, "
              f"{len(available)} resolvable ids")

        for mod_id, deps in sorted(declared.items()):
            for dep_id, spec in deps.items():
                have = available.get(dep_id)
                if have is None:
                    print(f"    MISSING  {mod_id} needs {dep_id} {spec}")
                    problems += 1
                    continue
                ok = satisfies(have, spec)
                if ok is False:
                    print(f"    CONFLICT {mod_id} needs {dep_id} {spec}, "
                          f"have {have}")
                    problems += 1
                elif ok is None:
                    print(f"    unchecked {mod_id} needs {dep_id} {spec} "
                          f"(have {have}) -- could not parse range")

        # Incompatibilities: a match here is a failure, the inverse of
        # the dependency case above.
        for mod_id, entries in sorted(breaks.items()):
            for bad_id, spec in entries.items():
                have = available.get(bad_id)
                if have is None:
                    continue  # not present, so nothing to conflict with
                hit = satisfies(have, spec)
                if hit is True:
                    print(f"    BREAKS   {mod_id} is incompatible with "
                          f"{bad_id} {spec}, but {have} is present")
                    problems += 1
                elif hit is None:
                    print(f"    unchecked {mod_id} breaks {bad_id} {spec} "
                          f"(have {have}) -- could not parse range")

    if problems:
        print(f"\n{problems} dependency problem(s). Fabric will refuse to "
              f"start. Use --resolve <slug> to find newer builds.")
    else:
        print("\nAll declared dependencies satisfied on both sides.")
    return problems


# --- Side (env) checking ---------------------------------------------
#
# --check-deps can only reason about mods that are present: it verifies
# that everything in a set has its declared dependencies satisfied. A mod
# wrongly marked server-only is simply absent from the client set, so it
# declares nothing and violates nothing -- invisible to that check, and
# visible to players only as a feature that silently does not work.
#
# Modrinth publishes each project's client_side/server_side requirement.
# Comparing our `env` against that catches exactly the missing-but-should
# -be-present case.

PROJECT_ID_RE = re.compile(r"cdn\.modrinth\.com/data/([^/]+)/")


def fetch_project_sides(project_ids: list[str]) -> dict[str, dict]:
    """Fetch client_side/server_side for many projects at once."""
    out: dict[str, dict] = {}
    # Chunked: the ids go in the query string, and a few dozen 8-char IDs
    # plus JSON encoding gets long enough to be worth not finding out.
    for i in range(0, len(project_ids), 25):
        chunk = project_ids[i:i + 25]
        query = urllib.parse.urlencode({"ids": json.dumps(chunk)})
        for proj in json.loads(fetch(f"{MODRINTH_API}/projects?{query}")):
            out[proj["id"]] = proj
    return out


def check_env(pack: dict) -> int:
    """Compare each mod's `env` against what Modrinth declares."""
    print("\nChecking `env` against Modrinth's declared sides")

    entries = []
    for entry in pack.get("mods", []):
        m = PROJECT_ID_RE.search(entry.get("url", ""))
        if m:
            entries.append((m.group(1), entry))
        else:
            print(f"  skipped  {entry['name']} -- not a Modrinth CDN URL")

    projects = fetch_project_sides([pid for pid, _ in entries])
    problems = 0

    for pid, entry in entries:
        proj = projects.get(pid)
        if proj is None:
            print(f"  skipped  {entry['name']} -- project {pid} not found")
            continue

        env = entry["env"]
        included = {"client": env in ("client", "both"),
                    "server": env in ("server", "both")}
        override = entry.get("env_override")

        for side in ("client", "server"):
            declared = proj.get(f"{side}_side", "optional")

            if declared == "required" and not included[side]:
                if override:
                    print(f"  allowed  {entry['name']}: upstream requires "
                          f"{side}, env={env} -- override: {override}")
                    continue
                print(f"  MISSING  {entry['name']}: upstream marks {side}_side "
                      f"'required' but env={env} excludes {side}")
                problems += 1

            elif declared == "unsupported" and included[side]:
                if override:
                    print(f"  allowed  {entry['name']}: upstream marks {side} "
                          f"unsupported, env={env} -- override: {override}")
                    continue
                print(f"  EXTRA    {entry['name']}: upstream marks {side}_side "
                      f"'unsupported' but env={env} ships it to {side}")
                problems += 1

    if problems:
        print(f"\n{problems} env problem(s). A mod missing from a side does "
              f"not error -- it silently does nothing. Fix `env` in "
              f"pack.yaml, or set `env_override: \"why\"` if deliberate.")
    else:
        print("\nEvery mod's env agrees with Modrinth's declared sides.")
    return problems


def resolve_project(slug: str, mc_version: str, loader: str) -> str:
    """Print a ready-to-paste pack.yaml block for a Modrinth project.

    Prints rather than editing pack.yaml in place: PyYAML cannot
    round-trip a file without discarding its comments, and the reasoning
    recorded in those comments is worth more than the typing saved.
    """
    # Modrinth expects these filters as JSON arrays, percent-encoded.
    # Interpolating `["fabric"]` straight into the URL leaves the
    # brackets and quotes raw and the API answers 400.
    query = urllib.parse.urlencode({
        "loaders": json.dumps([loader]),
        "game_versions": json.dumps([mc_version]),
    })
    versions = json.loads(fetch(f"{MODRINTH_API}/project/{slug}/version?{query}"))
    if not versions:
        raise BuildError(
            f"no {loader} build of '{slug}' for Minecraft {mc_version}"
        )

    # The API returns newest first, but only among versions matching the
    # filters above -- so this is the newest compatible build, not merely
    # the newest build.
    v = versions[0]
    primary = next((f for f in v["files"] if f.get("primary")), v["files"][0])

    # Carry over name/env/reason from the entry already in pack.yaml, if
    # this project is one we track. Printing a default `env: server` and
    # trusting the reader to correct it is how a `both` mod silently
    # becomes server-only -- which breaks clients at launch, far from the
    # edit that caused it.
    existing = None
    project_id = v.get("project_id", "")
    if project_id:
        pack = yaml.safe_load(PACK_FILE.read_text())
        for entry in pack.get("mods", []):
            if f"/data/{project_id}/" in entry.get("url", ""):
                existing = entry
                break

    name = existing["name"] if existing else v.get("name", slug)
    env = existing["env"] if existing else "server"
    reason = " ".join(existing.get("reason", "").split()) if existing else ""

    print(f"  - name: \"{name}\"")
    print(f"    file: \"{primary['filename']}\"")
    print(f"    url: \"{primary['url']}\"")
    print(f"    sha512: \"{primary['hashes']['sha512']}\"")
    if existing:
        print(f"    env: {env}")
        print(f"    reason: \"{reason}\"" if reason else "    reason: \"\"")
    else:
        print("    env: server        # CHANGE ME: both | client | server")
        print("    reason: \"\"")
    print()
    if existing:
        print(f"# carried over env and reason from the existing "
              f"'{existing['name']}' entry", file=sys.stderr)
    print(f"# version {v['version_number']} ({v['version_type']}), "
          f"published {v['date_published'][:10]}", file=sys.stderr)

    required = [d for d in v.get("dependencies", [])
                if d.get("dependency_type") == "required"]
    if required:
        print("# required dependencies -- make sure pack.yaml satisfies these:",
              file=sys.stderr)
        for dep in required:
            pid = dep.get("project_id")
            try:
                proj = json.loads(fetch(f"{MODRINTH_API}/project/{pid}"))
                label = f"{proj.get('title', pid)} ({proj.get('slug', pid)})"
            except (BuildError, ValueError, KeyError, TypeError):
                # Purely an annotation -- a failed or malformed lookup
                # should degrade to the bare ID, never abort a resolve
                # that already produced a usable block.
                label = str(pid)
            print(f"#   - {label}", file=sys.stderr)
    return "ok"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true",
                        help="verify manifest and hashes, write nothing")
    parser.add_argument("--offline", action="store_true",
                        help="use only cached artifacts; never download")
    parser.add_argument("--clean", action="store_true",
                        help="delete the download cache and exit")
    parser.add_argument("--resolve", metavar="SLUG",
                        help="print an up-to-date pack.yaml block for a "
                             "Modrinth project (e.g. --resolve fabric-api)")
    parser.add_argument("--check-deps", action="store_true",
                        help="verify Fabric mod dependencies per side and "
                             "exit; catches what Fabric would reject at "
                             "launch")
    parser.add_argument("--check-env", action="store_true",
                        help="verify each mod's env against Modrinth's "
                             "declared client/server requirements; catches "
                             "mods missing from a side they belong on")
    args = parser.parse_args()

    if args.clean:
        shutil.rmtree(CACHE_DIR, ignore_errors=True)
        print(f"removed {CACHE_DIR}")
        return 0

    if args.resolve:
        try:
            pack = yaml.safe_load(PACK_FILE.read_text())
            resolve_project(args.resolve, pack["minecraft"], pack["loader"])
        except BuildError as exc:
            print(f"\nerror: {exc}", file=sys.stderr)
            return 1
        return 0

    try:
        pack = yaml.safe_load(PACK_FILE.read_text())
        validate(pack)

        print(f"Building {pack['name']} v{pack['version']}")
        pack["loader_version"] = resolve_loader_version(
            pack["loader_version"], args.offline
        )

        if args.check_env:
            return 1 if check_env(pack) else 0

        if args.check_deps:
            return 1 if check_dependencies(pack, args.offline) else 0

        index = build_index(pack, args.offline)

        if args.check:
            verified = len(index["files"]) + sum(
                "local_file" in entry for entry in pack.get("mods", [])
            )
            print(f"OK: {verified} files verified, nothing written")
            return 0

        write_mrpack(index)
        write_modlist(pack, index)
        pushed = write_resourcepack_env(pack, index, args.offline)

    except BuildError as exc:
        # Flush first: stdout is block-buffered when piped, so without this
        # the error lands above the progress lines it should follow.
        sys.stdout.flush()
        print(f"\nerror: {exc}", file=sys.stderr)
        return 1

    counts: dict[str, int] = {}
    for f in index["files"]:
        key = f"{f['env']['client']}/{f['env']['server']}"
        counts[key] = counts.get(key, 0) + 1

    print(f"\nwrote {OUTPUT.relative_to(HERE)} ({OUTPUT.stat().st_size:,} bytes)")
    print(f"wrote {MODLIST.relative_to(HERE)}")
    print(f"wrote dist/resourcepack.env" + (
        f" -- server will push {pushed} to clients" if pushed
        else " (no server resource pack)"))
    print(f"  {len(index['files'])} files total")
    for key, n in sorted(counts.items()):
        print(f"    {key}: {n}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
