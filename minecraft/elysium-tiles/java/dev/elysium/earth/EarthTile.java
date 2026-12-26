package dev.elysium.earth;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * One 512 x 512 elevation and water tile ("ELT1", described in FORMAT.md). Level 0..4 has 1, 4, 16, 64, 256 blocks per
 * pixel. Row 0 is north; pixel (col, row) has its centre at block ((tx * 512 + col + 0.5) * spacing, same with z).
 */
public final class EarthTile {
    public static final int SIZE = 512, CELL = 32, CELLS = SIZE / CELL;
    public static final short DRY = Short.MIN_VALUE;

    public final int level, tx, tz;
    /** Metres = stored value * scale + offset, for both rasters. */
    public final float scale, offset;
    /** Real detail of the source, in metres, per 32 x 32 pixel cell (rows of 16). At least 1. */
    public final int[] sourceMetres = new int[CELLS * CELLS];
    /** Ground surface. Under water: the bed where it is known, else the same as the water. */
    public final short[] ground = new short[SIZE * SIZE];
    /** Water surface, or DRY. Null when the whole tile is dry. */
    public final short[] water;
    /** One bit per pixel: a stream bed that is dry, at least part of the year. Null when the tile has none. */
    private final byte[] washes;

    private EarthTile(int level, int tx, int tz, float scale, float offset, boolean wet, boolean washes) {
        this.level = level;
        this.tx = tx;
        this.tz = tz;
        this.scale = scale;
        this.offset = offset;
        water = wet ? new short[SIZE * SIZE] : null;
        this.washes = washes ? new byte[SIZE * SIZE / 8] : null;
    }

    public int spacing() {
        return 1 << (2 * level);
    }

    public double groundAt(int col, int row) {
        return ground[row * SIZE + col] * (double) scale + offset;
    }

    /** Water surface in metres, or NaN where dry. */
    public double waterAt(int col, int row) {
        if (water == null || water[row * SIZE + col] == DRY) return Double.NaN;
        return water[row * SIZE + col] * (double) scale + offset;
    }

    /** Is this a dry stream bed: a desert wash, or a creek that only runs after rain or in spring? */
    public boolean washAt(int col, int row) {
        int i = row * SIZE + col;
        return washes != null && (washes[i >> 3] >> (i & 7) & 1) != 0;
    }

    public static EarthTile read(byte[] file) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (file.length < 24 || in.getInt() != 0x31544C45) throw new IOException("not an ELT1 tile");
        int level = in.get(), flags = in.get();
        in.getShort();
        int tx = in.getInt(), tz = in.getInt();
        EarthTile tile = new EarthTile(level, tx, tz, in.getFloat(), in.getFloat(), (flags & 1) != 0, (flags & 2) != 0);
        int pixels = SIZE * SIZE;
        int heights = CELLS * CELLS * 2 + pixels * 2 * (tile.water == null ? 1 : 2);
        byte[] raw = new byte[heights + (tile.washes == null ? 0 : tile.washes.length)];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(file, 24, file.length - 24);
            int got = 0;
            while (got < raw.length) {
                int n = inflater.inflate(raw, got, raw.length - got);
                if (n == 0) throw new IOException("tile is cut short");
                got += n;
            }
        } catch (DataFormatException e) {
            throw new IOException(e);
        } finally {
            inflater.end();
        }
        for (int i = 0; i < tile.sourceMetres.length; i++)
            tile.sourceMetres[i] = (raw[2 * i] & 255) | (raw[2 * i + 1] & 255) << 8;
        undelta(raw, CELLS * CELLS * 2, tile.ground);
        if (tile.water != null) undelta(raw, CELLS * CELLS * 2 + pixels * 2, tile.water);
        if (tile.washes != null) System.arraycopy(raw, heights, tile.washes, 0, tile.washes.length);
        return tile;
    }

    /** Stored as the change from the left neighbour (first column: from above), all low bytes, then all high bytes. */
    private static void undelta(byte[] raw, int at, short[] out) {
        for (int i = 0; i < out.length; i++) {
            int before = i % SIZE != 0 ? out[i - 1] : i > 0 ? out[i - SIZE] : 0;
            out[i] = (short) (before + ((raw[at + i] & 255) | raw[at + out.length + i] << 8));
        }
    }
}
