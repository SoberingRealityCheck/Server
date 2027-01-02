package dev.elysium.earth.gen;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Real land cover, where there are tiles of it (bake/cut_cover.py): how wooded a place is, and what else is there. */
final class CoverTiles {
    static final int SHRUBS = 20, GRASS = 30, BARE = 60, SNOW = 70;
    static final int FINEST = 2;
    private static final int SIZE = 512, COARSEST = 4;

    /** Marsh or mangrove. */
    static boolean soaked(int kind) { return kind == 90 || kind == 95; }

    private record Tile(byte[] trees, byte[] other) {}

    private final TileSource source;
    private final TileCache<Tile> tiles = new TileCache<>(128);
    private final Noise noise;

    CoverTiles(TileSource source, long seed) { this.source = source; noise = new Noise(seed ^ 0x434F5645L); }

    /** Share of the ground under trees, 0..1, or NaN where it is not known, from tiles of level {@code finest} or coarser. Edges are frayed, as the map's pixels are 16 m. */
    double trees(int finest, int x, int z) {
        double px = x + 9 * noise.at(x, z, 23, 1), pz = z + 9 * noise.at(x, z, 23, 2);
        for (int level = Math.max(FINEST, finest); level <= COARSEST; level++) {
            double u = px / (1 << 2 * level) - 0.5, v = pz / (1 << 2 * level) - 0.5;
            int i = (int) Math.floor(u), j = (int) Math.floor(v);
            int a = pixel(level, i, j), b = pixel(level, i + 1, j), c = pixel(level, i, j + 1), d = pixel(level, i + 1, j + 1);
            if ((a | b | c | d) < 0) continue;
            u -= i; v -= j;
            return ((a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v) / 255;
        }
        return Double.NaN;
    }

    private int pixel(int level, int col, int row) {
        Tile tile = tile(level, Math.floorDiv(col, SIZE), Math.floorDiv(row, SIZE));
        return tile == null ? -1 : tile.trees[Math.floorMod(row, SIZE) * SIZE + Math.floorMod(col, SIZE)] & 255;
    }

    /** The commonest cover besides trees (WorldCover's codes), or 0. */
    int kind(int finest, int x, int z) {
        int px = (int) Math.round(x + 11 * noise.at(x, z, 17, 3)), pz = (int) Math.round(z + 11 * noise.at(x, z, 17, 4));
        for (int level = Math.max(FINEST, finest); level <= COARSEST; level++) {
            int col = px >> 2 * level, row = pz >> 2 * level;
            Tile tile = tile(level, Math.floorDiv(col, SIZE), Math.floorDiv(row, SIZE));
            if (tile != null) return tile.other[Math.floorMod(row, SIZE) * SIZE + Math.floorMod(col, SIZE)] & 255;
        }
        return 0;
    }

    private Tile tile(int level, int tx, int tz) {
        return tiles.get(level, tx, tz, () -> {
            try {
                byte[] file = source.cover(level, tx, tz);
                if (file == null) return null;
                if (file.length < 16 || ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN).getInt() != 0x31434C45) throw new IOException("not an ELC1 tile");
                Inflater inflater = new Inflater();
                try {
                    inflater.setInput(file, 16, file.length - 16);
                    Tile made = new Tile(new byte[SIZE * SIZE], new byte[SIZE * SIZE]);
                    for (byte[] raster : new byte[][]{made.trees, made.other})
                        for (int got = 0; got < raster.length; ) {
                            int n = inflater.inflate(raster, got, raster.length - got);
                            if (n == 0) throw new IOException("cover tile is cut short");
                            got += n;
                        }
                    return made;
                } catch (DataFormatException broken) {
                    throw new IOException(broken);
                } finally {
                    inflater.end();
                }
            } catch (IOException failure) {
                throw new TileSource.Missing("cover tile " + level + "/" + tx + "_" + tz, failure);
            }
        });
    }
}
