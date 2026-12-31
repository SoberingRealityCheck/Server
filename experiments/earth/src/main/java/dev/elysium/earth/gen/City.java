package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A capital of the after age: a kingdom's great building at its heart, and about it a town with its streets, works, farms and
 * forts inside one wall. What every such city shares is here; how one is laid out is its own.
 *
 * <p>The land draws the wall: it runs out as far as the ground stays easy, and is held in where a cliff or a drop comes first. The city
 * is far too large to make at once, so it is a list of parts, each made when somebody first comes near it.
 */
abstract class City extends Ruin {
    static final int WIDE = 350;
    private static final int ROUND = 180, CELL = 5;

    /** One thing built: made when first asked for. */
    final class Part {
        final String what;
        final int x, z, reach, top;
        private final long seed;
        private final Consumer<Work> maker;
        private volatile Masonry made;
        Part(String what, double x, double z, double reach, int top, Consumer<Work> maker) {
            this.what = what; this.x = (int) Math.floor(x); this.z = (int) Math.floor(z); this.reach = (int) Math.ceil(reach) + 1; this.top = top; this.maker = maker;
            seed = City.this.seed ^ (this.x * 341873128712L + this.z * 132897987541L + what.hashCode());
        }
        Masonry blocks() {
            Masonry known = made;
            if (known != null) return known;
            synchronized (this) {
                if (made != null) return made;
                Masonry pile = new Masonry(top);
                maker.accept(new Work(pile, RandomSource.create(seed)));
                return made = pile.finish(City.this::dug);
            }
        }
    }
    record Work(Masonry pile, RandomSource r) {}

    /** A plot with something on it. @param a half its length  @param b half its depth  @param turn the way its length runs  @param door the way its door faces  @param whole how much still stands, 0..1 */
    record Lot(String of, double x, double z, int floor, double a, double b, double turn, double door, double whole) {
        double reach() { return Math.max(a, b); }
        double along(double px, double pz) { return (px - x) * Math.cos(turn) + (pz - z) * Math.sin(turn); }
        double across(double px, double pz) { return -(px - x) * Math.sin(turn) + (pz - z) * Math.cos(turn); }
        /** Blocks outside its rounded walls, nearly; negative within. */
        double outside(double px, double pz) {
            double u = Math.abs(along(px, pz)) / a, v = Math.abs(across(px, pz)) / b, k = Math.pow(Math.pow(u, 3.2) + Math.pow(v, 3.2), 1 / 3.2);
            return (k - 1) * Math.min(a, b);
        }
    }

    protected final double[] rim = new double[ROUND];
    protected final List<Lot> lots = new ArrayList<>();
    private final Map<Long, List<Lot>> lotsBy = new HashMap<>();
    protected final List<Part> parts = new ArrayList<>();
    private final Map<Long, List<Part>> partsBy = new HashMap<>();
    /** Blocks from the middle of the nearest street, up to 8, and how wide that one is by half. */
    private final float[] ways = new float[(2 * WIDE + 1) * (2 * WIDE + 1)];
    protected Ruin heart;
    private final DoubleBinaryOperator eased, shaped;

    /** @param least how near the wall may come to the heart  @param most how far out it goes on easy ground */
    City(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator natural, double least, double most) {
        super(x, z, WIDE, seed, gloom, noise, decay, natural);
        java.util.Arrays.fill(ways, 8);
        eased = remembered(x, z, WIDE + 20, (px, pz) -> {
            double sum = 0;
            for (int i = 0; i < 25; i++) sum += land.applyAsDouble(px + 6 * (i % 5 - 2), pz + 6 * (i / 5 - 2));
            return sum / 25;
        });
        shaped = remembered(x, z, WIDE + 20, this::shape);
        reachOut(least, most);
    }

    // The wall's line ----------------------------------------------------------------------------

    private void reachOut(double least, double most) {
        double[] free = new double[ROUND];
        double middle = eased.applyAsDouble(x, z);
        for (int i = 0; i < ROUND; i++) {
            double a = i * 2 * Math.PI / ROUND, d = least, last = eased.applyAsDouble(x + d * Math.cos(a), z + d * Math.sin(a));
            for (; d < most; d += 6) {
                double there = eased.applyAsDouble(x + (d + 6) * Math.cos(a), z + (d + 6) * Math.sin(a));
                if (Math.abs(there - last) > 3.4 || Math.abs(there - middle) > 34) break;
                last = there;
            }
            free[i] = Math.min(d, most);
        }
        // Held in by what lies to either side, then drawn in one easy line.
        double[] least3 = new double[ROUND];
        for (int i = 0; i < ROUND; i++) { least3[i] = most; for (int k = -4; k <= 4; k++) least3[i] = Math.min(least3[i], free[Math.floorMod(i + k, ROUND)]); }
        for (int i = 0; i < ROUND; i++) {
            double sum = 0, all = 0;
            for (int k = -9; k <= 9; k++) { double w = Math.exp(-k * k / 30.0); sum += w * least3[Math.floorMod(i + k, ROUND)]; all += w; }
            rim[i] = sum / all;
        }
    }
    /** Blocks from the middle to the wall, that way. */
    double rim(double a) {
        double k = a / (2 * Math.PI) * ROUND;
        int i = (int) Math.floor(k);
        double t = k - i;
        return rim[Math.floorMod(i, ROUND)] * (1 - t) + rim[Math.floorMod(i + 1, ROUND)] * t;
    }
    /** Blocks in from the wall's line, square to it; negative outside. */
    double in(double px, double pz) {
        double a = Math.atan2(pz - z, px - x), r = rim(a), lean = (rim(a + 0.05) - rim(a - 0.05)) / 0.1 / r;
        return (r - Math.hypot(px - x, pz - z)) / Math.sqrt(1 + lean * lean);
    }
    double[] at(double a, double d) { return new double[]{x + 0.5 + d * Math.cos(a), z + 0.5 + d * Math.sin(a)}; }
    /** Directions along the wall, evenly spaced by the blocks between them. */
    protected double[] along(double from, double apart) {
        double length = 0;
        int fine = 1440;
        double[] sum = new double[fine + 1];
        for (int i = 0; i < fine; i++) {
            double a = from + i * 2 * Math.PI / fine, b = from + (i + 1) * 2 * Math.PI / fine;
            double[] p = at(a, rim(a)), q = at(b, rim(b));
            sum[i + 1] = length += Math.hypot(p[0] - q[0], p[1] - q[1]);
        }
        int n = (int) Math.round(length / apart), k = 0;
        double[] all = new double[n];
        for (int i = 0; i < n; i++) { while (sum[k] < i * length / n) k++; all[i] = from + k * 2 * Math.PI / fine; }
        return all;
    }

    // Streets and plots --------------------------------------------------------------------------

    private int cell(int px, int pz) { int i = px - x + WIDE, j = pz - z + WIDE; return i < 0 || j < 0 || i > 2 * WIDE || j > 2 * WIDE ? -1 : j * (2 * WIDE + 1) + i; }
    /** Blocks from the edge of the nearest street; up to 8, and negative on one. */
    double way(double px, double pz) { int i = cell((int) Math.floor(px), (int) Math.floor(pz)); return i < 0 ? 8 : ways[i]; }
    protected void street(double half, double[]... line) {
        for (int n = 0; n + 1 < line.length; n++) {
            double dx = line[n + 1][0] - line[n][0], dz = line[n + 1][1] - line[n][1], length = Math.hypot(dx, dz);
            for (double t = 0; t <= length; t += 0.7) {
                double cx = line[n][0] + dx * t / length, cz = line[n][1] + dz * t / length;
                for (int px = (int) (cx - half - 8); px <= cx + half + 8; px++) for (int pz = (int) (cz - half - 8); pz <= cz + half + 8; pz++) {
                    int i = cell(px, pz);
                    if (i >= 0) ways[i] = Math.min(ways[i], (float) (Math.hypot(px + 0.5 - cx, pz + 0.5 - cz) - half));
                }
            }
        }
    }

    private static long key(int cx, int cz) { return (long) cx << 32 ^ cz & 0xFFFFFFFFL; }
    /** Takes a plot if nothing is in its way: no street, no wall, no neighbor. */
    protected boolean settle(Lot lot, double yard, double wall) {
        double r = lot.reach();
        for (double u = -1; u <= 1; u += 0.5) for (double v = -1; v <= 1; v += 0.5) {
            double px = lot.x + u * lot.a * Math.cos(lot.turn) - v * lot.b * Math.sin(lot.turn), pz = lot.z + u * lot.a * Math.sin(lot.turn) + v * lot.b * Math.cos(lot.turn);
            if (way(px, pz) < 1.2 || in(px, pz) < wall || !level(px, pz, lot.floor, 2.6)) return false;
        }
        for (Lot o : lots) {
            // Works need room about them to be worked in.
            double room = o.of.equals("home") ? yard : Math.max(yard, 3.5);
            if (Math.hypot(o.x - lot.x, o.z - lot.z) < o.reach() + r + room && (o.outside(lot.x, lot.z) < Math.min(lot.a, lot.b) + room || lot.outside(o.x, o.z) < Math.min(o.a, o.b) + room)) return false;
        }
        lots.add(lot);
        int m = (int) r + 9;
        for (int cx = (int) lot.x - m >> CELL; cx <= (int) lot.x + m >> CELL; cx++) for (int cz = (int) lot.z - m >> CELL; cz <= (int) lot.z + m >> CELL; cz++) lotsBy.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(lot);
        return true;
    }
    protected List<Lot> lotsBy(int px, int pz) { return lotsBy.getOrDefault(key(px >> CELL, pz >> CELL), List.of()); }
    protected int floor(double px, double pz) { return (int) Math.round(eased.applyAsDouble(px, pz)); }
    /** Whether the ground at a place, with what the heart does to it, is near enough to a floor's height to build on. */
    protected boolean level(double px, double pz, int floor, double most) {
        int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
        return Math.abs(heart.ground(bx, bz, eased.applyAsDouble(px, pz)) - floor) <= most;
    }
    protected DoubleBinaryOperator eased() { return eased; }

    protected void part(String what, double px, double pz, double reach, int top, Consumer<Work> maker) {
        Part p = new Part(what, px, pz, reach, top, maker);
        parts.add(p);
        for (int cx = p.x - p.reach >> CELL; cx <= p.x + p.reach >> CELL; cx++) for (int cz = p.z - p.reach >> CELL; cz <= p.z + p.reach >> CELL; cz++) partsBy.computeIfAbsent(key(cx, cz), k -> new ArrayList<>()).add(p);
    }
    private Set<Part> over(int x0, int z0, int x1, int z1) {
        Set<Part> all = new LinkedHashSet<>();
        if ((x1 >> CELL) - (x0 >> CELL) > 12) { for (Part p : parts) if (p.x - p.reach <= x1 && p.x + p.reach >= x0 && p.z - p.reach <= z1 && p.z + p.reach >= z0) all.add(p); return all; }
        for (int cx = x0 >> CELL; cx <= x1 >> CELL; cx++) for (int cz = z0 >> CELL; cz <= z1 >> CELL; cz++) all.addAll(partsBy.getOrDefault(key(cx, cz), List.of()));
        return all;
    }

    // Ground -------------------------------------------------------------------------------------

    private double shape(double px, double pz) {
        double h = eased.applyAsDouble(px, pz), off = 7, floor = 0;
        for (Lot o : lotsBy((int) Math.floor(px), (int) Math.floor(pz))) { double d = o.outside(px, pz); if (d < off) { off = d; floor = o.floor; } }
        if (off < 7) { double k = Math.clamp((off - 1.5) / 5.5, 0, 1); h = floor * (1 - k) + h * k; }
        return heart.ground((int) Math.floor(px), (int) Math.floor(pz), h);
    }
    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) >= WIDE) return natural;
        double in = in(cx, cz);
        // Before the wall the country's own ground comes back; the heart shapes its own, also beyond.
        double t = Math.clamp((in + 22) / 16, 0, 1);
        if (t <= 0 && Math.hypot(cx - x, cz - z) >= heart.wide) return natural;
        double made = shaped.applyAsDouble(px, pz);
        if (t < 1 && Math.hypot(cx - x, cz - z) < heart.wide) return Math.round(heart.ground(px, pz, natural) * (1 - t) + made * t);
        return Math.round(natural * (1 - t) + made * t);
    }
    @Override boolean within(int px, int pz, int margin) { double d = Math.hypot(px - x, pz - z); return d < WIDE + margin && d < Math.max(heart.wide, rim(Math.atan2(pz - z, px - x)) + 24) + margin; }
    @Override double trees(int px, int pz) {
        double in = in(px + 0.5, pz + 0.5);
        return in > -4 ? 0 : Math.min(Math.clamp((-in - 6) / 16, 0, 1), heart.trees(px, pz));
    }
    @Override boolean covers(int px, int pz) { return in(px + 0.5, pz + 0.5) > -5 || heart.covers(px, pz); }
    @Override protected boolean black(int px, int y, int pz) { return false; }

    // Into the world -----------------------------------------------------------------------------

    /** All of it at once: for tests and pictures. The game asks for a part at a time. */
    @Override protected Masonry build() {
        Masonry all = new Masonry(base);
        parts.parallelStream().forEach(Part::blocks);
        heart.blocks().cubes().values().forEach(cube -> cube.forEach(b -> all.put(b.x(), b.y(), b.z(), b.state())));
        for (Part p : parts) p.blocks().cubes().values().forEach(cube -> cube.forEach(b -> all.put(b.x(), b.y(), b.z(), b.state())));
        return all.sorted();
    }
    @Override protected BlockState block(int px, int y, int pz) {
        BlockState there = heart.blocks().get(px, y, pz);
        for (Part p : over(px, pz, px, pz)) { BlockState s = p.blocks().get(px, y, pz); if (s != null) there = s; }
        return there;
    }
    @Override int roof(int px, int pz) {
        int top = heart.roof(px, pz);
        for (Part p : over(px, pz, px, pz)) top = Math.max(top, p.blocks().roof(px, pz));
        return top;
    }
    @Override void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        heart.place(section, cx, cy, cz, blockEntities);
        for (Part p : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) p.blocks().place(section, cx, cy, cz, blockEntities);
    }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) {
        heart.beings(cx, cy, cz, entities);
        for (Part p : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) p.blocks().beings(cx, cy, cz, entities);
    }
    @Override void far(int level, int x0, int y0, int z0, int height, io.github.pirut.chunks3.gen.Built.Voxels out) {
        int wide = (16 << level) - 1;
        heart.far(level, x0, y0, z0, height, out);
        for (Part p : over(x0, z0, x0 + wide, z0 + wide)) p.blocks().far(level, x0, y0, z0, height, out);
    }
    @Override int summit() { int top = heart.summit(); for (Part p : parts) top = Math.max(top, p.top); return top; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        int top = heart.summit(x0, z0, x1, z1);
        for (Part p : over(x0, z0, x1, z1)) top = Math.max(top, p.top);
        return top;
    }
}
