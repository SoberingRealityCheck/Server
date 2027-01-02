package dev.elysium.earth.gen;

import dev.elysium.atlas.road.Asphalt;
import dev.elysium.earth.town.Decay;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The old highways between towns: the real motorways, trunk and primary roads of North America (bake/bake_roads.py), a
 * long time after anyone mended them. A road is level from side to side and runs evenly along a slope, cut into it above
 * and banked up below; that shape outlasts the paving. How worn it is changes over many hundreds of blocks, so one meets
 * long stretches of nearly whole road and others that are only a green lane, and what wears it is the climate
 * ({@link Decay}): soil and turf creep in from both edges, sand drifts across, frost breaks the slab to plates, and plants
 * grow in lines along its cracks. On steep slopes some of it has slid away. Nothing is lit.
 */
final class OldRoads {
    /** Blocks from the middle line to the edge of the paving, by class: motorways are drawn once for each direction. */
    private static final double[] HALF = {6.2, 4.8, 4.0};
    private static final int TILE = 32768, STEP = 2, CELL = 128, CELLS = TILE / CELL, KEPT = 24;
    /** Beyond the paving a road still keeps trees off, this far. */
    private static final double VERGE = 5;
    /** Its cutting and bank run out to the slope over this many blocks beyond the paving. */
    private static final double BANK = 9;
    private static final double REACH = 6.2 + BANK;

    /**
     * A tile's straight pieces and which of them pass each cell. A piece is x0 z0 x1 z1 in blocks from the tile's corner,
     * its class, how far along its line it starts, and which line it is of.
     */
    private static final int PIECE = 7;
    private record Tile(int[] pieces, Int2ObjectOpenHashMap<int[]> cells) {}
    private static final Tile EMPTY = new Tile(new int[0], new Int2ObjectOpenHashMap<>());

    private final int tx0, tz0, across, down;
    private final int[] length, offset;
    private final byte[] file;
    private final Noise noise;
    private final Map<Integer, Tile> tiles = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Integer, Tile> e) { return size() > KEPT; }
    };
    private record Last(int index, Tile tile) {}
    private final ThreadLocal<Last> last = new ThreadLocal<>();

    OldRoads(Noise noise) {
        this.noise = noise;
        try (InputStream in = OldRoads.class.getResourceAsStream("/elysium_earth/roads/roads.bin")) {
            file = in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt() != 0x44524E45) throw new IllegalStateException("bad road file");
        tx0 = b.getInt(); tz0 = b.getInt(); across = b.getInt(); down = b.getInt();
        length = new int[across * down]; offset = new int[length.length];
        int at = 20 + 4 * length.length;
        for (int i = 0; i < length.length; i++) { length[i] = b.getInt(); offset[i] = at; at += length[i]; }
    }

    private Tile tile(int tx, int tz) {
        int i = tx - tx0, j = tz - tz0, index = j * across + i;
        if (i < 0 || j < 0 || i >= across || j >= down || length[index] == 0) return EMPTY;
        Last l = last.get();
        if (l != null && l.index == index) return l.tile;
        Tile found;
        synchronized (tiles) { found = tiles.get(index); }
        if (found == null) {
            found = read(index);
            synchronized (tiles) { tiles.put(index, found); }
        }
        last.set(new Last(index, found));
        return found;
    }

    private static final class Bytes {
        final byte[] b; int at;
        Bytes(byte[] b) { this.b = b; }
        int varint() {
            int out = 0, shift = 0, v;
            do { v = b[at++]; out |= (v & 127) << shift; shift += 7; } while (v < 0);
            return out;
        }
        int signed() { int v = varint(); return v >>> 1 ^ -(v & 1); }
    }

    private Tile read(int index) {
        Inflater inflater = new Inflater(true);
        byte[] raw = new byte[Math.max(1024, length[index] * 4)];
        int got = 0;
        try {
            inflater.setInput(file, offset[index], length[index]);
            while (!inflater.finished()) {
                if (got == raw.length) raw = java.util.Arrays.copyOf(raw, raw.length * 2);
                int n = inflater.inflate(raw, got, raw.length - got);
                if (n == 0 && inflater.needsInput() && !inflater.finished()) throw new IllegalStateException("road file is cut short");
                got += n;
            }
        } catch (DataFormatException e) {
            throw new IllegalStateException(e);
        } finally {
            inflater.end();
        }
        IntArrayList pieces = new IntArrayList();
        Int2ObjectOpenHashMap<IntArrayList> cells = new Int2ObjectOpenHashMap<>();
        Bytes in = new Bytes(raw);
        IntOpenHashSet passed = new IntOpenHashSet();
        int line = 0;
        while (in.at < got) {
            int kind = in.b[in.at++], points = in.varint(), x = 0, z = 0;
            double along = 0;
            line++;
            for (int p = 0; p < points; p++) {
                int fromX = x, fromZ = z;
                x += in.signed() * STEP; z += in.signed() * STEP;
                if (p == 0) continue;
                int piece = pieces.size() / PIECE;
                pieces.add(fromX); pieces.add(fromZ); pieces.add(x); pieces.add(z); pieces.add(kind); pieces.add((int) along); pieces.add(line);
                along += Math.hypot(x - fromX, z - fromZ);
                // Every cell within reach of the piece: walk along it in half cells.
                int steps = 1 + (int) (Math.hypot(x - fromX, z - fromZ) / (CELL / 2.0));
                passed.clear();
                for (int s = 0; s <= steps; s++) {
                    double u = fromX + (x - fromX) * (double) s / steps, v = fromZ + (z - fromZ) * (double) s / steps;
                    double r = REACH + CELL / 4.0;
                    for (int cz = (int) Math.floor((v - r) / CELL); cz <= (int) Math.floor((v + r) / CELL); cz++)
                        for (int cx = (int) Math.floor((u - r) / CELL); cx <= (int) Math.floor((u + r) / CELL); cx++)
                            if (cx >= 0 && cz >= 0 && cx < CELLS && cz < CELLS && passed.add(cz * CELLS + cx))
                                cells.computeIfAbsent(cz * CELLS + cx, k -> new IntArrayList()).add(piece);
                }
            }
        }
        Int2ObjectOpenHashMap<int[]> packed = new Int2ObjectOpenHashMap<>(cells.size());
        cells.int2ObjectEntrySet().forEach(e -> packed.put(e.getIntKey(), e.getValue().toIntArray()));
        return new Tile(pieces.toIntArray(), packed);
    }

    /** How many straight pieces of highway the tile about a place holds: many near cities, none in the wild. */
    int pieces(int x, int z) { return tile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE)).pieces.length / PIECE; }

    /**
     * A point every so many blocks along a great highway.
     * @param next the one after it on the same line, or null
     */
    record Post(double x, double z, double dx, double dz, int kind, long line, int n, Post[] next) {}

    /** The motorways and trunk roads of the tile a place is in, as posts {@code apart} blocks from each other. */
    java.util.List<Post> posts(int tx, int tz, double apart) {
        int[] p = tile(tx, tz).pieces;
        java.util.List<Post> out = new java.util.ArrayList<>();
        Post last = null;
        for (int k = 0; k < p.length; k += PIECE) {
            if (p[k + 4] > 1) continue;
            double dx = p[k + 2] - p[k], dz = p[k + 3] - p[k + 1], len = Math.hypot(dx, dz);
            if (len < 1e-6) continue;
            for (int n = (int) Math.ceil(p[k + 5] / apart); n * apart < p[k + 5] + len; n++) {
                double t = (n * apart - p[k + 5]) / len;
                if (last != null && last.line == p[k + 6] && last.n >= n) continue;
                Post made = new Post((double) tx * TILE + p[k] + t * dx, (double) tz * TILE + p[k + 1] + t * dz, dx / len, dz / len, p[k + 4], p[k + 6], n, new Post[1]);
                if (last != null && last.line == made.line && last.n == n - 1) last.next[0] = made;
                out.add(last = made);
            }
        }
        return out;
    }
    static final int POST_TILE = TILE;

    /** A place on some highway in a square and which way it runs there, as x z dx dz, or null if a few tries find none. */
    int[] pick(int x0, int z0, int size, net.minecraft.util.RandomSource r) {
        for (int n = 0; n < 12; n++) {
            int tx = Math.floorDiv(x0 + r.nextInt(size), TILE), tz = Math.floorDiv(z0 + r.nextInt(size), TILE);
            int[] p = tile(tx, tz).pieces;
            for (int m = 0; p.length > 0 && m < 40; m++) {
                int k = r.nextInt(p.length / PIECE) * PIECE, x = tx * TILE + p[k], z = tz * TILE + p[k + 1];
                if (x >= x0 && z >= z0 && x < x0 + size && z < z0 + size) return new int[]{x, z, p[k + 2] - p[k], p[k + 3] - p[k + 1]};
            }
        }
        return null;
    }

    /**
     * Where a column lies on the road nearest to it.
     * @param x, z     the nearest point of its middle line
     * @param dx, dz   which way it runs there
     * @param along    blocks along its line
     * @param across   blocks from the middle line, negative on one side
     * @param half     from the middle to the edge of the paving
     * @param other    blocks between the column and the edge of the next nearest road
     */
    record Place(int kind, double x, double z, double dx, double dz, double along, double across, double half, double other) {
        double off() { return Math.abs(across); }
        /** How much the ground here follows the road and not the slope it crosses, 0..1. */
        double hold() {
            double out = off() - half - 1;
            if (out <= 0) return 1;
            // Between two roads the ground lies as it always did.
            double t = Math.clamp(1 - out / BANK, 0, 1) * Math.clamp((other - out + 1) / 4, 0, 1);
            return t * t * (3 - 2 * t);
        }
    }

    /** The road whose cutting, bank or paving a column is in, or null. */
    Place place(int x, int z) {
        Tile tile = tile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE));
        int lx = Math.floorMod(x, TILE), lz = Math.floorMod(z, TILE);
        int[] near = tile.cells.get(lz / CELL * CELLS + lx / CELL), p = tile.pieces;
        if (near == null) return null;
        double px = lx + 0.5, pz = lz + 0.5, best = Double.MAX_VALUE, bestT = 0, second = Double.MAX_VALUE;
        int k = -1;
        for (int piece : near) {
            int n = piece * PIECE;
            double ax = p[n], az = p[n + 1], dx = p[n + 2] - ax, dz = p[n + 3] - az, len = dx * dx + dz * dz;
            double t = len == 0 ? 0 : Math.clamp(((px - ax) * dx + (pz - az) * dz) / len, 0, 1);
            double d = Math.hypot(px - ax - t * dx, pz - az - t * dz) - HALF[p[n + 4]];
            if (d < best) {
                if (k >= 0 && p[k + 6] != p[n + 6]) second = best;
                best = d; bestT = t; k = n;
            } else if (d < second && p[k + 6] != p[n + 6]) second = d;
        }
        if (k < 0 || best > BANK + 1) return null;
        double dx = p[k + 2] - p[k], dz = p[k + 3] - p[k + 1], len = Math.max(1e-6, Math.hypot(dx, dz)), half = HALF[p[k + 4]];
        double cx = p[k] + bestT * dx, cz = p[k + 1] + bestT * dz, side = dx * (pz - cz) - dz * (px - cx) < 0 ? -1 : 1;
        return new Place(p[k + 4], x - lx + cx, z - lz + cz, dx / len, dz / len, p[k + 5] + bestT * len, side * (best + half), half, second);
    }

    /** How far a road has slid down the slope it crosses, 0 where it holds to 1 where nothing of it is left. */
    double slid(Place p, double steep) {
        double much = 0.6 * Math.clamp((steep - 16) / 28, 0, 1);
        return much == 0 ? 0 : Math.clamp((noise.even(p.x, p.z, 110, 67) - 1 + much) * 7, 0, 1);
    }

    /** How worn a stretch is, 0 nearly whole to 1 gone. It changes slowly along the road, and not at all across it. */
    private double wear(Place p, Decay d) {
        double stretch = 0.65 * noise.even(p.x, p.z, 1100, 62) + 0.35 * noise.even(p.x, p.z, 260, 63);
        return Math.clamp(1.35 * stretch - 0.36 + 0.16 * d.green() + 0.1 * d.frost() + 0.12 * d.roots() - 0.28 * d.dust() + 0.05 * p.kind, 0, 1);
    }

    /** The nearest place on a highway's middle line as x z, or null if none is within {@code reach} blocks. */
    double[] nearest(int x, int z, int reach) {
        double best = reach;
        double[] found = null;
        for (int tz = Math.floorDiv(z - reach, TILE); tz <= Math.floorDiv(z + reach, TILE); tz++) for (int tx = Math.floorDiv(x - reach, TILE); tx <= Math.floorDiv(x + reach, TILE); tx++) {
            int[] p = tile(tx, tz).pieces;
            double px = x - (double) tx * TILE, pz = z - (double) tz * TILE;
            for (int k = 0; k < p.length; k += PIECE) {
                double dx = p[k + 2] - p[k], dz = p[k + 3] - p[k + 1], len = dx * dx + dz * dz, t = len == 0 ? 0 : Math.clamp(((px - p[k]) * dx + (pz - p[k + 1]) * dz) / len, 0, 1);
                double cx = p[k] + t * dx, cz = p[k + 1] + t * dz, d = Math.hypot(px - cx, pz - cz);
                if (d < best) { best = d; found = new double[]{(double) tx * TILE + cx, (double) tz * TILE + cz}; }
            }
        }
        return found;
    }

    /** What a road does to a column. {@code top} is null where the natural ground shows; {@code trees} thins the woods. */
    record Trace(BlockState top, BlockState under, double trees) {}

    /**
     * @param voxel width of the blocks being drawn
     * @param natural the ground that would be here without the road
     * @param leads how near a gate to the Nether is, 0..1: the road has lasted better there, and the line that fed the gate shows in it
     */
    Trace at(Place p, int x, int z, int voxel, BlockState natural, Decay d, double leads) {
        double off = p.off(), half = p.half, wear = wear(p, d) * (1 - 0.6 * leads), green = d.green();
        if (off > half) {
            if (voxel > 4 && off < voxel * 0.45) off = 0;
            else return off > half + VERGE ? null : new Trace(null, null, 0.35 + 0.65 * (off - half) / VERGE);
        }
        Trace earth = new Trace(null, null, 0.1 + 0.5 * wear);
        // Soil washes and grows in from both edges until the two sides meet.
        int side = p.across < 0 ? 70 : 71;
        double creep = half * (0.06 + 1.2 * Math.pow(Math.clamp((wear - 0.2) / 0.75, 0, 1), 1.3) * (1 - 0.45 * d.dust())) * (1 + 0.6 * noise.at(x, z, 34, side));
        if (voxel > 4) return noise.hash(x, z, 64) * half < half - creep ? new Trace(paving(x, z, d), GRAVEL, 0) : earth;
        double in = half - off - creep + 0.7 * noise.at(x, z, 5, 72);
        if (in < 0) return earth;
        // Sand lies across it in long drifts, all the same way as the wind blows.
        if (d.dust() > 0.08) {
            double wind = 0.9 * noise.hash(0, 0, 73) - 0.45, u = x * Math.cos(wind) + z * Math.sin(wind), v = z * Math.cos(wind) - x * Math.sin(wind);
            if (0.5 + 0.8 * noise.at(u / 3, v, 14, 74) + 0.12 * noise.at(x, z, 5, 91) < d.dust() * (0.04 + 0.5 * wear)) return earth;
        }
        // Whoever went to the gates laid a line of dark stone in the old road, in longer and longer pieces towards the gate, with a little gold in it.
        if (leads > 0 && voxel == 1 && off < 0.5 && noise.even(p.x, p.z, 48, 92) < 0.3 + 0.65 * leads) return new Trace(noise.hash((long) Math.floor(p.x), (long) Math.floor(p.z), 93) < 0.06 + 0.12 * leads ? GILT : LID, GRAVEL, 0);
        if (voxel > 2) return new Trace(paving(x, z, d), GRAVEL, 0);
        // The slab breaks to plates some blocks wide, which go one by one where it is worst.
        double broken = Math.clamp((wear - 0.3) / 0.6 + 0.2 * d.frost(), 0, 1);
        double size = 5.5, first = Double.MAX_VALUE, next = Double.MAX_VALUE, lost = 1;
        long ci = (long) Math.floor(x / size), cj = (long) Math.floor(z / size);
        for (long j = cj - 1; j <= cj + 1; j++) for (long i = ci - 1; i <= ci + 1; i++) {
            double r = Math.hypot((i + 0.15 + 0.7 * noise.hash(i, j, 75)) * size - x - 0.5, (j + 0.15 + 0.7 * noise.hash(i, j, 76)) * size - z - 0.5);
            if (r < first) { next = first; first = r; lost = 0.4 * noise.hash(i, j, 77) + 0.6 * noise.even(i * size, j * size, 38, 78); }
            else next = Math.min(next, r);
        }
        if (lost < 0.62 * broken) return green > 0.25 && lost < 0.4 * broken ? earth : new Trace(noise.even(x, z, 6, 79) < 0.55 ? GRAVEL : crumbs(natural), GRAVEL, 0);
        // Cracks: right across at uneven distances, along the joint between the lanes, and round the plates of a broken slab.
        double run = 17 - 6 * d.frost(), s = p.along + 1.6 * noise.at(x, z, 6, 80);
        long n = (long) Math.floor(s / run);
        boolean crack = Math.abs(s - (n + 0.2 + 0.6 * noise.hash(n, p.kind, 81)) * run) < 0.55 && noise.hash(n, p.kind, 82) < 0.25 + 0.3 * d.frost() + 0.4 * wear
                || Math.abs(p.across + 0.8 * noise.at(x, z, 23, 83)) < 0.55 && noise.even(p.x, p.z, 70, 84) < 0.25 + 0.5 * wear
                || next - first < 0.9 && noise.even(x, z, 30, 85) < 1.2 * broken - 0.35;
        if (crack && noise.even(x, z, 4, 86) < 0.8) {
            BlockState fill = noise.even(x, z, 12, 87) < 1.5 * green ? d.moss() > 0.4 && noise.even(x, z, 9, 88) < d.moss() ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState()
                    : crumbs(natural);
            return new Trace(fill, GRAVEL, 0);
        }
        // Next to the soil it crumbles.
        if (in < 1.3 && noise.even(x, z, 5, 89) < 0.45) return new Trace(noise.hash(x, z, 90) < d.moss() ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : GRAVEL, GRAVEL, 0);
        return new Trace(paving(x, z, d), GRAVEL, 0);
    }

    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState GILT = Blocks.GILDED_BLACKSTONE.defaultBlockState(), LID = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();

    /** Asphalt in broad sheets of one shade: bleached by the sun in dry country, darker where it is damp. */
    private BlockState paving(int x, int z, Decay d) {
        double shade = 0.7 * noise.even(x, z, 130, 65) + 0.3 * noise.even(x, z, 11, 66) + 0.35 * d.dust() - 0.12 * d.green();
        return (shade < 0.24 ? Asphalt.DARK : shade < 0.7 ? Asphalt.WORN : Asphalt.BLEACHED).defaultBlockState();
    }

    /** Loose earth in the colours of the soil around. */
    private static BlockState crumbs(BlockState natural) {
        return natural.is(BlockTags.SAND) || natural.is(BlockTags.TERRACOTTA) ? natural : Blocks.COARSE_DIRT.defaultBlockState();
    }
}
