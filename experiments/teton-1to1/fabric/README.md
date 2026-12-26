# teton: Chunks3 adapter for the 1:1 Grand Teton experiment

Minecraft 1.21.1, Fabric Loader 0.16.14, Fabric API 0.116.17+1.21.1, Java 21. Mod id `teton`.
The dimension `teton:teton` is cubic; 1 block = 1 m, Y = metres above sea level. The terrain comes from
`../core/src`, compiled into this mod.

**Status: never compiled or run.** Mojang's hosts were not reachable when it was written.

## Build

    ./build.sh                    # output: build/libs/teton-0.1.0.jar

`build.sh` copies `/home/user/pirut/mc-mods` (override with `CHUNKS3_SRC`) to `upstream/` without `.git`,
deletes the NeoForge and example projects from the copy, builds the Chunks3 Fabric jar with upstream's
Gradle 9 wrapper, then builds this mod against that jar with the same wrapper. The upstream checkout is
not modified. Delete `upstream/` to pick up upstream changes. A system Gradle 8 is too old for Loom 1.17.

Hosts needed: services.gradle.org, plugins.gradle.org, repo.maven.apache.org, maven.fabricmc.net,
maven.neoforged.net (upstream's build logic), maven.parchmentmc.org (upstream's mappings),
api.modrinth.com (upstream's compile-only Iris/Sodium), piston-meta.mojang.com, piston-data.mojang.com,
libraries.minecraft.net, resources.download.minecraft.net.

## Run

    ./build.sh runClient                                  # placeholder terrain
    ./build.sh runClient -Ptiles=/abs/tile_dir            # real tiles (or put them in run/config/teton_tiles)

Create a new world in creative with cheats (accept the "experimental settings" warning). About a second
after joining you are moved to the valley viewpoint once its cubes are in; `/teton` does it again.
`/cubes where` prints the position. Optional: `-Parrival=x,z`, `-Pview=x,z`, `-Pmem=8G`.

To play in a launcher instead: a Fabric 1.21.1 instance with Fabric API,
`upstream/mods/chunks3/fabric/build/libs/chunks3-fabric-1.21.1-*.jar` (not the sources jar),
`build/libs/teton-0.1.0.jar`, the tiles in `config/teton_tiles`, and `-Xmx6G`.

System properties: `teton.tiles`, `teton.arrival`, `teton.view`, `teton.highest` (default 4600: no cubes
above it), `teton.shots`, `teton.shotsOut`, `teton.seed` (shots world, default 1), `teton.renderDistance`
(shots, default 12), `teton.shotTimeout` (seconds per shot, default 300). Chunks3's far distance is
`-Dchunks3.far.detail=4..48` (default 11, about 94 km) or `config/chunks3-client.properties`.

## Screenshot run

    ./build.sh runClient -Pshots="$PWD/shots.example.json" -PshotsOut="$PWD/run/teton-shots"

Use absolute paths. Each run makes a fresh creative world, switches to spectator, and for each shot
teleports, waits, then writes `<name>.png` and updates `report.json` (load time, average FPS, heap,
far-terrain GPU memory, how the wait ended: `settled`, `plateau` = nothing changing, or `timeout`).
The game quits when done. Headless machines need a virtual display with OpenGL 3.2 (e.g. `xvfb-run`);
FPS from software rendering means nothing.

The example coordinates suit the placeholder terrain only. For tiles, block x = easting - e0 and
block z = n0 - northing (from meta.json). The default viewpoint and summit are UTM zone 12N.

## Known gaps

- Far voxels of 8 m and more guess cover (snow, grass, rock) from their own slope, with TetonTerrain's
  thresholds copied into `TetonGenerator.coarseCover`. A cheap cover method in the core would replace it.
- No trees, caves, ores or mobs. One biome (`teton:alpine`, warm on paper so vanilla does not freeze lakes).
