import hashlib, json, zipfile, pathlib
T = pathlib.Path("/mnt/project-files/teton-1to1")
M = pathlib.Path("/mnt/project-files/chunks3-26.2/mac")
api = pathlib.Path("/opt/mc/cache/fabric-api-0.161.0+26.2.jar").read_bytes()
index = {"formatVersion": 1, "game": "minecraft", "versionId": "2", "name": "Teton 1to1 test 2",
  "files": [{"path": "mods/fabric-api-0.161.0+26.2.jar", "fileSize": len(api),
    "hashes": {"sha1": hashlib.sha1(api).hexdigest(), "sha512": hashlib.sha512(api).hexdigest()},
    "downloads": ["https://cdn.modrinth.com/data/P7dR8mSH/versions/ewUK83HI/fabric-api-0.161.0%2B26.2.jar"]}],
  "dependencies": {"minecraft": "26.2", "fabric-loader": "0.19.5"}}
with zipfile.ZipFile("teton-1to1-test-2.mrpack", "w", zipfile.ZIP_STORED) as z:
    z.writestr("modrinth.index.json", json.dumps(index, indent=1))
    z.writestr("overrides/options.txt", 'version:4903\npreferredGraphicsBackend:"opengl"\nonboardAccessibility:false\n')
    z.write("chunks3-teton.jar", "overrides/mods/chunks3-teton.jar")
    z.write(M / "chunks3.jar", "overrides/mods/chunks3.jar")
    for f in ("COPYING", "COPYING.LESSER", "CREDITS.md"):
        z.write(M / f, f"overrides/{f}")
    for folder, dest in ((T / "tiles", "teton_tiles"), (T / "far", "teton_tiles/far")):
        for f in sorted(folder.rglob("*")):
            if f.is_file():
                z.write(f, f"overrides/config/{dest}/{f.relative_to(folder)}")
print(pathlib.Path("teton-1to1-test-2.mrpack").stat().st_size)
