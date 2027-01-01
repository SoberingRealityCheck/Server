package dev.elysium.earth.gen;

import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The great radio dishes of the old world where they truly stand (data/dishes.tsv, from bake/bake_dishes.py), in ruins: the
 * Very Large Array with the beds of its railway and its empty stations, Green Bank, Arecibo, Goldstone and others, and
 * earth stations by the field. Each is a {@link Dish}; those of one place looked the same way when they stopped.
 *
 * <p>Places players had been near before the world had these stay without them.
 */
public final class EarthDishes implements Built {
    private static final int CELL = 1024, REACH = 260, FARTHEST = 5;
    private record Row(String site, Dish.Kind kind, int x, int z, int size, double lat) {}
    private static final List<Row> ROWS = new ArrayList<>();
    private static final Long2ObjectOpenHashMap<List<Integer>> IN = new Long2ObjectOpenHashMap<>();
    /** The beds of the railway the VLA's dishes were moved on: from, to. */
    private static final Long2ObjectOpenHashMap<List<double[]>> BEDS = new Long2ObjectOpenHashMap<>();
    /** How far beside its stations a track lay, and how wide the bed of its two pairs of rails was. */
    private static final double BESIDE = 30, BED = 4.6;

    /** The VLA's three arms, from its middle to their last station, and how far the open plain about them reaches. */
    private static final List<double[]> ARMS = new ArrayList<>();
    private static final double PLAIN = 4000;

    static {
        Map<String, List<Row>> arms = new HashMap<>();
        try (var in = new BufferedReader(new InputStreamReader(EarthDishes.class.getResourceAsStream("/elysium_earth/dishes.tsv"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.startsWith("#")) continue;
                String[] w = line.split("\t");
                Row row = new Row(w[0], Dish.Kind.valueOf(w[1].toUpperCase(Locale.ROOT)), Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4]), Double.parseDouble(w[5]));
                IN.computeIfAbsent(key(row.x, row.z), k -> new ArrayList<>()).add(ROWS.size());
                ROWS.add(row);
                if (row.site.startsWith("vla_")) arms.computeIfAbsent(row.site, k -> new ArrayList<>()).add(row);
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
        for (List<Row> arm : arms.values()) ARMS.add(new double[]{arm.getFirst().x, arm.getFirst().z, arm.getLast().x, arm.getLast().z});
        for (List<Row> arm : arms.values()) for (int i = 2; i < arm.size(); i++) {
            Row a = arm.get(i - 1), b = arm.get(i);
            double l = Math.hypot(b.x - a.x, b.z - a.z), ox = -(b.z - a.z) / l * BESIDE, oz = (b.x - a.x) / l * BESIDE;
            double[] bed = {a.x + ox, a.z + oz, b.x + ox, b.z + oz};
            long last = Long.MIN_VALUE;
            for (double t = 0; t <= l + 40; t += 40) {
                long at = key((int) (bed[0] + (bed[2] - bed[0]) * Math.min(1, t / l)), (int) (bed[1] + (bed[3] - bed[1]) * Math.min(1, t / l)));
                if (at != last) BEDS.computeIfAbsent(last = at, k -> new ArrayList<>()).add(bed);
            }
        }
    }
    private static long key(int x, int z) { return (long) Math.floorDiv(x, CELL) << 32 | Math.floorDiv(z, CELL) & 0xFFFFFFFFL; }

    private final EarthPower.World world;
    private final Noise noise;
    private final Standing[] all = new Standing[ROWS.size()];

    EarthDishes(EarthPower.World world, Noise noise) { this.world = world; this.noise = noise; }

    /** A dish as it is built near, and as it is drawn from afar. */
    private final class Standing {
        final Dish what;
        final int base;
        final boolean here;
        private volatile Masonry near, far, farther;
        private Boolean clear;
        Standing(Row row) {
            long array = (row.site.startsWith("vla_") ? "vla" : row.site).hashCode();
            // Where no source says: a field of them has small and middling ones, most of a size.
            double size = row.size > 0 ? row.size : 5 + 7 * noise.hash(array, 5, 600) * (0.5 + 0.5 * noise.hash(row.x, row.z, 600)) + (noise.hash(row.x, row.z, 599) < 0.12 ? 6 : 0);
            double worn = 0.6 * noise.even(row.x, row.z, 7000, 597) + 0.4 * noise.even(row.x, row.z, 300, 598);
            what = new Dish(row.x, row.z, row.kind, size, row.lat, array, worn, noise, world.decay(row.x, row.z));
            double water = world.water(2, row.x, row.z);
            base = (int) Math.round(world.land(2, row.x, row.z));
            here = (Double.isNaN(water) || row.kind == Dish.Kind.BOWL) && !world.older(row.x, row.z, what.wide() + 200) && world.free(row.x, row.z);
        }
        Masonry near() {
            Masonry made = near;
            return made != null ? made : (near = clear() ? what.build((x, z) -> world.surface((int) Math.floor(x), (int) Math.floor(z)), true) : new Masonry(base).sorted());
        }
        private synchronized boolean clear() {
            if (clear != null) return clear;
            boolean free = world.clear(what.x, what.z);
            int r = (int) (0.4 * what.size);
            for (int k = 0; k < 4 && free && r > 6; k++) free = world.unbuilt(what.x + (k % 2 == 0 ? r : -r), what.z + (k < 2 ? r : -r));
            return clear = free;
        }
        /** Shaped on the map that far view has at hand anyway. */
        Masonry far(int level) {
            Masonry made = level > 3 ? farther : far;
            if (made != null) return made;
            made = what.build((x, z) -> world.land(level > 3 ? 2 : 1, x, z), false);
            return level > 3 ? (farther = made) : (far = made);
        }
    }

    private Standing at(int n) {
        Standing known = all[n];
        // Worked out with no lock held: others must not wait for a map. Twice at worst, and the same each time.
        return known != null ? known : (all[n] = new Standing(ROWS.get(n)));
    }

    private List<Standing> over(int x0, int z0, int x1, int z1) {
        List<Standing> found = null;
        for (int j = Math.floorDiv(z0 - REACH, CELL); j <= Math.floorDiv(z1 + REACH, CELL); j++) for (int i = Math.floorDiv(x0 - REACH, CELL); i <= Math.floorDiv(x1 + REACH, CELL); i++) {
            List<Integer> in = IN.get((long) i << 32 | j & 0xFFFFFFFFL);
            if (in != null) for (int n : in) {
                Row row = ROWS.get(n);
                if (row.x + REACH < x0 || row.x - REACH > x1 || row.z + REACH < z0 || row.z - REACH > z1) continue;
                Standing s = at(n);
                int w = s.what.wide();
                if (s.here && s.what.x - w <= x1 && s.what.x + w >= x0 && s.what.z - w <= z1 && s.what.z + w >= z0) (found == null ? found = new ArrayList<>(4) : found).add(s);
            }
        }
        return found == null ? List.of() : found;
    }

    /** The dishes in a box, in words: for tests and for looking at. */
    public List<String> dishes(int x0, int z0, int x1, int z1) {
        return over(x0, z0, x1, z1).stream().filter(s -> s.what.x >= x0 && s.what.x <= x1 && s.what.z >= z0 && s.what.z <= z1).map(s -> s.what.x + " " + s.base + " " + s.what.z + " " + s.what.plan()).toList();
    }

    // The ground ---------------------------------------------------------------------------------

    /**
     * The share of the region's own trees that stand here: few under a dish, and few on the plain the VLA was built on,
     * which is open grass.
     */
    double trees(int x, int z) {
        double left = 1, off = PLAIN;
        for (double[] arm : ARMS) {
            if (x < Math.min(arm[0], arm[2]) - PLAIN || x > Math.max(arm[0], arm[2]) + PLAIN || z < Math.min(arm[1], arm[3]) - PLAIN || z > Math.max(arm[1], arm[3]) + PLAIN) continue;
            double dx = arm[2] - arm[0], dz = arm[3] - arm[1], t = Math.clamp(((x - arm[0]) * dx + (z - arm[1]) * dz) / (dx * dx + dz * dz), 0, 1);
            off = Math.min(off, Math.hypot(arm[0] + t * dx - x, arm[1] + t * dz - z));
        }
        if (off < PLAIN && !world.older(x, z, 16)) left = Math.clamp(0.08 + 1.5 * (off / PLAIN - 0.45) + 0.5 * (noise.even(x, z, 260, 588) - 0.5), 0.05, 1);
        for (Standing s : over(x, z, x, z)) {
            double yard = s.what.yard();
            left = Math.min(left, Math.clamp((Math.hypot(s.what.x - x, s.what.z - z) - yard) / (6 + 0.35 * yard), 0, 1));
        }
        return left;
    }

    /**
     * Gravel where a dish turned and where its railway lay, as far as soil hasn't taken it back, or null.
     * Close by also the footings, and bare stones where a tree would grow into a bowl hung over them: nothing roots there.
     */
    BlockState cover(int voxel, int x, int z) {
        for (Standing s : over(x, z, x, z)) {
            if (voxel == 1 && Math.hypot(s.what.x - x, s.what.z - z) < s.what.yard() + 6) {
                int ground = world.surface(x, z);
                BlockState foot = s.near().get(x, ground, z);
                if (foot != null && foot.isSolidRender()) return foot;
                if (s.what.cup(x, z) - (long) ground < 18 && noise.even(x, z, 5, 587) < 0.9) return (noise.hash(x, z, 586) < 0.55 ? Blocks.MOSSY_COBBLESTONE : Blocks.GRAVEL).defaultBlockState();
            }
            double d = Math.hypot(s.what.x - x, s.what.z - z) / Math.max(5, 0.42 * s.what.size);
            if (s.what.kind != Dish.Kind.BOWL && d < 1 && noise.even(x, z, 6, 590) > 0.25 + 0.5 * d + 0.3 * world.decay(x, z).green()) return noise.even(x, z, 4, 591) < 0.7 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
        }
        List<double[]> beds = BEDS.get(key(x, z));
        if (beds == null) return null;
        for (double[] b : beds) {
            double dx = b[2] - b[0], dz = b[3] - b[1], l = Math.hypot(dx, dz), t = ((x - b[0]) * dx + (z - b[1]) * dz) / l, off = ((z - b[1]) * dx - (x - b[0]) * dz) / l;
            if (t < 0 || t > l || Math.abs(off) > BED + 1.2 * noise.at(x, z, 7, 592)) continue;
            if (noise.even(x, z, 34, 593) + 0.3 * (noise.hash(x, z, 594) - 0.5) > 0.74 || world.older(x, z, 60) || !world.free(x, z)) return null;
            // Sleepers under each pair of rails, rotted to dark lines.
            double one = Math.abs(Math.abs(off) - 2.6);
            if (one < 1.6 && Math.floorMod((int) Math.floor(t), 3) == 0 && noise.even(x, z, 9, 595) < 0.6) return (noise.hash(x, z, 596) < 0.6 ? Blocks.COARSE_DIRT : Blocks.PACKED_MUD).defaultBlockState();
            return (noise.even(x, z, 5, 589) < 0.75 ? Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState();
        }
        return null;
    }

    // Into the world -----------------------------------------------------------------------------

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Standing s : over(x, z, x, z)) top = Math.max(top, s.near().roof(x, z));
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Standing s : over(x0, z0, x1, z1)) top = Math.max(top, s.base + s.what.high() + 16);
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (Standing s : over(x, z, x, z)) if (Math.hypot(s.what.x - x, s.what.z - z) < s.what.yard() + 8) return true;
        return false;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, z0 = cz << 4;
        for (Standing s : over(x0, z0, x0 + 15, z0 + 15)) s.near().place(section, cx, cy, cz, blockEntities);
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        // A dish is broad and thin: from afar a voxel it fills a third of the face of shows it.
        for (Standing s : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) if (1 << level <= 1.5 * s.what.size) s.far(level).far(level, x0, y0, z0, height, out, Math.max(1, (1 << 2 * level) / 3));
    }
}
