# elysium-tiles

Makes the 1 block = 1 metre elevation tiles for the Grand Teton experiment, one at a time, from USGS
1 m lidar (10 m data where lidar is missing). It is a small Rust port of `python/teton_tiles.py`,
which describes the grid and the file format.

## Run

Needs Rust and the `curl` program.

    cargo build --release

    # one tile; prints the path of the file
    target/release/elysium-tiles --out tiles --cache dem-cache --tile 20,20

    # stay running: one "IX IY" line in, one line out
    target/release/elysium-tiles serve --out tiles --cache dem-cache

`--west`, `--north`, `--nx`, `--ny` set the area, with the same defaults as the Python.

- A tile that already exists in `--out` is returned as it is. Delete it to rebuild it.
- Source files are downloaded into `--cache` the first time a tile needs them. They are large (up to
  about 400 MB each, several GB in total), so the first tile in a new region is slow.
- `NAME.missing` in the cache means the server had no such file. Delete it to ask again.
- `meta.json` has the grid only. The Python also writes min/max and sources, which need the whole area.

## The code

| file             | what it does                                        |
|------------------|-----------------------------------------------------|
| `src/main.rs`    | command line and the `serve` loop                    |
| `src/tile.rs`    | builds one tile: lidar first, then the 10 m fill     |
| `src/source.rs`  | downloads files and keeps them open                  |
| `src/geotiff.rs` | reads heights from a GeoTIFF, one chunk at a time    |
| `src/utm.rs`     | map metres to longitude/latitude (for the 10 m data) |

## How a Java mod would talk to it

Start it once as a child process and keep it:

```java
Process p = new ProcessBuilder("elysium-tiles", "serve", "--out", out, "--cache", cache)
        .redirectError(ProcessBuilder.Redirect.INHERIT)   // progress messages go to the server log
        .start();
BufferedWriter toTiles = p.outputWriter();
BufferedReader fromTiles = p.inputReader();

// one request at a time (put this in a synchronized method)
toTiles.write(ix + " " + iy + "\n");
toTiles.flush();
String reply = fromTiles.readLine();   // a path, or "ERROR ..."; null if the program died
```

The file is gzip; inside are 512 x 512 little-endian shorts, height in metres x 4, row 0 north.
A request can block for a long time while a file downloads, so do not call it from the server's main
thread, and ideally fill the cache before players arrive.

## Multiplayer

Only the server needs this program and its data. The server generates the terrain and clients get
ordinary Minecraft chunks.

## How it is checked

The output must equal the Python's, byte for byte, after gunzip. To check, make tiles with both and
compare the unzipped contents. All 1716 tiles of the default area matched, including 219 that use the
10 m fill (135 of them entirely). Floating-point details matter: the 10 m interpolation is done in
f64 and stored as f32, and the quarter-metre rounding is done in f32, as numpy does it.
