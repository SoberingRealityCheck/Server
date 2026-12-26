package dev.elysium.earth;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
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
    /** One bit per pixel: land today, under a raised sea. Null when the tile has none. */
    private byte[] drowned;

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

    /** Is this land today, but under the sea this tile was read with? */
    public boolean drownedAt(int col, int row) {
        int i = row * SIZE + col;
        return drowned != null && (drowned[i >> 3] >> (i & 7) & 1) != 0;
    }

    /** The tile with the sea where it is today. */
    public static EarthTile read(byte[] file) throws IOException { return read(file, 0); }

    /**
     * The tile with the sea {@code sea} whole metres higher than today, 0 to 70. Heights still count from today's sea, so
     * the sea's surface is at {@code sea}. What it covers becomes sea, lakes and rivers too, with today's ground as its bed.
     */
    public static EarthTile read(byte[] file, int sea) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (file.length < 24 || in.getInt() != 0x31544C45) throw new IOException("not an ELT1 tile");
        int level = in.get(), flags = in.get();
        in.getShort();
        int tx = in.getInt(), tz = in.getInt();
        boolean wet = (flags & 1) != 0, rise = (flags & 4) != 0 && sea > 0;
        EarthTile tile = new EarthTile(level, tx, tz, in.getFloat(), in.getFloat(), wet || rise, (flags & 2) != 0);
        int pixels = SIZE * SIZE;
        int heights = CELLS * CELLS * 2 + pixels * 2 * (wet ? 2 : 1);
        int washes = heights + (tile.washes == null ? 0 : tile.washes.length);
        byte[] raw = new byte[washes + (rise ? pixels : 0)];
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
        if (wet) undelta(raw, CELLS * CELLS * 2 + pixels * 2, tile.water);
        else if (rise) Arrays.fill(tile.water, DRY);
        if (tile.washes != null) System.arraycopy(raw, heights, tile.washes, 0, tile.washes.length);
        if (sea > 0 && tile.water != null) tile.raiseSea(sea, rise ? raw : null, washes);
        return tile;
    }

    /** {@code rises} holds the lowest sea that covers each pixel, from {@code at} on; null where only today's sea is in reach. */
    private void raiseSea(int sea, byte[] rises, int at) {
        short surface = (short) Math.round((sea - offset) / scale), today = (short) Math.round(-offset / scale);
        int before = 0;
        for (int i = 0; i < water.length; i++) {
            boolean covered = water[i] == today;
            if (rises != null) {
                if (i % SIZE == 0 && i > 0) before = rises[at + i - SIZE] & 255;
                before = before + rises[at + i] & 255;
                rises[at + i] = (byte) before; // the row below needs its first
                covered |= before <= sea;
            }
            if (!covered) continue;
            if (water[i] == DRY) {
                if (drowned == null) drowned = new byte[SIZE * SIZE / 8];
                drowned[i >> 3] |= (byte) (1 << (i & 7));
            }
            water[i] = surface;
            if (washes != null) washes[i >> 3] &= (byte) ~(1 << (i & 7));
        }
    }

    /** Stored as the change from the left neighbour (first column: from above), all low bytes, then all high bytes. */
    private static void undelta(byte[] raw, int at, short[] out) {
        for (int i = 0; i < out.length; i++) {
            int before = i % SIZE != 0 ? out[i - 1] : i > 0 ? out[i - SIZE] : 0;
            out[i] = (short) (before + ((raw[at + i] & 255) | raw[at + out.length + i] << 8));
        }
    }
}
