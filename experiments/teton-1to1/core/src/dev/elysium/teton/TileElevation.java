package dev.elysium.teton;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Elevation read from a tile directory (meta.json, {ix}_{iy}.i16.gz, optional {ix}_{iy}.water.gz).
 *
 * <p>Convention: (e0, n0) is the north-west corner of pixel (0,0), so pixel (col,row) is centred at
 * block x = (col + 0.5) * spacing, z = (row + 0.5) * spacing. Tile (ix,iy) holds columns
 * ix*tile.. and rows iy*tile... nx/ny may be pixel counts or tile counts (values below the tile size
 * are read as tile counts). Outside the raster the terrain is mirrored (invented, not real).
 */
public final class TileElevation implements Elevation {
    private static final double FALLBACK_M = 2000;

    private record Meta(double spacing, int tile, int width, int height, double scale, int nodata) {}

    private static final class Tile {
        final short[] elevation; // null if the file is absent
        final byte[] water;      // null if no water file
        volatile long used;

        Tile(short[] elevation, byte[] water) {
            this.elevation = elevation;
            this.water = water;
        }
    }

    private final Path dir;
    private final Meta meta;
    private final double e0, n0;
    private final int maxTiles;
    private final ConcurrentHashMap<Long, Tile> cache = new ConcurrentHashMap<>();
    private final AtomicLong clock = new AtomicLong();

    public TileElevation(Path dir) throws IOException {
        this(dir, 96); // about 75 MB
    }

    public TileElevation(Path dir, int maxTiles) throws IOException {
        this.dir = dir;
        this.maxTiles = Math.max(4, maxTiles);
        String json = Files.readString(dir.resolve("meta.json"), StandardCharsets.UTF_8);
        int tile = (int) number(json, "tile");
        int nx = (int) number(json, "nx"), ny = (int) number(json, "ny");
        boolean tileCounts = nx < tile && ny < tile;
        meta = new Meta(number(json, "spacing_m"), tile, tileCounts ? nx * tile : nx,
                tileCounts ? ny * tile : ny, number(json, "scale"), (int) number(json, "nodata"));
        e0 = number(json, "e0");
        n0 = number(json, "n0");
        if (meta.spacing <= 0 || tile <= 0 || meta.width <= 0 || meta.height <= 0)
            throw new IOException("bad meta.json in " + dir);
    }

    private static double number(String json, String key) throws IOException {
        Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?)").matcher(json);
        if (!m.find()) throw new IOException("meta.json: missing number " + key);
        return Double.parseDouble(m.group(1));
    }

    /** UTM-style easting of block x = 0. */
    public double e0() { return e0; }
    /** Northing of block z = 0. */
    public double n0() { return n0; }
    /** Raster extent in blocks. */
    public double widthBlocks() { return meta.width * meta.spacing; }
    public double depthBlocks() { return meta.height * meta.spacing; }

    private Tile tile(int ix, int iy) {
        long key = (long) ix << 32 | (iy & 0xffffffffL);
        Tile t = cache.get(key);
        if (t == null) {
            t = cache.computeIfAbsent(key, k -> load(ix, iy));
            t.used = clock.incrementAndGet();
            while (cache.size() > maxTiles) evictOldest();
        }
        long now = clock.get();
        if (t.used != now) t.used = now;
        return t;
    }

    private void evictOldest() {
        Long oldest = null;
        long stamp = Long.MAX_VALUE;
        for (var e : cache.entrySet()) {
            if (e.getValue().used < stamp) {
                stamp = e.getValue().used;
                oldest = e.getKey();
            }
        }
        if (oldest != null) cache.remove(oldest);
    }

    private Tile load(int ix, int iy) {
        int n = meta.tile * meta.tile;
        try {
            short[] elevation = null;
            byte[] water = null;
            Path p = dir.resolve(ix + "_" + iy + ".i16.gz");
            if (Files.exists(p)) {
                byte[] raw = gunzip(p, n * 2);
                elevation = new short[n];
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(elevation);
            }
            Path w = dir.resolve(ix + "_" + iy + ".water.gz");
            if (Files.exists(w)) water = gunzip(w, n);
            return new Tile(elevation, water);
        } catch (IOException e) {
            throw new UncheckedIOException("tile " + ix + "_" + iy, e);
        }
    }

    private static byte[] gunzip(Path p, int length) throws IOException {
        byte[] out = new byte[length];
        try (InputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(p), 65536))) {
            ((DataInputStream) in).readFully(out);
        }
        return out;
    }

    /** Stored value at a pixel (clamped into the raster), or nodata. */
    private int raw(int col, int row) {
        col = Math.max(0, Math.min(meta.width - 1, col));
        row = Math.max(0, Math.min(meta.height - 1, row));
        Tile t = tile(col / meta.tile, row / meta.tile);
        return t.elevation == null ? meta.nodata : t.elevation[row % meta.tile * meta.tile + col % meta.tile];
    }

    /** Nearest valid stored value around a nodata pixel. */
    private double nearest(int col, int row) {
        for (int r = 1; r <= 1024; r *= 2) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int v = raw(col + dx * r, row + dz * r);
                    if (v != meta.nodata) return v;
                }
            }
        }
        return FALLBACK_M / meta.scale;
    }

    @Override
    public double height(double x, double z) {
        double u = mirror(x / meta.spacing - 0.5, meta.width - 1);
        double v = mirror(z / meta.spacing - 0.5, meta.height - 1);
        int col = (int) u, row = (int) v;
        double fx = u - col, fz = v - row;

        double[] s = new double[16];
        int lc = col % meta.tile, lr = row % meta.tile;
        boolean inside = lc >= 1 && lr >= 1 && lc + 2 < meta.tile && lr + 2 < meta.tile
                && col + 2 < meta.width && row + 2 < meta.height;
        short[] data = inside ? tile(col / meta.tile, row / meta.tile).elevation : null;
        double centre = Double.NaN;
        for (int j = 0; j < 4; j++) {
            for (int i = 0; i < 4; i++) {
                int value = data != null ? data[(lr + j - 1) * meta.tile + lc + i - 1] : raw(col + i - 1, row + j - 1);
                if (value == meta.nodata) {
                    if (Double.isNaN(centre)) {
                        int c = raw(col, row);
                        centre = c != meta.nodata ? c : nearest(col, row);
                    }
                    s[j * 4 + i] = centre;
                } else {
                    s[j * 4 + i] = value;
                }
            }
        }
        return meta.scale * cubic(
                cubic(s[0], s[1], s[2], s[3], fx), cubic(s[4], s[5], s[6], s[7], fx),
                cubic(s[8], s[9], s[10], s[11], fx), cubic(s[12], s[13], s[14], s[15], fx), fz);
    }

    /** Folds a coordinate back into 0..max, so ground past the data is its reflection rather than stripes. */
    private static double mirror(double u, double max) {
        if (max <= 0) return 0;
        double m = u % (2 * max);
        if (m < 0) m += 2 * max;
        return m > max ? 2 * max - m : m;
    }

    private static double cubic(double a, double b, double c, double d, double t) {
        return b + 0.5 * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)));
    }

    @Override
    public boolean water(double x, double z) {
        int col = (int) Math.floor(x / meta.spacing), row = (int) Math.floor(z / meta.spacing);
        if (col < 0 || row < 0 || col >= meta.width || row >= meta.height) return false;
        Tile t = tile(col / meta.tile, row / meta.tile);
        return t.water != null && t.water[row % meta.tile * meta.tile + col % meta.tile] == 1;
    }
}
