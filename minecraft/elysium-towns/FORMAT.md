# Town files, `towns/v1/{cx}_{cz}.etn`

One file for each cell of 32,768 x 32,768 m of the map frame (see `../elysium-tiles/FORMAT.md`) that has a town or a
large bridge. Cell `cx` starts at x = 32,768 cx. Little-endian throughout. Lengths are in half metres.

**Head**, 2,068 bytes: `"ETN1"`, i32 cx, i32 cz, then 257 times (u32 offset, u32 length). A length of 0 is nothing there.
Piece 0 is the far piece. Pieces 1 to 256 are the blocks of 2,048 m, row by row from the north-west: 1 + bz * 16 + bx.
Each piece is one zlib stream.

**Table of outlines**: u32 rows, u32 points, u16 points per row, i32 first x and i32 first z per row (from the
piece's own corner), then the columns below, then the steps from point to point as i16 split into four runs of bytes:
low bytes of x, low bytes of z, high bytes of x, high bytes of z. The first step of each row is 0.

**Block**: buildings, ways, marks.

- Buildings, a building's parts straight after it: u16 height in decimetres, u8 kind (0 unknown, house, flats, office,
  works, civic, church, shed, shop), u8 material * 16 + roof shape, u8 how built-up it is around (0 = open country),
  u8 whether it is a part, u16 wall colour, u16 roof colour (0x8000 + rgb of 4 bits each, 0 = unknown).
- Ways: u8 class (motorway, trunk, primary, secondary, tertiary, unclassified, residential, living street, pedestrian,
  rail, light rail, tram, subway), u8 flag (1 bridge, 2 tunnel). Then for each bridge, two ends of: u8 in the air,
  2 x (i32 x, i32 z, f32 share), the points on the ground its height is taken from, in half metres of the whole frame.
- Marks: u32 count, u8 what (0 = subway station), i32 x, i32 z.

**Far piece**: 512 x 512 u8 share of ground under roofs per 64 m square; 512 x 512 u8 how far inside a town,
64 + 16 log2(v), so 64 and up is inside; then a table of the buildings of 18 m and more.

**On the tile service** the files are joined into bundles, `towns/v1/{n}.bin`. `towns/v1/bundles.bin` says where each cell
lies: i32 cx, i32 cz, i32 n, i32 offset, for every cell that has a file.
