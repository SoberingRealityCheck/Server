package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A walled village under a castle, left empty. An uneven ring of wall with small towers has two gates, one towards the
 * castle; the street between them bends through a market place with a stepped cross and a bell tower, and a lane runs
 * round inside the wall. Along both stand houses built on crucks: pairs of curved timbers that meet at the ridge, between
 * stepped stone gables, each with a round hearth end. How much of each still stands differs from house to house.
 */
final class WalledVillage extends Ruin {
    static final int WIDE = 116;
    private static final BlockState PATH = Blocks.DIRT_PATH.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState();

    /** A house: middle, floor, half length and half width, whether it lies along x, which end is round, eaves over the floor, and how whole it is, 0 to 1. */
    private record House(int x, int z, int floor, int length, int half, boolean alongX, int round, int eaves, double whole, int door) {}

    private final double size, turn;
    /** The two gates as directions from the middle. */
    private final double[] gates;
    private final double[][] street;
    private final double[] tower;
    private final List<House> houses = new ArrayList<>();
    private final int gateHigh, wallHigh, posts;

    /** @param toward the direction of the castle, in radians */
    WalledVillage(int x, int z, double toward, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x56494C4CL);
        size = 60 + 20 * r.nextDouble(); turn = r.nextDouble() * 2 * Math.PI;
        gates = new double[]{toward, toward + Math.PI + (r.nextDouble() - 0.5) * 1.8};
        wallHigh = 8 + r.nextInt(3); gateHigh = wallHigh + 6 + r.nextInt(4); posts = 7 + r.nextInt(4);
        // The street: gate, a bend, the market, a bend, gate.
        double[][] knots = new double[5][];
        for (int i = 0; i < 2; i++) {
            double a = gates[i], edge = rim(a);
            knots[i * 4] = new double[]{x + (edge + 14) * Math.cos(a), z + (edge + 14) * Math.sin(a)};
            double off = (r.nextBoolean() ? 1 : -1) * (6 + 7 * r.nextDouble());
            knots[i == 0 ? 1 : 3] = new double[]{x + edge * 0.55 * Math.cos(a) - off * Math.sin(a), z + edge * 0.55 * Math.sin(a) + off * Math.cos(a)};
        }
        knots[2] = new double[]{x, z};
        street = new double[65][];
        for (int i = 0; i < street.length; i++) {
            double t = i / 16.0;
            int k = Math.min(3, (int) t);
            t -= k;
            double[] a = knots[Math.max(0, k - 1)], b = knots[k], c = knots[k + 1], d = knots[Math.min(4, k + 2)];
            street[i] = new double[2];
            for (int n = 0; n < 2; n++) street[i][n] = 0.5 * (2 * b[n] + (c[n] - a[n]) * t + (2 * a[n] - 5 * b[n] + 4 * c[n] - d[n]) * t * t + (3 * b[n] - a[n] - 3 * c[n] + d[n]) * t * t * t);
        }
        double side = r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < 24 && way(x + 15 * Math.cos(side), z + 15 * Math.sin(side)) < 8.5; i++) side += 0.26;
        tower = new double[]{Math.floor(x + 15 * Math.cos(side)) + 0.5, Math.floor(z + 15 * Math.sin(side)) + 0.5, 4.6 + r.nextDouble(), 24 + r.nextInt(12)};
        settle(r);
    }

    /** Blocks from the middle to the wall, that way. */
    private double rim(double a) { return size * (1 + 0.1 * Math.sin(2 * a + turn) + 0.06 * Math.sin(3 * a + 2.3 * turn) + 0.03 * Math.sin(7 * a + turn)); }
    /** Blocks in from the wall's line; negative outside. */
    private double in(double px, double pz) { return rim(Math.atan2(pz - z, px - x)) - Math.hypot(px - x, pz - z); }

    /** Blocks from the middle of the street. */
    private double way(double px, double pz) {
        double best = 1e9;
        for (int i = 0; i + 1 < street.length; i++) {
            double[] a = street[i], b = street[i + 1];
            double dx = b[0] - a[0], dz = b[1] - a[1], t = Math.clamp(((px - a[0]) * dx + (pz - a[1]) * dz) / (dx * dx + dz * dz + 1e-9), 0, 1);
            best = Math.min(best, Math.hypot(px - a[0] - t * dx, pz - a[1] - t * dz));
        }
        return best;
    }

    /** Blocks from the lane that runs round inside the wall. */
    private double lane(double px, double pz) { return Math.abs(in(px, pz) - 0.42 * size); }

    /** Houses wherever they fit beside a street, with their long side or their gable to it. */
    private void settle(RandomSource r) {
        for (int tries = 0; tries < 1600 && houses.size() < 30; tries++) {
            double a = r.nextDouble() * 2 * Math.PI, d = Math.sqrt(r.nextDouble()) * size;
            int hx = (int) (x + d * Math.cos(a)), hz = (int) (z + d * Math.sin(a)), half = 4 + r.nextInt(3), length = half + 3 + r.nextInt(5);
            boolean alongX = r.nextBoolean();
            double nearest = Math.min(way(hx, hz) - 3, lane(hx, hz) - 2), reach = half + 6;
            if (nearest > reach + 3 || Math.hypot(hx - x, hz - z) < 14 + half || Math.hypot(hx - tower[0], hz - tower[1]) < length + 9) continue;
            boolean fits = true;
            for (int i = -1; i <= 1 && fits; i++) for (int j = -1; j <= 1 && fits; j++) {
                double px = hx + i * (alongX ? length + 1.0 : half + 1.0), pz = hz + j * (alongX ? half + 1.0 : length + 1.0);
                fits = way(px, pz) > 3.4 && lane(px, pz) > 2 && in(px, pz) > 7;
            }
            for (House h : houses) fits &= Math.abs(h.x - hx) > (h.alongX ? h.length : h.half) + (alongX ? length : half) + 3 || Math.abs(h.z - hz) > (h.alongX ? h.half : h.length) + (alongX ? half : length) + 3;
            if (!fits) continue;
            double whole = Math.clamp(0.15 + 0.9 * r.nextDouble() - 0.25 * gloom, 0, 1);
            // The door looks to whichever street is nearer.
            int door = alongX ? near(hx, hz + half + 3) < near(hx, hz - half - 3) ? 1 : -1 : near(hx + half + 3, hz) < near(hx - half - 3, hz) ? 1 : -1;
            houses.add(new House(hx, hz, (int) Math.round(eased(hx, hz)), length, half, alongX, r.nextBoolean() ? 1 : -1, 3 + r.nextInt(3), whole, door));
        }
    }

    private double near(double px, double pz) { return Math.min(way(px, pz), lane(px, pz)); }

    /** The ground within, smoother than the hill was. */
    private double eased(double px, double pz) {
        double sum = 0;
        for (int i = 0; i < 9; i++) sum += land.applyAsDouble(px + 9 * (i % 3 - 1), pz + 9 * (i / 3 - 1));
        double t = Math.clamp((Math.hypot(px - x, pz - z) - 12) / 14, 0, 1);
        return base * (1 - t) + sum / 9 * t;
    }

    private static double u(House h, double px, double pz) { return h.alongX ? px - h.x - 0.5 : pz - h.z - 0.5; }
    private static double w(House h, double px, double pz) { return h.alongX ? pz - h.z - 0.5 : px - h.x - 0.5; }
    /** Blocks outside a house's walls; negative within. */
    private static double outside(House h, double u, double w) {
        double end = u * h.round - (h.length - h.half);
        return end > 0 ? Math.hypot(end, w) - h.half : Math.max(Math.abs(w) - h.half, -u * h.round - h.length);
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz);
        if (in < -16) return natural;
        double t = Math.clamp((in + 16) / 14, 0, 1), h = natural * (1 - t) + eased(cx, cz) * t;
        double off = 6, floor = 0;
        for (House o : houses) { double d = outside(o, u(o, cx, cz), w(o, cx, cz)); if (d < off) { off = d; floor = o.floor; } }
        if (off < 6) { double k = Math.clamp((off - 1.5) / 4.5, 0, 1); h = floor * (1 - k) + h * k; }
        return Math.round(h);
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), mix = 0.6 * noise.even(px, pz, 5, 701) + 0.4 * noise.hash(px, pz, 702), d = Math.hypot(cx - x, cz - z);
        if (in < -14) return null;
        for (House h : houses) { double off = outside(h, u(h, cx, cz), w(h, cx, cz)); if (off < 0) return mix < 0.75 - 0.35 * decay.green() * (1 - h.whole) ? paving(px, pz) : null; }
        if (d < 12.5) return mix < 0.8 - 0.3 * decay.green() ? Math.floorMod((int) d, 4) == 0 ? stone.trim() : paving(px, pz) : null;
        double way = Math.min(way(cx, cz) - 2.6, in > 0 ? lane(cx, cz) - 1.5 : 9);
        if (way < 0) return mix < 0.4 ? paving(px, pz) : mix < 0.7 ? GRAVEL : mix < 0.82 ? PATH : null;
        return in > 0 && mix < 0.06 + 0.35 * gloom ? Blocks.COARSE_DIRT.defaultBlockState() : null;
    }

    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz);
        if (in < 0) return Math.clamp((-in - 8) / 14, 0, 1) * Math.clamp((way(cx, cz) - 5) / 7, 0, 1);
        if (in < 8 || Math.hypot(cx - x, cz - z) < 22 || way(cx, cz) < 6 || lane(cx, cz) < 4) return 0;
        for (House h : houses) if (outside(h, u(h, cx, cz), w(h, cx, cz)) < 4) return 0;
        return 0.5 * (1 - gloom);
    }

    @Override boolean covers(int px, int pz) { return in(px + 0.5, pz + 0.5) > -5; }
    @Override int summit() { return base + 75; }
    @Override String plan() {
        return "village gloom " + (int) (100 * gloom) + " size " + (int) size + " houses " + houses.size() + " gates " + (int) Math.toDegrees(gates[0]) + " " + (int) Math.toDegrees(gates[1]) + " tower " + (int) tower[0] + " " + (int) tower[1] + " high " + (int) tower[3];
    }
    @Override protected boolean black(int px, int y, int pz) { return gloom > 0.6 && noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 15, 704) > 1.5 - 0.85 * gloom; }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x574C4CL);
        Masonry pile = new Masonry(base);
        wall(pile);
        for (int i = 0; i < 2; i++) gate(pile, r, gates[i]);
        for (House h : houses) house(pile, r, h);
        belfry(pile);
        cross(pile);
        for (int i = 0; i < Math.min(3, houses.size()); i++) { House h = houses.get(r.nextInt(houses.size())); if (pile.get(h.x, h.floor + 1, h.z) == null) chest(pile, r, h.x, h.floor + 1, h.z, "store"); }
        if (gloom > 0.35) for (int i = 0; i < 1 + (int) (3 * gloom); i++) { double[] p = street[10 + r.nextInt(44)]; int qx = (int) p[0], qz = (int) p[1]; if (Math.hypot(qx - x, qz - z) > 8) dead(pile, r, qx, dug(qx, qz) + 1, qz, "zombie"); }
        ivy(pile, r);
        return pile.finish(this::dug);
    }

    @Override int[] approach() { return new int[]{(int) street[0][0], (int) street[0][1]}; }
    @Override java.util.Map<String, int[]> landmarks() {
        var marks = new java.util.LinkedHashMap<String, int[]>();
        int fx = (int) street[64][0], fz = (int) street[64][1], tx = (int) Math.floor(tower[0]), tz = (int) Math.floor(tower[1]);
        marks.put("market", new int[]{x + 9, dug(x + 9, z) + 1, z});
        marks.put("far gate", new int[]{fx, dug(fx, fz) + 1, fz});
        marks.put("tower", new int[]{tx, (int) Math.round(eased(tower[0], tower[1])) + 1, tz});
        if (noise.hash(7, 0, 715) >= 0.4) marks.put("belfry", new int[]{tx, (int) Math.round(eased(tower[0], tower[1])) + (int) tower[3] - 8, tz});
        for (int i = 0; i < 3 && i < houses.size(); i++) marks.put("house " + i, new int[]{houses.get(i).x, houses.get(i).floor + 1, houses.get(i).z});
        return marks;
    }

    private double toGate(double a) {
        double best = 9;
        for (double g : gates) best = Math.min(best, Math.abs(Math.atan2(Math.sin(a - g), Math.cos(a - g))));
        return best;
    }

    /** The ring of wall with a walk, a parapet, and round towers that stand out from it; fallen in stretches. */
    private void wall(Masonry pile) {
        int n = (int) (size * 1.2) + 10;
        for (int px = x - n; px <= x + n; px++) for (int pz = z - n; pz <= z + n; pz++) {
            double in = in(px + 0.5, pz + 0.5);
            if (in < -8 || in > 6) continue;
            double a = Math.atan2(pz + 0.5 - z, px + 0.5 - x), arc = a * size, post = (a - turn) / (2 * Math.PI) * posts, off = (post - Math.round(post)) * 2 * Math.PI / posts * size;
            boolean open = toGate(a) * size < 9;
            double round = Math.hypot(off, in + 1);
            int number = Math.floorMod((int) Math.round(post), posts), foot = (int) Math.round(eased(px, pz)), high = wallHigh, up = wallHigh + 4 + (int) (6 * noise.hash(number, 0, 705));
            double stands = wallHigh * (0.45 + 1.5 * noise.even(px, pz, 24, 706)) + 2 * noise.at(px, pz, 3, 707), tall = up * (0.35 + 1.1 * noise.hash(number, 1, 706)) + 2 * noise.at(px, pz, 3, 708);
            boolean drum = round < 5.6 && !open;
            for (int y = Math.min(dug(px, pz), foot) - 3; y <= foot + up + 3; y++) {
                int k = y - foot;
                BlockState state = null;
                if (Math.abs(in) < 1.7 + Math.clamp((3 - k) * 0.5, 0, 1) && k <= high && !open && k <= stands) {
                    state = k == high || k == high - 3 && in < 0 ? trim(px, y, pz) : wall(px, y, pz, 1);
                    // Arches on the inner side carry the walk.
                    double bay = Math.abs(Math.floorMod((int) Math.floor(arc), 8) - 3.5);
                    if (in > 0.2 && k > 0 && bay < 3 && k < high - 2 - bay * bay * 0.35) state = AIR;
                } else if (in < -0.6 && in > -1.9 && k > high && k <= high + 2 && !open && k <= stands && (k == high + 1 || Math.floorMod((int) Math.floor(arc), 4) < 2)) state = wall(px, y, pz, 1);
                if (drum && k <= tall) {
                    if (k <= up && round < 4.4 + (k > up - 2 ? 0.8 : Math.clamp((3 - k) * 0.4, 0, 1.2))) {
                        state = k == up || k == up - 3 ? trim(px, y, pz) : wall(px, y, pz, 2);
                        if (round < 2.7 && k > 0 && k < up) state = AIR;
                        else if (k > 0 && k < 4 && in > 1 && Math.abs(off) < 1.1) state = AIR;
                        else if (k > 4 && k < 8 && in < -2 && Math.abs(off) < 0.6) state = AIR;
                    } else if (k > up && round > 3.8 && round < 5.2 && (k == up + 1 || Math.floorMod((int) (Math.atan2(in + 1, off) * 4), 3) < 2)) state = wall(px, y, pz, 2);
                }
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** A gate: a tall pointed arch through a tower whose corners are rounded off, with a stepped gable either way. */
    private void gate(Masonry pile, RandomSource r, double a) {
        double c = Math.cos(a), s = Math.sin(a), gx = x + rim(a) * c, gz = z + rim(a) * s;
        int foot = (int) Math.round(eased(gx, gz));
        double stands = gateHigh + (r.nextInt(3) == 0 ? -4 : 20);
        for (int px = (int) gx - 14; px <= gx + 14; px++) for (int pz = (int) gz - 14; pz <= gz + 14; pz++) {
            double dx = px + 0.5 - gx, dz = pz + 0.5 - gz, u = dx * c + dz * s, w = -dx * s + dz * c, aw = Math.abs(w), body = Math.pow(Math.pow(Math.abs(u) / 4.6, 4) + Math.pow(aw / 8.2, 4), 0.25);
            if (aw < 2.6 && Math.abs(u) < 11) for (int k = 1; k <= 5; k++) pile.put(px, dug(px, pz) + k, pz, AIR);
            double post = Math.hypot(Math.abs(u) - 3.4, aw - 6.6);
            for (int y = Math.min(dug(px, pz), foot) - 3; y <= foot + gateHigh + 12; y++) {
                int k = y - foot;
                if (k > stands + 2 * noise.at(px, pz, 3, 709)) break;
                double gable = gateHigh + Math.floor((7.5 - aw) / 1.5) * 1.6;
                boolean block = body < 1 && (k <= gateHigh || Math.abs(u) > 2.6 && k <= gable), turret = post < 2.3 + (k > gateHigh - 1 ? 0.6 : 0) && k <= gateHigh + 5;
                if (!block && !turret) { if (post < 2.8 * (1 - (k - gateHigh - 5) / 7.0) && k > gateHigh + 5) pile.put(px, y, pz, wall(px, y, pz, 3)); continue; }
                double half = Math.abs(u) > 3.6 ? 3.6 : 2.8, arch = 3.5 + (aw < half ? 4.5 * Math.pow(1 - aw / half, 0.55) : -99);
                BlockState state = k == wallHigh || k == gateHigh ? trim(px, y, pz) : wall(px, y, pz, 3);
                if (k > 0 && k < arch) state = AIR;
                else if (k > 0 && aw < half + 1 && k < 3.5 + 5.5 * Math.pow(1 - aw / (half + 1), 0.55)) state = trim(px, y, pz);
                else if (block && !turret && k > 9 && k < gateHigh && Math.abs(u) < 3 && aw < 5) state = AIR;
                else if (k > 10 && k < gateHigh - 1 && aw < 1) state = AIR;
                pile.put(px, y, pz, state);
            }
        }
    }

    private void house(Masonry pile, RandomSource r, House h) {
        BlockState[] wood = decay.dust() > 0.45 ? new BlockState[]{Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), Blocks.SPRUCE_PLANKS.defaultBlockState()} : new BlockState[]{Blocks.DARK_OAK_LOG.defaultBlockState(), Blocks.DARK_OAK_PLANKS.defaultBlockState()};
        BlockState infill = decay.dust() > 0.45 ? Blocks.PACKED_MUD.defaultBlockState() : Blocks.CALCITE.defaultBlockState();
        int frame = 3 + r.nextInt(2), ridge = h.eaves + (int) (h.half * 1.5) + 1;
        long own = r.nextLong();
        boolean burnt = r.nextDouble() < 0.15 + 0.4 * gloom;
        for (int i = -h.length - 1; i <= h.length + 1; i++) for (int j = -h.half - 2; j <= h.half + 2; j++) {
            int px = h.alongX ? h.x + i : h.x + j, pz = h.alongX ? h.z + j : h.z + i;
            double off = outside(h, i, j), end = i * h.round - (h.length - h.half), across = end > 0 ? Math.hypot(end, j) : Math.abs(j);
            double stands = ridge * (h.whole * 1.5 - 0.15 + 0.75 * (noise.even(px, pz, 8, 710) - 0.35)) + noise.at(px, pz, 2, 711);
            boolean gable = i * h.round <= -h.length + 1 && i * h.round >= -h.length, cruck = Math.floorMod(i + h.length, frame) == 0 && end <= 0;
            int ground = Math.min(dug(px, pz), h.floor);
            double slope = h.eaves + (h.half + 0.5 - across) * 1.5;
            for (int k = ground - h.floor - 2; k <= ridge + 3; k++) {
                int y = h.floor + k;
                BlockState state = null;
                if (off <= 0 && off > -1.01 && !gable) {
                    if (k <= h.eaves) {
                        // Stone below, timber and plaster above.
                        boolean stoneTo = k <= 2 || end > 0, stud = Math.floorMod(i + h.length, 2) == 0;
                        state = stoneTo ? wall(px, y, pz, 4) : cruck || k == h.eaves ? wood[0] : stud && k == 3 ? wood[1] : infill;
                        if (k >= 2 && k <= 3 && !cruck && end <= 0 && Math.floorMod(i + h.length, frame) == frame / 2) state = AIR;
                    }
                } else if (gable && Math.abs(j) <= h.half + 1) {
                    // Gables climb in steps past the roof.
                    double top = h.eaves + 2 + Math.floor((h.half + 1 - Math.abs(j)) / 1.5) * 2.2;
                    if (k <= top) state = k > top - 1 ? trim(px, y, pz) : wall(px, y, pz, 4);
                    if (k > h.eaves && k < h.eaves + 3 && Math.abs(j) < 1) state = AIR;
                }
                // The crucks curve from the walls' feet to the ridge, and stand longest.
                if (cruck && !gable && off <= -1 && k > 0) {
                    double t = k / (double) (ridge - 0.5), curve = (h.half - 0.8) * Math.pow(Math.max(0, 1 - Math.pow(t, 2.1)), 0.75);
                    if (t <= 1 && Math.abs(Math.abs(j) - curve) < 0.95 && (h.whole > 0.25 || noise.hash(own + i, j > 0 ? 1 : 0, 712) < 0.6 || k < ridge / 2)) { pile.put(px, y, pz, burnt ? Blocks.POLISHED_BASALT.defaultBlockState() : wood[0]); continue; }
                }
                if (off <= 1 && !gable && k >= h.eaves && Math.abs(k - slope) < 0.8 && k <= ridge && noise.even(px, pz, 6, 713) < h.whole * 1.1 - 0.25) { pile.put(px, y, pz, burnt && noise.hash(px, pz, 714) < 0.5 ? Blocks.BLACKSTONE.defaultBlockState() : wood[1]); continue; }
                if (state != null && (k <= stands || k <= 0)) pile.put(px, y, pz, state);
            }
        }
        // The door, on the street's side, and the hearth in the round end with its chimney.
        for (int j = h.half - 1; j <= h.half + 1; j++) for (int i = 0; i <= 1; i++) for (int k = 1; k <= 3; k++) {
            int px = h.alongX ? h.x + i : h.x + j * h.door, pz = h.alongX ? h.z + j * h.door : h.z + i;
            if (pile.get(px, h.floor + k, pz) != null && j <= h.half) pile.put(px, h.floor + k, pz, AIR);
        }
        int e = h.round * h.length, chimney = ridge + 3 - (h.whole < 0.4 ? r.nextInt(ridge) : 0);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (int k = -2; k <= chimney - Math.abs(i) - Math.abs(j); k++) {
            int px = h.alongX ? h.x + e + i : h.x + j, pz = h.alongX ? h.z + j : h.z + e + i;
            boolean flue = i == -h.round && j == 0 && k > 0 && k < 3;
            pile.put(px, h.floor + k, pz, flue ? AIR : k == chimney - 1 ? trim(px, h.floor + k, pz) : wall(px, h.floor + k, pz, 5));
        }
        if (r.nextInt(3) == 0) { int i = -h.round * (h.length - 3), px = h.alongX ? h.x + i : h.x + h.half - 2, pz = h.alongX ? h.z + h.half - 2 : h.z + i; pile.put(px, h.floor + 1, pz, Blocks.BARREL.defaultBlockState()); }
    }

    /** The bell tower on the market: round, banded, open arches at the top and a cone, the bell still hanging in some. */
    private void belfry(Masonry pile) {
        double radius = tower[2];
        int high = (int) tower[3], foot = (int) Math.round(eased(tower[0], tower[1])), n = (int) radius + 4;
        double lost = noise.hash(7, 0, 715) < 0.4 ? high * (0.5 + 0.35 * noise.hash(8, 0, 715)) : 1e9;
        double door = Math.atan2(z - tower[1], x - tower[0]), turnUp = 8;
        for (int px = (int) tower[0] - n; px <= tower[0] + n; px++) for (int pz = (int) tower[1] - n; pz <= tower[1] + n; pz++) {
            double dx = px + 0.5 - tower[0], dz = pz + 0.5 - tower[1], d = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            for (int y = Math.min(dug(px, pz), foot) - 3; y <= foot + high + 13; y++) {
                int k = y - foot;
                if (k > lost + 0.8 * dx + 2 * noise.at(px, pz, 3, 716)) break;
                boolean course = k == high - 9 || k == high || k > 0 && k < high - 9 && k % 7 == 0;
                BlockState state = null;
                if (k <= high && d < radius + (course ? 0.8 : Math.clamp((4 - k) * 0.4, 0, 1.4))) {
                    state = course ? trim(px, y, pz) : wall(px, y, pz, 6);
                    double side = Math.abs(Math.sin((a - door) * 2)) * d / 2;
                    if (k > high - 8 && k < high - 1 && side < 1.5 && k < high - 3 + 2 * (1 - side)) state = AIR;
                    if (d < radius - 1.5 && k > 0 && k < high && k != high - 9) state = AIR;
                    // A stair of single blocks winds up inside.
                    if (d < radius - 1.5 && d > radius - 3.5 && k > 0 && k <= high - 9) {
                        double rise = Math.floorMod((long) ((a - door - 0.7) * 1000), 6283L) / 6283.0 * turnUp, whole = turnUp, from = Math.floor(rise + 1 + Math.floor((k - rise - 1 + 0.999) / whole) * whole);
                        if (k == from) state = trim(px, y, pz); else if (k == high - 9 && k - from < 4) state = AIR;
                    }
                    double front = Math.abs(Math.atan2(Math.sin(a - door), Math.cos(a - door))) * d;
                    if (d > radius - 2 && front < 1.3 && k > 0 && k < 5 - front) state = AIR;
                } else if (k > high && d < (radius + 1.2) * (1 - (k - high) / 12.0)) state = noise.hash(px, pz, 717) < 0.2 ? Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState();
                if (state != null) pile.put(px, y, pz, state);
            }
        }
        if (lost > high && gloom < 0.7) pile.put((int) Math.floor(tower[0]), foot + high - 1, (int) Math.floor(tower[1]), Blocks.BELL.defaultBlockState().setValue(net.minecraft.world.level.block.BellBlock.ATTACHMENT, net.minecraft.world.level.block.state.properties.BellAttachType.CEILING));
    }

    /** The market cross: rings of steps, eight little arches about a pillar, and a spike with gold at its foot. */
    private void cross(Masonry pile) {
        int foot = base, high = 11 + (int) (5 * noise.hash(9, 0, 715));
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            double d = Math.hypot(dx, dz), a = Math.atan2(dz, dx), slot = a / (Math.PI / 4), off = Math.abs(slot - Math.round(slot)) * Math.PI / 4 * d;
            for (int k = 0; k <= high; k++) {
                BlockState state = null;
                if (k <= 2 && d < 6.2 - 1.1 * k) state = d > 5.1 - 1.1 * k ? stone.trim() : paving(x + dx, z + dz);
                else if (k > 2 && k <= 7 && d > 2.4 && d < 3.7 && (off < 0.7 || k > 5)) state = k == 7 || k == 3 ? stone.trim() : wall(x + dx, foot + k, z + dz, 7);
                else if (k > 7 && d < 3.9 - (k - 7) * 0.85) state = wall(x + dx, foot + k, z + dz, 7);
                if (dx == 0 && dz == 0 && k > 2) state = k == 3 ? Blocks.GILDED_BLACKSTONE.defaultBlockState() : stone.trim();
                if (state != null) pile.put(x + dx, foot + k, z + dz, state);
            }
        }
    }
}
