# 1:1 world frame and tile format

Fixed on 2026-12-26. Saved worlds depend on it, so do not change it; add a new version instead.

## Frame

- 1 block = 1 projected metre. Block x = east, z = south, Y = metres above sea level.
- North America: Lambert conformal conic, WGS84, true at 30 N and 50 N, block (0, 0) at 40 N 100 W (Kansas-Nebraska line).
  PROJ: `+proj=lcc +lat_1=30 +lat_2=50 +lat_0=40 +lon_0=-100 +ellps=WGS84`, z = -northing.
- Code: `java/dev/elysium/earth/WorldFrame.java`, `src/frame.rs`.

Why this one:

- Shapes and slopes stay true, because it is conformal. Its size error depends only on latitude: within 2% from
  25 N to 54 N, 5% at Mexico City, 10% at Fairbanks. A straight Mercator would be 35% too large at the Tetons.
- The play area stays within 6 million blocks of (0, 0), inside the 30 million border and close enough that
  32-bit coordinates in rendering code lose little precision.
- Cost: "north" in the game is off true north away from 100 W. By 7 degrees at the Tetons, 17 in New York.

| place         | x          | z          |
|---------------|------------|------------|
| Grand Teton   |   -856,468 |   -461,707 |
| Valles Caldera |   -581,680 |    427,200 |
| Los Alamos    |   -561,197 |    430,772 |
| Santa Fe      |   -530,591 |    454,199 |
| New York      |  2,132,866 |   -396,977 |
| San Francisco | -1,926,490 |       -969 |
| Mexico City   |     95,335 |  2,292,777 |
| Anchorage     | -2,707,307 | -3,165,263 |
| Honolulu      | -5,789,004 |    118,488 |

The rest of the globe: North America owns the box x -6.2M..5.0M, z -6.2M..4.2M. Other continents get their own
low-distortion frame in their own box later, with open ocean between boxes. Nothing else is placed yet.

## Tiles

Level 0, 1, 2, 3, 4 = 1, 4, 16, 64, 256 blocks per pixel. Tile (level, tx, tz) is 512 x 512 pixels and starts at
block (tx * 512 * spacing, tz * 512 * spacing). Indices can be negative. Pixel centres are at +0.5. Row 0 is north.
File: `{level}/{tx}_{tz}.elt`, little endian.

| bytes | content |
|-------|---------|
| 0     | `ELT1` |
| 4     | u8 level |
| 5     | u8 flags: bit 0 = has a water raster, bit 1 = has a wash raster, bit 2 = has a rise raster, bit 3 = has a wetness raster |
| 6     | u16 zero |
| 8     | i32 tx, i32 tz |
| 16    | f32 scale, f32 offset: metres = value * scale + offset |
| 24    | zlib stream: 256 x u16 source detail in metres (16 x 16 cells of 32 pixels), ground, water, washes, rise, wetness |

Ground and water are 512 x 512 i16, stored as the change from the left neighbour (first column: from the pixel
above; first pixel: from 0), with all low bytes first and then all high bytes. Water is the water surface, or -32768
where dry. Under water, ground is the bed if it is known, otherwise equal to the water surface. Water at exactly 0 is always sea; fresh water that would round to 0 is
stored as 0.25 m.

Washes are stream beds that are dry for at least part of the year: 512 x 512 bits, the first pixel in the lowest bit
of the first byte. They never overlap water, and the ground there is as surveyed. Level 0 has all of them, level 1
those 3 m and wider, level 2 only those wide enough to have an outline, levels 3 and 4 none. A reader that does not
know bit 1 can ignore them: they come after everything it knows.

Rise is what a higher sea would cover: 512 x 512 u8, the lowest whole-metre sea level that covers the pixel. 0 = today's
sea, 1 to 70 = a sea that high has a way in and stands over the ground (or over the lake or river) here, 255 = never.
Stored as the change from the left neighbour (first column: from the pixel above), modulo 256. So the
tiles hold today's world and the game picks the sea: `EarthTile.read(file, 12)` turns every pixel with rise <= 12 into sea
with its surface at 12. Y stays metres above today's sea. A tile without the raster has only today's sea, or none.
Land that is low but shut off, such as Death Valley, stays dry.

Wetness is ground that is under water only at times: 512 x 512 u8, stored like rise, last in the stream. The low two bits are
the class, the other six a number n:

| class | what | n |
|-------|------|---|
| 0 | nothing | 0 |
| 1 | a pond or playa that dries out | depth when full, in units of `scale` above the ground |
| 2 | marsh or wet ground | the same: 0 = soaked, 1 = floods |
| 3 | small ponds belong here that no map shows | the share of the ground they cover, in per cent |

Ground plus depth is the same all over one pond, so its surface is flat. Where n is 0 in a pond, the bed is not known: dig one, as
for lakes. A pond never touches water or another pond at a different height: such an edge is class 2. The game decides how full
a pond is. Nothing overlaps water. A reader that does not know bit 3 can ignore it. Levels 3 and 4 have only what is large enough.

Every tile in the box exists. Where the source is coarser than the level, the tile is a smooth interpolation, and the
source detail cells say how much detail is real.
