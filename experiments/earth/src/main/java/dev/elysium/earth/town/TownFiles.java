package dev.elysium.earth.town;

import dev.elysium.earth.gen.TileSource;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Reads the town files, one per 32,768 m cell (minecraft/elysium-towns/FORMAT.md), a piece at a time. */
final class TownFiles {
    static final int CELL = 32768, BLOCK = 2048, BLOCKS = CELL / BLOCK, FAR = 64, FAR_SIZE = CELL / FAR;
    private static final int PIECES = BLOCKS * BLOCKS + 1, HEAD = 12 + 8 * PIECES;

    /** Outlines with their columns. Points are absolute, in half metres. */
    static final class Outlines {
        int count;
        /** Index of each outline's first point; one more at the end. */
        int[] start;
        int[] x, z;
        /** Buildings: decimetres. */
        char[] height, wall, roof;
        byte[] kind, look, density, part;
        /** Streets. */
        byte[] cls, flag;
        /** Streets that are bridges: 2 ends x {in the air, x, z, share, x, z, share}, else null. */
        float[][] ends;
        int[][] at;
    }

    /** Buildings, streets and marks near a 2,048 m block. */
    record Block(Outlines houses, Outlines ways, byte[] mark, int[] markX, int[] markZ) {}

    /** What the far view knows of a cell: share under roofs and how far inside a town, per 64 m, and its tall buildings. */
    record Far(byte[] roofs, byte[] town, Outlines tall) {}

    private final TileSource source;
    TownFiles(TileSource source) { this.source = source; }

    /** Offset and length of a piece, or null where there is none. */
    private int[] piece(int cx, int cz, int n) throws IOException {
        byte[] head = source.town(cx, cz, 0, HEAD);
        if (head == null) return null;
        ByteBuffer b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        if (head.length < HEAD || b.getInt(0) != 0x314E5445 || b.getInt(4) != cx || b.getInt(8) != cz) throw new IOException("not the town file of " + cx + "_" + cz);
        int length = b.getInt(12 + 8 * n + 4);
        return length == 0 ? null : new int[]{b.getInt(12 + 8 * n), length};
    }

    private ByteBuffer read(int cx, int cz, int n) throws IOException {
        int[] at = piece(cx, cz, n);
        byte[] file = at == null ? null : source.town(cx, cz, at[0], at[1]);
        if (file == null) return null;
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(file);
            var out = new java.io.ByteArrayOutputStream(file.length * 4);
            byte[] part = new byte[65536];
            while (!inflater.finished()) {
                int got = inflater.inflate(part);
                if (got == 0) throw new IOException("town file is cut short");
                out.write(part, 0, got);
            }
            return ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        } catch (DataFormatException broken) {
            throw new IOException(broken);
        } finally {
            inflater.end();
        }
    }

    /** The block at block coordinates (bx, bz), counted over the whole map, or null where nothing stands. */
    Block block(int bx, int bz) {
        int cx = Math.floorDiv(bx, BLOCKS), cz = Math.floorDiv(bz, BLOCKS);
        try {
            ByteBuffer b = read(cx, cz, 1 + Math.floorMod(bz, BLOCKS) * BLOCKS + Math.floorMod(bx, BLOCKS));
            if (b == null) return null;
            Outlines houses = houses(b, bx * BLOCK, bz * BLOCK), ways = ways(b, bx * BLOCK, bz * BLOCK);
            int n = b.getInt();
            byte[] mark = bytes(b, n);
            int[] x = new int[n], z = new int[n];
            for (int i = 0; i < n; i++) x[i] = b.getInt() + 2 * bx * BLOCK;
            for (int i = 0; i < n; i++) z[i] = b.getInt() + 2 * bz * BLOCK;
            return new Block(houses, ways, mark, x, z);
        } catch (IOException failure) {
            throw new TileSource.Missing("town block " + bx + "_" + bz, failure);
        }
    }

    Far far(int cx, int cz) {
        try {
            ByteBuffer b = read(cx, cz, 0);
            if (b == null) return null;
            return new Far(bytes(b, FAR_SIZE * FAR_SIZE), bytes(b, FAR_SIZE * FAR_SIZE), houses(b, cx * CELL, cz * CELL));
        } catch (IOException failure) {
            throw new TileSource.Missing("town file " + cx + "_" + cz, failure);
        }
    }

    private static byte[] bytes(ByteBuffer b, int n) { byte[] a = new byte[n]; b.get(a); return a; }
    private static char[] chars(ByteBuffer b, int n) { char[] a = new char[n]; for (int i = 0; i < n; i++) a[i] = b.getChar(); return a; }

    /** Counts and first points; the steps are read by {@link #points} after the columns. */
    private static Outlines open(ByteBuffer b, int x0, int z0) {
        Outlines o = new Outlines();
        o.count = b.getInt();
        int points = b.getInt();
        o.x = new int[points]; o.z = new int[points];
        o.start = new int[o.count + 1];
        for (int i = 0; i < o.count; i++) o.start[i + 1] = o.start[i] + b.getChar();
        for (int i = 0; i < o.count; i++) o.x[o.start[i]] = b.getInt() + 2 * x0;
        for (int i = 0; i < o.count; i++) o.z[o.start[i]] = b.getInt() + 2 * z0;
        return o;
    }

    private static void points(ByteBuffer b, Outlines o) {
        int n = o.x.length, at = b.position();
        for (int i = 0; i < o.count; i++) for (int k = o.start[i] + 1; k < o.start[i + 1]; k++) {
            o.x[k] = o.x[k - 1] + (short) (b.get(at + k) & 255 | b.get(at + 2 * n + k) << 8);
            o.z[k] = o.z[k - 1] + (short) (b.get(at + n + k) & 255 | b.get(at + 3 * n + k) << 8);
        }
        b.position(at + 4 * n);
    }

    private static Outlines houses(ByteBuffer b, int x0, int z0) {
        Outlines o = open(b, x0, z0);
        o.height = chars(b, o.count);
        o.kind = bytes(b, o.count); o.look = bytes(b, o.count); o.density = bytes(b, o.count); o.part = bytes(b, o.count);
        o.wall = chars(b, o.count); o.roof = chars(b, o.count);
        points(b, o);
        return o;
    }

    private static Outlines ways(ByteBuffer b, int x0, int z0) {
        Outlines o = open(b, x0, z0);
        o.cls = bytes(b, o.count); o.flag = bytes(b, o.count);
        points(b, o);
        o.ends = new float[o.count][]; o.at = new int[o.count][];
        for (int i = 0; i < o.count; i++) if (o.flag[i] == 1) {
            float[] share = o.ends[i] = new float[6];
            int[] at = o.at[i] = new int[8];
            for (int end = 0; end < 2; end++) {
                share[end * 3] = b.get();
                for (int k = 0; k < 2; k++) { at[end * 4 + k * 2] = b.getInt(); at[end * 4 + k * 2 + 1] = b.getInt(); share[end * 3 + 1 + k] = b.getFloat(); }
            }
        }
        return o;
    }
}
