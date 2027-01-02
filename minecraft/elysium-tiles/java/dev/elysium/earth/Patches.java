package dev.elysium.earth;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Rasters of 512 x 512 kept in patches of 32 x 32. Patches with one value all over share one array, so what is mostly
 * empty, as water is, takes little memory and is still read straight from an array.
 */
public final class Patches {
    private static final int SIZE = EarthTile.SIZE, SIDE = 32, ACROSS = SIZE / SIDE;
    private static final short[] DRY = filled(EarthTile.DRY);
    private static final byte[] NONE = new byte[SIDE * SIDE];

    private Patches() {}

    public static short at(short[][] patches, int col, int row) { return patches[row >> 5 << 4 | col >> 5][(row & 31) << 5 | col & 31]; }
    public static byte at(byte[][] patches, int col, int row) { return patches[row >> 5 << 4 | col >> 5][(row & 31) << 5 | col & 31]; }

    public static short[][] of(short[] raster) {
        short[][] out = new short[ACROSS * ACROSS][];
        Map<Short, short[]> even = new HashMap<>();
        for (int n = 0; n < out.length; n++) {
            int from = n / ACROSS * SIDE * SIZE + n % ACROSS * SIDE;
            short first = raster[from];
            boolean same = true;
            for (int i = 0; same && i < SIDE * SIDE; i++) same = raster[from + (i >> 5) * SIZE + (i & 31)] == first;
            if (same) { out[n] = first == EarthTile.DRY ? DRY : even.computeIfAbsent(first, Patches::filled); continue; }
            out[n] = new short[SIDE * SIDE];
            for (int row = 0; row < SIDE; row++) System.arraycopy(raster, from + row * SIZE, out[n], row * SIDE, SIDE);
        }
        return out;
    }

    public static byte[][] of(byte[] raster) {
        byte[][] out = new byte[ACROSS * ACROSS][];
        Map<Byte, byte[]> even = new HashMap<>();
        even.put((byte) 0, NONE);
        for (int n = 0; n < out.length; n++) {
            int from = n / ACROSS * SIDE * SIZE + n % ACROSS * SIDE;
            byte first = raster[from];
            boolean same = true;
            for (int i = 0; same && i < SIDE * SIDE; i++) same = raster[from + (i >> 5) * SIZE + (i & 31)] == first;
            if (same) {
                out[n] = even.computeIfAbsent(first, value -> { byte[] patch = new byte[SIDE * SIDE]; Arrays.fill(patch, value); return patch; });
                continue;
            }
            out[n] = new byte[SIDE * SIDE];
            for (int row = 0; row < SIDE; row++) System.arraycopy(raster, from + row * SIZE, out[n], row * SIDE, SIDE);
        }
        return out;
    }

    private static short[] filled(short value) {
        short[] patch = new short[SIDE * SIDE];
        Arrays.fill(patch, value);
        return patch;
    }
}
