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
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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
    protected static final BlockState AIR = Masonry.AIR, PLANK = named("oak_planks"), BEAM = named("stripped_oak_log"), HAY = Blocks.HAY_BLOCK.defaultBlockState(), DIRT = Blocks.COARSE_DIRT.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(),
            BARREL = Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP);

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
                pile.water = flooded();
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
    /** Places one should be able to walk to. */
    protected final Map<String, int[]> marks = new java.util.LinkedHashMap<>();
    private final DoubleBinaryOperator eased, shaped;

    City(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator natural) {
        super(x, z, WIDE, seed, gloom, noise, decay, natural);
        java.util.Arrays.fill(ways, 8);
        eased = remembered(x, z, WIDE + 20, (px, pz) -> {
            double sum = 0;
            for (int i = 0; i < 25; i++) sum += land.applyAsDouble(px + 6 * (i % 5 - 2), pz + 6 * (i / 5 - 2));
            return sum / 25;
        });
        shaped = remembered(x, z, WIDE + 20, this::shape);
    }

    // The wall's line ----------------------------------------------------------------------------

    /** What it takes for easy ground: the most its height may change in six blocks, and from the middle. */
    protected double steepest() { return 3.4; }
    protected double highest() { return 34; }
    /** And under a house, from its floor. */
    protected double uneven() { return 2.6; }
    /** For one that stands in water: how high that stands by the column. */
    protected java.util.function.IntBinaryOperator flooded() { return null; }

    /** Draws the wall's line. @param least how near it may come to the heart  @param far how far out it goes on easy ground, by the way */
    protected void reachOut(double least, java.util.function.DoubleUnaryOperator far) {
        double[] free = new double[ROUND];
        double middle = eased.applyAsDouble(x, z);
        for (int i = 0; i < ROUND; i++) {
            double a = i * 2 * Math.PI / ROUND, most = far.applyAsDouble(a), d = least, last = eased.applyAsDouble(x + d * Math.cos(a), z + d * Math.sin(a));
            for (; d < most; d += 6) {
                double there = eased.applyAsDouble(x + (d + 6) * Math.cos(a), z + (d + 6) * Math.sin(a));
                if (Math.abs(there - last) > steepest() || Math.abs(there - middle) > highest()) break;
                last = there;
            }
            free[i] = Math.min(d, most);
        }
        // Held in by what lies to either side, then drawn in one easy line.
        double[] least3 = new double[ROUND];
        for (int i = 0; i < ROUND; i++) { least3[i] = 1e9; for (int k = -4; k <= 4; k++) least3[i] = Math.min(least3[i], free[Math.floorMod(i + k, ROUND)]); }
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
            if (way(px, pz) < 1.2 || in(px, pz) < wall || !open(px, pz) || !level(px, pz, lot.floor, uneven())) return false;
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
    /** Whether a plot may take this ground. */
    protected boolean open(double px, double pz) { return true; }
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

    // A market, where people still live ------------------------------------------------------------

    /** Whether something is a part of the market, which is built with it and not as a house. */
    protected static boolean sold(Lot o) { return o.of().equals("stall") || o.of().equals("bell"); }
    /**
     * Stalls under bright cloth along the street where most find room, about the bell all go to once a day.
     * @param where which ground it may take  @param cloth the names of the dyes  @param from the peoples who come  @param post what holds up the cloth
     */
    protected void market(java.util.function.BiPredicate<Double, Double> where, String[] cloth, String[] from, BlockState post) {
        RandomSource r = RandomSource.create(seed ^ 0x4D41524B4554L);
        double[] best = null;
        int most = 0;
        for (int n = 0; n < 900; n++) {
            double[] c = at(r.nextDouble() * 2 * Math.PI, 60 + r.nextDouble() * 150);
            if (way(c[0], c[1]) > -0.8 || in(c[0], c[1]) < 26 || !where.test(c[0], c[1])) continue;
            int room = 0;
            for (int k = 0; k < 40; k++) {
                double t = k * 2.4, d = 4 + 20 * Math.sqrt(k / 40.0), px = c[0] + d * Math.cos(t), pz = c[1] + d * Math.sin(t), off = way(px, pz);
                if (off > 1.5 && off < 6 && where.test(px, pz) && open(px, pz) && level(px, pz, floor(px, pz), 1.6)) room++;
            }
            if (room > most) { most = room; best = c; }
        }
        if (best == null) return;
        double[] c = best;
        int stalls = 0, want = 6 + r.nextInt(4);
        boolean bell = false;
        for (int n = 0; n < 1500 && stalls < want; n++) {
            double t = r.nextDouble() * 2 * Math.PI, d = bell ? 4 + 26 * Math.sqrt(r.nextDouble()) : 9 * r.nextDouble(), px = c[0] + d * Math.cos(t), pz = c[1] + d * Math.sin(t);
            if (!where.test(px, pz)) continue;
            // Its front is to the street.
            double gx = way(px + 1.5, pz) - way(px - 1.5, pz), gz = way(px, pz + 1.5) - way(px, pz - 1.5), off = way(px, pz);
            if (off < 1 || off > (bell ? 5.5 : 4) || Math.hypot(gx, gz) < 1) continue;
            double door = Math.atan2(-gz, -gx);
            if (settle(bell ? new Lot("stall", px, pz, floor(px, pz), 2.8 + 0.9 * r.nextDouble(), 2.1, door + Math.PI / 2, door, 1) : new Lot("bell", px, pz, floor(px, pz), 1.4, 1.4, door + Math.PI / 2, door, 1), 1.2, 12)) { if (bell) stalls++; else bell = true; }
            else if (!bell && n > 700) break;
        }
        for (Lot o : lots) if (o.of().equals("stall")) part("stall", o.x(), o.z(), o.reach() + 3, o.floor() + 9, w -> stall(w, o, cloth, from, post));
        else if (o.of().equals("bell")) { marks.put("market", new int[]{(int) Math.floor(o.x() + 3 * Math.cos(o.door())), o.floor() + 1, (int) Math.floor(o.z() + 3 * Math.sin(o.door()))});
            part("bell", o.x(), o.z(), 5, o.floor() + 9, w -> {
            int px = (int) Math.floor(o.x()), pz = (int) Math.floor(o.z()), f = o.floor();
            for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) if (i == 0 || k == 0) for (int y = Math.min(dug(px + i, pz + k), f); y <= f + (i == 0 && k == 0 ? 1 : 0); y++) w.pile().put(px + i, y, pz + k, i == 0 && k == 0 && y == f + 1 ? band() : wall(px + i, y, pz + k));
            w.pile().put(px, f + 2, pz, Blocks.BELL.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.fromYRot(Math.toDegrees(o.door()) - 90)));
        }); }
        // Some who are only looking.
        for (int n = 0, put = 0; n < 200 && put < 7; n++) {
            double[] p = {c[0] + 9 * r.nextGaussian(), c[1] + 9 * r.nextGaussian()};
            if (way(p[0], p[1]) > -0.7) continue;
            int which = put++;
            part("animal", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); w.pile().live(px, dug(px, pz) + 1, pz, which == 0 ? being("iron_golem", w.r()) : Folk.villager(w.r(), from[w.r().nextInt(from.length)], "none", w.r().nextInt(4) == 0)); });
        }
    }
    private static final String[] TRADES = {"farmer", "fisherman", "shepherd", "leatherworker", "butcher", "mason", "cartographer", "fletcher"};
    private void stall(Work w, Lot o, String[] cloth, String[] from, BlockState post) {
        RandomSource r = w.r();
        int f = o.floor(), one = r.nextInt(cloth.length), other = (one + 1 + r.nextInt(cloth.length - 1)) % cloth.length, reach = (int) o.reach() + 2;
        double sag = 0.4 * r.nextDouble();
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), t = (px + 0.5 - o.x()) * Math.cos(o.door()) + (pz + 0.5 - o.z()) * Math.sin(o.door());
            if (Math.abs(u) > o.a() + 0.2 || Math.abs(t) > o.b() + 0.2) continue;
            // It slopes to the street, in stripes.
            BlockState on = named(cloth[Math.floorMod((int) Math.floor(u / 1.3 + 40), 2) == 0 ? one : other] + "_wool");
            if (t < sag) w.pile().put(px, f + 4, pz, on);
            if (t > sag - 1.1) w.pile().put(px, f + 3, pz, on);
        }
        for (int i = -1; i <= 1; i += 2) for (int k = -1; k <= 1; k += 2) {
            int[] p = spot(o, i * (o.a() - 0.4), k * (o.b() - 0.4));
            for (int y = Math.min(dug(p[0], p[1]), f) + 1; y <= f + 4; y++) { BlockState there = w.pile().get(p[0], y, p[1]); if (there != null && !there.isAir()) break; w.pile().put(p[0], y, p[1], post); }
        }
        String work = TRADES[r.nextInt(TRADES.length)];
        BlockState[] goods = switch (work) {
            case "farmer" -> new BlockState[]{HAY, named("pumpkin"), named("composter"), named("melon")};
            case "shepherd" -> new BlockState[]{named(cloth[one] + "_wool"), named("loom"), named(cloth[other] + "_wool")};
            case "mason" -> new BlockState[]{named("stonecutter"), named("bricks"), named("polished_andesite")};
            case "cartographer" -> new BlockState[]{named("cartography_table"), named("bookshelf"), PLANK};
            case "fletcher" -> new BlockState[]{named("fletching_table"), PLANK, HAY};
            case "butcher" -> new BlockState[]{named("smoker"), PLANK, HAY};
            default -> new BlockState[]{BARREL, PLANK, named("cauldron")};
        };
        double front = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? 1 : -1;
        for (double u = -o.a() + 1.4; u <= o.a() - 1.4; u++) set(w, spot(o, u, 0.9 * front), f + 1, goods[r.nextInt(goods.length)]);
        int[] p = spot(o, 0, -0.7 * front);
        if (free(w, p, f + 1)) w.pile().live(p[0], f + 1, p[1], Folk.villager(r, from[r.nextInt(from.length)], work, false));
    }

    // What all of them build -----------------------------------------------------------------------

    /** The way its main road goes out. */
    protected abstract double road();
    /** What its walls are made of, by the place. */
    protected abstract BlockState wall(int px, int y, int pz);
    protected abstract BlockState paving(int px, int pz);
    protected abstract BlockState band();
    protected abstract BlockState crest();
    protected abstract Guards.Colors colors();
    /** Those who guard it. @param weights of the fighters, archers, captains and giants among them */
    protected abstract void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights);

    static double turned(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }
    /** How far a place has worn down: 0 to 1, in the round. */
    protected double wear(double px, double y, double pz) { return 0.65 * noise.even(px + 0.5 * y, pz - 0.35 * y, 7, 749) + 0.35 * noise.even(px - 0.4 * y, pz + 0.6 * y, 3, 750); }
    /** Sixteenths of a turn for something that faces a way. */
    protected static int facing(double a) { return (int) Math.round(Math.toDegrees(a - Math.PI / 2) / 22.5) & 15; }
    protected void drum(Work w, double cx, double cz, int foot, double wide, int high, double slope, double door, double from, double whole) {
        int reach = (int) wide + 4;
        double inner = wide - 2.4, turn = high / (slope * (inner - 1.2));
        for (int px = (int) cx - reach; px <= cx + reach; px++) for (int pz = (int) cz - reach; pz <= cz + reach; pz++) {
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), round = a - from;
            round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
            double lean = 1.8 * Math.exp(-0.0);
            double up0 = round < turn ? round * slope * (inner - 1.2) : 99;
            // Its outer side is the one that has given way.
            double broken = whole + 0.5 * wear(px, 0, pz) - 0.55 * Math.max(0, Math.cos(a - door - Math.PI)) * (1 - whole) * 2;
            int low = Math.min(dug(px, pz), foot) - 2;
            for (int y = low; y <= foot + high + 3; y++) {
                double up = y - foot, side = wide + lean * Math.exp(-Math.max(0, up) / 5) - 0.04 * up;
                if (q > side) continue;
                BlockState state = null;
                if (up <= 0) state = up == 0 && q < inner ? paving(px, pz) : wall(px, y, pz);
                else if (q > inner) {
                    boolean hatch = turned(a, door) * q < 1.6 && up < 4.2, slit = up > 5 && up < 8 && Math.abs(Math.IEEEremainder(a - door - 0.4, Math.PI / 3)) * q < 0.6;
                    if (hatch || slit) state = AIR;
                    else if (up <= high * Math.min(1, broken * 1.35) + (up > high ? -1 : 0) && up <= high) state = Math.abs(up - high + 3) < 0.6 && q > side - 1 ? band() : wall(px, y, pz);
                    else if (up > high && broken > 0.8 && q > side - 1.3 && (up < high + 2 || Math.floorMod((int) (a * wide / 1.7), 2) == 0) && up < high + 3.5) state = up > high + 1.5 ? crest() : wall(px, y, pz);
                } else {
                    boolean onStair = q > inner - 2.9;
                    if (onStair && up <= up0 && up > up0 - 2 && up0 < 99) state = wall(px, y, pz);
                    else if (up == high && !(onStair && up0 < 99 && up0 > high - 4.5)) state = Math.floorMod(px, 4) == 0 ? BEAM.setValue(BlockStateProperties.AXIS, Direction.Axis.Z) : PLANK;
                    else state = AIR;
                    // Boards rot where nobody has to walk.
                    if (up == high && !onStair && noise.even(px, pz, 3.5, 757) > 0.8 && q > 3) state = AIR;
                }
                if (state != null) w.pile().put(px, y, pz, state);
            }
        }
        int mx = (int) Math.floor(cx), mz = (int) Math.floor(cz);
        Guards.flag(w.pile(), mx, foot + high + 1, mz, 5, colors(), facing(door));
        int[] c = {(int) Math.floor(cx + 2 * Math.cos(door + 2)), (int) Math.floor(cz + 2 * Math.sin(door + 2))};
        keepers(w.pile(), c, foot + 1, 3 + w.r().nextInt(2), 2, new int[]{2, 2, 1, 0});
        double b = door + Math.PI;
        store(w.pile(), w.r(), (int) Math.floor(cx + 3 * Math.cos(b)), foot + 1, (int) Math.floor(cz + 3 * Math.sin(b)), Blocks.BARREL.defaultBlockState(), "barrel", "elysium_atlas:chests/court/store");
    }
    /** Patrols in the streets, far enough apart that one waking does not wake the next. */
    protected void patrols(RandomSource r, double from, double deep) {
        List<double[]> posted = new ArrayList<>();
        for (int tries = 0; tries < 400 && posted.size() < 6; tries++) {
            double[] p = at(r.nextDouble() * 2 * Math.PI, from + r.nextDouble() * deep);
            if (way(p[0], p[1]) > -0.8 || in(p[0], p[1]) < 20 || posted.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < 60)) continue;
            posted.add(p);
            int archers = r.nextInt(3);
            part("patrol", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])}; keepers(w.pile(), c, dug(c[0], c[1]) + 1, 3 + archers, 2, new int[]{3, 1 + archers, 0, 0}); });
        }
    }
    protected int[] spot(Lot o, double u, double v) { return new int[]{(int) Math.floor(o.x() + u * Math.cos(o.turn()) - v * Math.sin(o.turn())), (int) Math.floor(o.z() + u * Math.sin(o.turn()) + v * Math.cos(o.turn()))}; }
    protected boolean free(Work w, int[] p, int y) { BlockState here = w.pile().get(p[0], y, p[1]); return (here == null || here.isAir()) && (w.pile().solid(p[0], y - 1, p[1]) || dug(p[0], p[1]) == y - 1); }
    protected void set(Work w, int[] p, int y, BlockState state) { if (free(w, p, y)) w.pile().put(p[0], y, p[1], state); }

    // Ground -------------------------------------------------------------------------------------

    private double shape(double px, double pz) {
        double h = eased.applyAsDouble(px, pz), off = 7, floor = 0;
        for (Lot o : lotsBy((int) Math.floor(px), (int) Math.floor(pz))) { double d = o.outside(px, pz); if (d < off) { off = d; floor = o.floor; } }
        if (off < 7) { double k = Math.clamp((off - 1.5) / 5.5, 0, 1); h = floor * (1 - k) + h * k; }
        return dig(px, pz, heart.ground((int) Math.floor(px), (int) Math.floor(pz), h));
    }
    /** What else is done to the ground, once houses have their floors: ditches, say. */
    protected double dig(double px, double pz, double height) { return height; }
    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) >= WIDE) return natural;
        double in = in(cx, cz);
        // Before the wall the country's own ground comes back; the heart shapes its own, also beyond.
        double t = Math.clamp((in + 22) / 16, 0, 1);
        if (t <= 0 && Math.hypot(cx - x, cz - z) >= heart.wide) return natural;
        double made = shaped.applyAsDouble(px, pz);
        if (t < 1 && Math.hypot(cx - x, cz - z) < heart.wide) return Math.round(heart.ground(px, pz, natural) * (1 - t) + made * t);
        long here = Math.round(natural * (1 - t) + made * t);
        if (t < 1) return here;
        // One lone block higher or lower than all about it is only a rounding: it goes with the rest.
        long side = Math.round(shaped.applyAsDouble(px + 1, pz));
        return Math.abs(side - here) == 1 && side == Math.round(shaped.applyAsDouble(px - 1, pz)) && side == Math.round(shaped.applyAsDouble(px, pz + 1)) && side == Math.round(shaped.applyAsDouble(px, pz - 1)) ? side : here;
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

    /** What lies thrown out behind a building, or null. */
    protected String heap(Lot o) { return null; }
    @Override int sea(int px, int pz) { return flooded() == null ? Integer.MIN_VALUE : flooded().applyAsInt(px, pz); }
    @Override int[] approach() { double[] p = at(road(), rim(road()) + 9); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    @Override Map<String, int[]> landmarks() { Map<String, int[]> all = new java.util.LinkedHashMap<>(heart.landmarks()); all.putAll(marks); return all; }
    /** The heart's own, and what those who worked there threw out. */
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>(heart.buried());
        for (Lot o : lots) {
            String of = heap(o);
            if (of == null) continue;
            for (double d = o.b() + 2; d < o.b() + 5; d++) {
                double px = o.x() - d * Math.cos(o.door()), pz = o.z() - d * Math.sin(o.door());
                if (way(px, pz) < 1 || lotsBy((int) px, (int) pz).stream().anyMatch(q -> q.outside(px, pz) < 1)) continue;
                all.add(find(px, pz, "heap/" + of));
                break;
            }
        }
        return all;
    }
    @Override String plan() {
        Map<String, Integer> what = new java.util.TreeMap<>();
        for (Part p : parts) what.merge(p.what, 1, Integer::sum);
        double least = 1e9, most = 0;
        for (double d : rim) { least = Math.min(least, d); most = Math.max(most, d); }
        return "city wall " + (int) least + ".." + (int) most + " " + what + (marks.containsKey("market") ? " market at " + java.util.Arrays.toString(marks.get("market")) : "") + " | " + heart.plan();
    }
}
