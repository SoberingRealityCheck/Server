package dev.elysium.earth.gen;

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
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The old highways between towns: the real motorways, trunk and primary roads of North America (bake/bake_roads.py), a
 * long time after anyone mended them. A road is only a surface. It lies on the surveyed ground, which has the real
 * cuttings and banks in it already, and what is left of its paving thins out towards ragged edges and gives way to the
 * soil around it, more where woods grow than in the desert. Whole stretches are gone. Nothing is lit.
 */
final class OldRoads {
    /** Blocks from the middle line to the edge of the paving, by class: motorways are drawn once for each direction. */
    private static final double[] HALF = {6.2, 4.8, 4.0};
    private static final int TILE = 32768, STEP = 2, CELL = 128, CELLS = TILE / CELL, KEPT = 24;
    /** Beyond the paving a road still keeps trees off, this far. */
    private static final double VERGE = 5;
    private static final double REACH = 6.2 * 1.35 + VERGE;

    /** A tile's straight pieces, x0 z0 x1 z1 class in blocks from its corner, and which of them pass each cell. */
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
        while (in.at < got) {
            int kind = in.b[in.at++], points = in.varint(), x = 0, z = 0;
            for (int p = 0; p < points; p++) {
                int fromX = x, fromZ = z;
                x += in.signed() * STEP; z += in.signed() * STEP;
                if (p == 0) continue;
                int piece = pieces.size() / 5;
                pieces.add(fromX); pieces.add(fromZ); pieces.add(x); pieces.add(z); pieces.add(kind);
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
    int pieces(int x, int z) { return tile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE)).pieces.length / 5; }

    /** A place on some highway in a square and which way it runs there, as x z dx dz, or null if a few tries find none. */
    int[] pick(int x0, int z0, int size, net.minecraft.util.RandomSource r) {
        for (int n = 0; n < 12; n++) {
            int tx = Math.floorDiv(x0 + r.nextInt(size), TILE), tz = Math.floorDiv(z0 + r.nextInt(size), TILE);
            int[] p = tile(tx, tz).pieces;
            for (int m = 0; p.length > 0 && m < 40; m++) {
                int k = r.nextInt(p.length / 5) * 5, x = tx * TILE + p[k], z = tz * TILE + p[k + 1];
                if (x >= x0 && z >= z0 && x < x0 + size && z < z0 + size) return new int[]{x, z, p[k + 2] - p[k], p[k + 3] - p[k + 1]};
            }
        }
        return null;
    }

    /** What a road does to a column. {@code top} is null where the natural ground shows; {@code trees} thins the woods. */
    record Trace(BlockState top, BlockState under, double trees) {}

    /**
     * @param voxel width of the blocks being drawn
     * @param natural the ground that would be here without the road
     * @param regrowth 0 in the desert to 1 in wet woods: how much the land has taken back
     */
    Trace at(int x, int z, int voxel, BlockState natural, double regrowth) {
        if (voxel > 32) return null;
        Tile tile = tile(Math.floorDiv(x, TILE), Math.floorDiv(z, TILE));
        int lx = Math.floorMod(x, TILE), lz = Math.floorMod(z, TILE);
        int[] near = tile.cells.get(lz / CELL * CELLS + lx / CELL);
        if (near == null) return null;
        double px = lx + 0.5, pz = lz + 0.5, best = Double.MAX_VALUE;
        int kind = 0;
        for (int piece : near) {
            int k = piece * 5;
            int[] p = tile.pieces;
            double ax = p[k], az = p[k + 1], dx = p[k + 2] - ax, dz = p[k + 3] - az, len = dx * dx + dz * dz;
            double t = len == 0 ? 0 : Math.clamp(((px - ax) * dx + (pz - az) * dz) / len, 0, 1);
            double ex = px - ax - t * dx, ez = pz - az - t * dz, d = Math.sqrt(ex * ex + ez * ez) / HALF[p[k + 4]];
            if (d < best) { best = d; kind = p[k + 4]; }
        }
        // The edge wanders: broken away here, spilled over there.
        double half = HALF[kind] * (1 + 0.22 * noise.at(x, z, 37, 60) + 0.13 * noise.at(x, z, 9, 61));
        double d = best * HALF[kind];
        if (d > half + VERGE || voxel > 4 && d > Math.max(half, voxel * 0.45)) return null;
        // How well this stretch has lasted, over a few hundred blocks, and holes some blocks wide in it.
        double lasted = Math.clamp(noise.even(x, z, 260, 62) * 1.5 - 0.25 - 0.45 * regrowth, 0, 1);
        double edge = Math.clamp((half - d) / (0.35 * half), 0, 1);
        double share = (0.10 + 0.82 * lasted) * edge;
        double trees = d > half ? 0.35 + 0.65 * (d - half) / VERGE : (1 - lasted) * 0.45 * regrowth;
        double patch = 0.65 * noise.even(x, z, 7, 63) + 0.35 * noise.hash(x, z, 64);
        if (voxel > 4) patch = 0.5 * patch + 0.25;
        if (patch >= share) return new Trace(null, null, trees);
        double mix = noise.even(x, z, 13, 65) * 0.6 + noise.hash(x, z, 66) * 0.4, sound = patch / Math.max(share, 1e-6);
        // Towards its edges and holes the paving is rubble in the colours of the soil around it.
        BlockState top = sound > 0.72 ? crumbs(natural, mix)
                : mix < 0.4 ? Blocks.TUFF.defaultBlockState() : mix < 0.56 ? Blocks.ANDESITE.defaultBlockState()
                : mix < 0.8 ? GRAVEL : regrowth > 0.45 ? Blocks.MOSSY_COBBLESTONE.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState();
        return new Trace(top, GRAVEL, trees);
    }

    private static final BlockState GRAVEL = Blocks.GRAVEL.defaultBlockState();

    private static BlockState crumbs(BlockState natural, double mix) {
        if (mix < 0.4) return GRAVEL;
        if (natural.is(BlockTags.SAND)) return mix < 0.7 ? natural : Blocks.PACKED_MUD.defaultBlockState();
        return Blocks.COARSE_DIRT.defaultBlockState();
    }
}
