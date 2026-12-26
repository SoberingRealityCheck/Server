# Elysium Grass

Client mod. Draws tufts on bare grass blocks. They are part of the chunk's picture only: not blocks, no hitbox, nothing on the server.

- **Where:** any unsnowed grass block with air or a small plant above it.
- **Look:** `Meadow.java`. Height, count, clumping, bleaching and texture come from ranges, steered by the grass tint at the spot (hand-written per region, changes with the seasons), a habit picked per biome, and noise at three sizes. Dry tints give short, bleached bunches; green tints give taller, even turf.
- **Colour:** the foot of each blade has the block top's average colour, so tufts join the ground with shaders off too.
- **Distance:** `Rings.java`. Fewer tufts in four rings, none past `distance`. Moving 16 blocks rebuilds only the chunk sections that changed ring and hold grass.
- **Illuminate:** the shader finds tufts as upright faces on the grass block that sit off its axes, then lights them like the ground, sways them, and skips them in the shadow pass (`ILL_GRASS_BLEND`).

Settings are in `config/elysium_grass.json`: `density` (0 turns the mod off, 1 is normal) `distance` in blocks, and `steps` (grass hanging over the open sides of grass blocks). Height and straw for each ecoregion are in `src/main/resources/regions.json`.

Needs Fabric API's renderer, which Sodium supplies. Textures come from `tools/blades.py`.
Build: see `build.sh`.
