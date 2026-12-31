# Elysium Grass

Client mod. Draws tufts on bare grass blocks. They are part of the chunk's picture only: not blocks, no hitbox, nothing on the server.

- **Where:** any unsnowed grass block with air or a small plant above it.
- **Look:** `Meadow.java`. Cover, height, lean, straw, seed heads and patchiness are picked per biome from its ecoregion's ranges, then varied by noise at three sizes. Colour comes from the grass tint at the spot.
- **Colour:** the foot of each blade has the block top's average colour, so tufts join the ground with shaders off too.
- **Distance:** `Rings.java`. Fewer tufts in four rings, none past `distance`. Moving 16 blocks rebuilds only the chunk sections that changed ring and hold grass.
- **Wind:** `Wind.java` reads direction, strength and gusts from the Living Wind mod once a frame, so grass agrees with its leaves, smoke and sound. Gusts are a pattern that drifts downwind at the wind's speed. The movement itself is `shaders/wind.glsl`, added to Sodium's terrain shader when shader packs are off; Illuminate has the same function and gets the same numbers through Iris. `Sway.java` makes vanilla and modded small plants move too, by noting each vertex's height in its colour's alpha. Without Living Wind there is a light breeze. Without Sodium the grass stands still.
- **Parting:** `Tread.java`. Blades lean away from creatures that move through them and from you, and stand up again over a second or two, so an animal leaves a wake. Up to 32 "prints" near the camera go to the shader each frame (`elysium_tread` in `shaders/wind.glsl`; Illuminate has the same function). `part` in the config turns it off. At 1:1 it needs a shader, as the wind does.
- **Clumps:** neighbouring tufts share part of their lean (`GrassModel.clump`), so a field reads as clumps instead of noise.
- **Loose blades:** in strong wind, dead grass sheds a few blades that glide downwind, settle and shrink away (`Loose.java`). `loose` in the config turns it off.
- **Snow:** Ecliptic Seasons only paints snow on, so `Snow.java` asks its data where it lies: there the ground is snow and shorter, dusted blades stand in it.
- **Worn paths:** The Roads More Travelled swaps grass that is walked on for its own block. `Worn.java` thins and lowers the tufts through that block's five stages, from about three quarters of the field's grass to a few last tufts, and keeps the mod's own earthy top in the field's colour. The block itself is not changed.
- **Wildflowers:** outside its months in `elysium-atlas/variants/db/seasons/bloom.yaml`, moved by the region's phase, a flower is drawn as leaves or a dry stalk (`Bloom.java`). The block stays, so it can still be picked. `bloom` in the config turns this off.
- **Seasons:** `Seasons.java` asks Ecliptic Seasons for its solar term (24 a year). Each region has its own yearly curves for dead grass, height and seed heads, made from its grass palette and species, so the blades turn with the ground and the far land. A biome runs up to a third of a month early or late.
- **Illuminate:** the shader finds tufts as upright faces on the grass block that sit off its axes, then lights them like the ground, sways them, and skips them in the shadow pass (`ILL_GRASS_BLEND`).

Type `/grass` in game to switch it off and on; the choice is saved (`on`). At 1:1, land already drawn in the distance keeps its colour until the world is reopened.

Settings are in `config/elysium_grass.json`: `density` (0 turns the mod off, 1 is normal) and `distance` in blocks. Each ecoregion's grass (cover, height, lean, straw, seed heads, patchiness, seasons) is in `src/main/resources/regions.json`, written by `tools/regions.py` from the `grass:` blocks in `elysium-atlas/variants/db/ecoregions`; edit those, then rerun it.

To save frame time: `trim` (on) cuts each tuft's picture to its outline, a wedge with a narrow foot. A see-through picture is paid for whole, clear parts too, and two thirds of the old squares were clear; the wedge draws over a quarter less for nearly the same visible blades. `raise` (0.25; 0 is off) also leaves out the foot of tufts past the nearest ring in closed grass, where nearer grass hides it. `taper` (on) thins tufts as one over the distance, since a level sight line passes through more grass further off; `wideFar` (on) draws fewer, wider cards beyond a third of the distance; `stems` (0, off) draws that many solid blades in place of each see-through card beside the camera. Solid blades let the graphics chip skip what they hide. `closed` (0.7) is the share of tufts kept where grass closes over the ground, each a little wider; by 0.55 bare ground shows through. `plants` (on) draws short and tall grass plants as taller bunches of the same blades; the blocks themselves are unchanged.

Light: `density` 0.5, `distance` 64. Normal: 1 and 96. Dense: 1.5 and 144.

In the 1:1 world, Chunks3 draws the tufts too, thins them by distance and gives far land the colour of the field, through entries in Fabric's ObjectShare (`chunks3:section`, `chunks3:refresh`, `chunks3:far_tint`). A fourth, `chunks3:no_shadow`, keeps the tufts out of the shadow map. There the grass sways only with a shader on.

Needs Fabric API's renderer, which Sodium supplies. Textures come from `tools/blades.py`.
Build: see `build.sh`.
