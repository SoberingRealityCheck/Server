# Tectonic detail

**Choice: reproduce the useful noise** (`TectonicDetail.java`; Tectonic 3.0.28, fabric 1.21.1).

**Can a CubeGenerator call Tectonic's density functions?** Yes, technically. Chunks3's `gen/VanillaTerrain` already wires registry density functions to a `RandomState` and calls `compute` itself. It would need Tectonic, Lithostitched and Fabric API installed and `level.registryAccess()` from `attach`. Read from code; not run in game.

**Why not:**
- They return terrain density, shaped by splines over 1:many continents and erosion, not metres above our samples.
- Scales are fixed in JSON and coordinates are whole blocks.
- `core` must stay free of Minecraft types.

Evaluating single noises in-game (`RandomState.getOrCreateNoise(key).getValue`) also works, but ties core to the adapter.

**Used**
- Vanilla `minecraft:jagged` at Tectonic's `xz_scale` 1500: octaves of 44 to 2.7 m, ridged.
- `mountain_ridges/weathering`: 6.4 m joints through its spline.

**Skipped:** `mountain_ridges/base` and `detailed` (mostly 32 m and up, which samples cover); region and continent noises.

**Behaviour** (measured, footprint 1): zero below slope 0.15; standard deviation 0.3 m at slope 0.6, 1.0 m at 1.0, 1.6 m on high cliffs (range -9 to +4 m); mean within 0.01 m. Gone by footprint 32. About 470 ns per cliff call, 170 ns at footprint 8.

Seeding is not Minecraft's, so values differ from in-game noise.
