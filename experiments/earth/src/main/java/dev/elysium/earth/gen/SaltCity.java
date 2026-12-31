package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The city about {@link Gatsaga}: the dead had the middle of it and the living its edges. One straight avenue runs from the gate through
 * the ribs and out behind them, with the tombs of the great houses to either side. Beyond lie the salt pans, some still wet, with their
 * heaps; at both ends the few fields; and along the wall two streets of long low houses, felt over ribs of salt, like wagons that
 * have been set down.
 *
 * <p>The wall is of salt too, banked smooth, and holds itself up with ribs of its own. Rain has gnawed holes in it.
 */
final class SaltCity extends City {
    private static final BlockState SALT = named("calcite"), STONE = named("polished_diorite"), ROUGH = named("diorite"), FELT = named("white_wool"), GREY = named("light_gray_wool"), RED = named("red_wool"), POWDER = named("white_concrete_powder"),
            GRAVEL = Blocks.GRAVEL.defaultBlockState(), LID = named("smooth_quartz_slab"), HAY = Blocks.HAY_BLOCK.defaultBlockState();
    private static final String[] CROPS = {"wheat", "beetroots", "wheat", "potatoes"};

    /** One pan. @param level the height of its salt, or of the water on it */
    private record Pan(double u, double v, double r, double phase, int level, boolean wet) {
        /** Blocks in from its edge. */
        double in(double pu, double pv) {
            double du = pu - u, dv = pv - v, q = Math.hypot(du, dv);
            if (q > r + 14) return -14;
            double a = Math.atan2(dv, du);
            return r * (1 + 0.08 * Math.sin(5 * a + phase) + 0.05 * Math.sin(3 * a - phase)) - q;
        }
    }

    private final Gatsaga tombs;
    private final double way;
    private final List<Pan> pans = new ArrayList<>();
    private final List<double[]> posts = new ArrayList<>();

    SaltCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, seed, gloom, noise, decay, land);
        RandomSource r = RandomSource.create(seed ^ 0x53414C5443495459L);
        way = level(r);
        tombs = new Gatsaga(x, z, seed, gloom, noise, decay, eased(), way, mounts);
        heart = tombs;
        kingdom = Gatsaga.WHOSE;
        stone = tombs.stone;
        double a0 = 300 + 16 * r.nextDouble(), b0 = 196 + 12 * r.nextDouble();
        reachOut(130, a -> Math.pow(Math.pow(Math.abs(Math.cos(a - way)) / a0, 2.6) + Math.pow(Math.abs(Math.sin(a - way)) / b0, 2.6), -1 / 2.6));
        streets();
        flood(r);
        walls(r);
        plots(r);
        fields();
    }

    /** The way the ground lies most even, for a straight avenue. */
    private double level(RandomSource r) {
        double kindest = 1e9, best = 0;
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12, h = 2 * r.nextDouble(), first = eased().applyAsDouble(x, z);
            for (double u = -300; u <= 330; u += 30) for (double v = -120; v <= 120; v += 60) h += Math.abs(eased().applyAsDouble(x + u * Math.cos(a) - v * Math.sin(a), z + u * Math.sin(a) + v * Math.cos(a)) - first) / 50;
            if (h < kindest) { kindest = h; best = a; }
        }
        return best;
    }

    // The plan ----------------------------------------------------------------------------------

    private double u(double px, double pz) { return tombs.u(px, pz); }
    private double v(double px, double pz) { return tombs.v(px, pz); }
    /** A place so many blocks in from the wall, seen from the middle. */
    private double[] inside(double a, double off) { double r = rim(a), lean = (rim(a + 0.05) - rim(a - 0.05)) / 0.1 / r; return at(a, r - off * Math.sqrt(1 + lean * lean)); }

    private void streets() {
        double out = rim(way) + 15, back = rim(way + Math.PI) - 26;
        street(3.2, tombs.at(Gatsaga.REACH - 4, 0), tombs.at(out, 0));
        street(3.2, tombs.at(4 - Gatsaga.REACH, 0), tombs.at(-back, 0));
        for (int s = -1; s <= 1; s += 2) {
            for (double u = -190; u < 186; u += 6) {
                double[] p = tombs.at(u, s * (26 + 1.5 * Math.sin(u / 23))), q = tombs.at(u + 6, s * (26 + 1.5 * Math.sin((u + 6) / 23)));
                if (in(p[0], p[1]) > 24 && in(q[0], q[1]) > 24 && Math.abs(u + 3) > Gatsaga.REACH + 8) street(1.3, p, q);
            }
            // The living have the edges.
            for (double off : new double[]{30, 58}) for (int k = -90; k < 90; k++) {
                double a = way + s * Math.PI / 2 + k * Math.PI / 180, b = a + Math.PI / 180;
                double[] p = inside(a, off), q = inside(b, off);
                if (Math.abs(v(p[0], p[1])) > 121 && Math.abs(v(q[0], q[1])) > 121 || off < 40 && Math.abs(v(p[0], p[1])) > 34 && Math.abs(u(p[0], p[1])) > 196) street(1.5, p, q);
            }
            for (double u : new double[]{-206, -74, 74, 206}) {
                List<double[]> line = new ArrayList<>();
                for (double v = 26; v < 220; v += 6) { double[] p = tombs.at(u + 4 * Math.sin(v / 19 + u), s * v); if (in(p[0], p[1]) < 28) break; line.add(p); }
                if (Math.abs(u) > 200) line.addFirst(tombs.at(u, 0));
                if (line.size() > 1) street(1.4, line.toArray(double[][]::new));
            }
        }
    }

    /** Lays the pans out between the streets, each as level as the ground lets it be. */
    private void flood(RandomSource r) {
        for (int s = -1; s <= 1; s += 2) for (int row = 0; row < 2; row++) for (int k = -5; k <= 5; k++) {
            double u = k == 0 ? 0 : Math.signum(k) * (row == 1 ? 43.0 * Math.abs(k) + (Math.abs(k) > 1 ? 11 : -1) : 11 + 43.0 * Math.abs(k)), wide = 17 + 3.4 * r.nextDouble(), pu = u + 3 * (r.nextDouble() - 0.5), pv = s * (51 + 46 * row + 3 * (r.nextDouble() - 0.5)), phase = 6 * r.nextDouble();
            if (Math.abs(pu) > 188 || Math.hypot(pu, pv) < wide + Gatsaga.REACH + 6) continue;
            double low = 1e9, high = -1e9;
            boolean clear = true;
            for (int n = 0; n < 24; n++) for (double d = 0.5; d < 1.3; d += 0.3) {
                double a = n * Math.PI / 12;
                double[] p = tombs.at(pu + d * wide * Math.cos(a), pv + d * wide * Math.sin(a));
                double h = eased().applyAsDouble(p[0], p[1]);
                low = Math.min(low, h); high = Math.max(high, h);
                clear &= in(p[0], p[1]) > 14 && (d > 1.1 || way(p[0], p[1]) > 1);
            }
            if (!clear || high - low > 6 || pans.stream().anyMatch(o -> Math.hypot(o.u - pu, o.v - pv) < o.r + wide + 7)) continue;
            pans.add(new Pan(pu, pv, wide, phase, (int) Math.floor(low), r.nextInt(5) < 2));
        }
        for (Pan p : pans) {
            double[] m = tombs.at(p.u, p.v);
            if (p.wet) part("wet pan", m[0], m[1], p.r + 5, p.level + 4, w -> brine(w, p));
            else part("salt pan", m[0], m[1], p.r + 2, p.level + 9, w -> heaps(w, p));
        }
    }
    private Pan pan(double px, double pz, double[] in) {
        double u = u(px, pz), v = v(px, pz);
        Pan best = null;
        in[0] = -13;
        for (Pan p : pans) if (Math.abs(p.u - u) < 36 && Math.abs(p.v - v) < 36) { double d = p.in(u, v); if (d > in[0]) { in[0] = d; best = p; } }
        return best;
    }
    @Override protected double dig(double px, double pz, double height) {
        // A fort's door opens on level ground.
        for (double[] o : posts) { double q = Math.hypot(px - o[0], pz - o[1]) - o[2]; if (q < 12) { double t = Math.clamp((q - 4) / 8, 0, 1); height = o[3] * (1 - t) + height * t; } }
        double[] in = {0};
        Pan p = pan(px, pz, in);
        if (p == null || in[0] < -7) return height;
        if (in[0] > 0) return p.level - (p.wet ? in[0] > 3 ? 2 : 1 : 0);
        // A low ridge holds the brine; behind it the ground comes back.
        double ridge = in[0] > -2.6 && in[0] < -0.9 && noise.even(px, pz, 5, 870) < 0.72 ? 1 : 0, easy = Math.max(p.level + 0.51, Math.min(height, p.level + 0.51 - 0.75 * in[0]));
        return Math.round(easy) + ridge;
    }
    private void brine(Work w, Pan p) {
        double[] m = tombs.at(p.u, p.v);
        int n = (int) p.r + 4;
        for (int px = (int) m[0] - n; px <= m[0] + n; px++) for (int pz = (int) m[1] - n; pz <= m[1] + n; pz++)
            if (p.in(u(px + 0.5, pz + 0.5), v(px + 0.5, pz + 0.5)) > 0) for (int y = dug(px, pz) + 1; y <= p.level; y++) w.pile().put(px, y, pz, WATER);
    }
    /** Salt raked up to dry, and left. */
    private void heaps(Work w, Pan p) {
        RandomSource r = w.r();
        for (int n = 2 + r.nextInt(4); n > 0; n--) {
            double a = r.nextDouble() * 2 * Math.PI, d = (p.r - 7) * Math.sqrt(r.nextDouble()), wide = 2.2 + 2.6 * r.nextDouble();
            double[] m = tombs.at(p.u + d * Math.cos(a), p.v + d * Math.sin(a));
            int k = (int) wide + 1;
            for (int px = (int) m[0] - k; px <= m[0] + k; px++) for (int pz = (int) m[1] - k; pz <= m[1] + k; pz++) {
                double up = 1.25 * (wide - Math.hypot(px + 0.5 - m[0], pz + 0.5 - m[1])) + 0.8 * (noise.even(px, pz, 3, 871) - 0.5);
                for (int y = 1; y <= up; y++) w.pile().put(px, p.level + y, pz, noise.hash(px + 5L * y, pz, 872) < 0.7 ? POWDER : SALT);
            }
        }
    }

    @Override protected boolean open(double px, double pz) {
        double[] in = {0};
        pan(px, pz, in);
        return in[0] < -3 && Math.hypot(px - x, pz - z) > Gatsaga.REACH + 6;
    }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        double corner = 0.62 + 0.14 * r.nextDouble();
        for (double off : new double[]{Math.PI, corner, -corner, Math.PI - corner, Math.PI + corner}) {
            double a = way + off, wide = 9 + 1.6 * r.nextDouble(), whole = 0.35 + 0.6 * r.nextDouble();
            double[] p = at(a, rim(a));
            int foot = floor(p[0], p[1]), high = 12 + r.nextInt(5);
            posts.add(new double[]{p[0], p[1], wide, foot});
            part("fort", p[0], p[1], wide + 7, foot + high + 17, w -> {
                drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole);
                // A crown of small ribs, those on the side that gave way gone.
                for (int k = 0; k < 9; k++) { double b = a + (k + 0.5) * 2 * Math.PI / 9; if (turned(b, a) > 0.5 + 0.5 * (1 - whole) || whole > 0.8) Gatsaga.rib(w.pile(), noise, p[0], foot + high - 1, p[1], b, wide + 0.4, 14, 0.45 + 0.5 * w.r().nextDouble() * whole, 1.5, 0.6, w.r()); }
            });
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double d = rim(way);
        double[] g = at(way, d), in = at(way, d - 8);
        part("gate", g[0], g[1], 21, floor(g[0], g[1]) + 32, w -> gate(w, d));
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 9, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 19, w -> bank(w, a, span));
        }
    }

    /** A length of the wall: thick at the foot, bowed in at the top, melted by the rain; and the two ribs that hold it from outside. */
    private void bank(Work w, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -4.5; off <= 6; off += 0.5) {
            double[] p = at(from + span * t, rim(from + span * t) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = Math.atan2(cz - z - 0.5, cx - x - 0.5);
            if (way(cx, cz) < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            double[] line = at(here, rim(here));
            int foot = dug(px, pz), level = (int) Math.round(eased().applyAsDouble(line[0], line[1]));
            double left = noise.even(cx, cz, 30, 873), top = left < 0.34 ? 1.5 + 14 * left : 9.5 + 3 * (left - 0.34);
            top += 2.2 * (noise.even(cx, cz, 7, 874) - 0.5);
            for (int y = Math.min(foot, level) - 2; y <= level + top; y++) {
                double up = Math.max(0, y - level), middle = 0.028 * up * up, wide = 1.2 + 1.9 * Math.exp(-up / 3) + 0.4 * (noise.even(px + 0.6 * y, pz - 0.6 * y, 5, 875) - 0.5);
                if (Math.abs(in - middle) > wide) continue;
                if (up > 2 && up < top - 1.5 && 0.7 * noise.even(px + 0.8 * y, pz - 0.8 * y, 7, 876) + 0.3 * noise.even(px - y, pz + y, 3, 877) > 0.7) continue;
                w.pile().put(px, y, pz, up == 6 && noise.hash(px, pz, 878) < 0.8 ? STONE : wall(px, y, pz));
            }
        }
        for (double t = 0.25; t < 1; t += 0.5) {
            double a = from + span * t, r0 = rim(a), lean = Math.atan((rim(a + 0.05) - rim(a - 0.05)) / 0.1 / r0), out = a - lean;
            double[] p = at(a, r0), m = {p[0] - 6 * Math.cos(out), p[1] - 6 * Math.sin(out)};
            if (way(p[0], p[1]) < 5 || posts.stream().anyMatch(o -> Math.hypot(p[0] - o[0], p[1] - o[1]) < o[2] + 3)) continue;
            Gatsaga.rib(w.pile(), noise, m[0], floor(p[0], p[1]), m[1], out, 10.4, 14.5, w.r().nextInt(3) == 0 ? 0.25 + 0.3 * w.r().nextDouble() : 0.75 + 0.27 * w.r().nextDouble(), 1.7, 0.75, w.r());
        }
    }

    /** Two pairs of ribs over the road that lean to each other and do not meet. */
    private void gate(Work w, double d) {
        double[] m = tombs.at(d, 0);
        int foot = floor(m[0], m[1]);
        for (int row = -1; row <= 1; row += 2) for (int s = -1; s <= 1; s += 2) {
            double[] c = tombs.at(d + 3.4 * row, 0);
            Gatsaga.rib(w.pile(), noise, c[0], foot, c[1], way + s * Math.PI / 2, 11, row > 0 ? 25 : 20, row == s ? 0.6 + 0.2 * w.r().nextDouble() : 0.98, 2.3, 0.78, w.r());
        }
        for (int s = -1; s <= 1; s += 2) {
            double[] p = tombs.at(d - 9, s * 5.4);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 4, colors(), facing(way));
        }
        double[] p = tombs.at(d - 16, 0);
        int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), c, dug(c[0], c[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 1, 1, 0});
    }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        // The dead first.
        for (int s = -1; s <= 1; s += 2) for (int e = -1; e <= 1; e += 2) for (double u = Gatsaga.REACH + 16; u < 196; u += 19 + 4 * r.nextDouble()) {
            double a = 6 + 1.4 * r.nextDouble(), b = 5 + 0.9 * r.nextDouble();
            double[] p = tombs.at(e * u, s * (6 + b));
            settle(new Lot("tomb", p[0], p[1], floor(p[0], p[1]), a, b, way, way - s * Math.PI / 2, 0.25 + r.nextDouble()), 2, 16);
        }
        // Those who saw to them, at the two ends.
        String[] ends = {"embalmers", "salt mint"};
        for (int e = 0; e < 2; e++) for (int n = 0, all = 0; n < 200 && all < (e == 0 ? 2 : 1); n++) {
            int s = r.nextBoolean() ? 1 : -1;
            double a = 10 + 2 * r.nextDouble(), b = 6.6;
            double[] p = tombs.at((e == 0 ? -1 : 1) * (212 + 60 * r.nextDouble()), s * (a + 5 + 2 * r.nextDouble()));
            if (settle(new Lot(ends[e], p[0], p[1], floor(p[0], p[1]), a, b, way - s * Math.PI / 2, way - s * Math.PI / 2, 0.6 + 0.4 * r.nextDouble()), 3, 12)) all++;
        }
        String[] works = {"boiling house", "fold", "felt house", "granary", "boiling house", "inn", "fold", "granary", "felt house", "fold", "wagon shed", "inn"};
        for (String of : works) for (int n = 0; n < 160; n++) {
            boolean fold = of.equals("fold");
            if (beside(r, of, fold ? 8 : 8.5 + 1.5 * r.nextDouble(), fold ? 8 : 5.4 + 0.6 * r.nextDouble(), 0.5 + 0.5 * r.nextDouble())) break;
        }
        for (int n = 0; n < 1800; n++) beside(r, "home", 5.2 + 2 * r.nextDouble(), 3.7 + 0.9 * r.nextDouble(), 0.15 + r.nextDouble());
        for (Lot o : lots) {
            part(o.of(), o.x(), o.z(), o.reach() + 4, o.floor() + 14, w -> { switch (o.of()) { case "tomb" -> mound(w, o); case "fold" -> fold(w, o); default -> house(w, o); } });
            double out = o.of().equals("tomb") ? o.b() : o.a();
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x() + (out + 1.5) * Math.cos(o.door())), o.floor() + 1, (int) Math.floor(o.z() + (out + 1.5) * Math.sin(o.door()))});
        }
        lots.stream().filter(o -> o.of().equals("home")).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 90, 200);
    }

    /** Takes a plot by one of the edge streets, its end to the street. */
    private boolean beside(RandomSource r, String of, double a, double b, double whole) {
        double t = r.nextDouble() * 2 * Math.PI, off = r.nextInt(5) < 2 ? 30 : 58;
        int out = r.nextBoolean() ? 1 : -1;
        double[] p = inside(t, off - out * (a + 2.6 + 1.4 * r.nextDouble()));
        double v = Math.abs(v(p[0], p[1])), u = Math.abs(u(p[0], p[1]));
        if (v < (u > 200 ? 34 : 118) || field(p[0], p[1])) return false;
        double[] q = inside(t, off);
        double door = Math.atan2(q[1] - p[1], q[0] - p[0]);
        if (way(p[0] + (a + 3.5) * Math.cos(door), p[1] + (a + 3.5) * Math.sin(door)) > 1.5) return false;
        door += (r.nextDouble() - 0.5) * 0.16;
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, door, door, Math.min(1, whole)), 1.8, 7);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return Gatsaga.salt(noise, px, y, pz); }
    @Override protected BlockState paving(int px, int pz) { double one = noise.hash(px, pz, 879); return one < 0.5 ? STONE : one < 0.8 ? ROUGH : SALT; }
    @Override protected BlockState band() { return named("smooth_quartz"); }
    @Override protected BlockState crest() { return STONE; }
    @Override protected Guards.Colors colors() { return Gatsaga.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Gatsaga.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "inn", "boiling house" -> "kitchen"; default -> null; }; }

    /** A long low house: a round-backed tunnel of felt over ribs, with its open end to the street. */
    private void house(Work w, Lot o) {
        double a = o.a(), b = o.b(), high = Math.min(8.5, 1.1 * b + 1.2);
        boolean home = o.of().equals("home"), shed = o.of().equals("wagon shed");
        int f = o.floor(), reach = (int) a + 3;
        double off = w.r().nextDouble() * 3.6;
        boolean dyed = !home || w.r().nextInt(4) == 0;
        BlockState felt = w.r().nextInt(4) == 0 ? GREY : FELT;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), v = o.across(px + 0.5, pz + 0.5), back = Math.max(0, b - a - u), d = Math.hypot(back, v);
            if (u > a + 0.4 || d > b + 1.3) continue;
            double beam = Math.abs(Math.IEEEremainder(back > 0 ? Math.atan2(v, back) * b * 0.8 : u + off, 3.6));
            boolean rib = beam < 0.62;
            double side = b + (rib ? 0.8 : 0), roof = d >= side ? -1 : high * Math.pow(1 - Math.pow(d / side, 2.5), 0.4) + (rib ? 0.8 : 0), under = d >= b - 1.2 ? 0 : (high - 1.2) * Math.pow(1 - Math.pow(d / (b - 1.2), 2.5), 0.4);
            if (roof < 0.6) continue;
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && under > 0 ? paving(px, pz) : wall(px, y, pz));
            double worn = wear(px, 0, pz);
            for (int up = 1; up <= high + 1; up++) {
                boolean in = up <= under, front = u > a - 1.3 && u <= a - 0.2, skin = up <= roof && !in;
                BlockState state = in ? AIR : null;
                if (front && up <= roof && !shed) state = Math.abs(v) < 1.35 && up <= 3 ? AIR : up <= 2 ? wall(px, f + up, pz) : up == 4 && Math.abs(v) < 1.9 ? BEAM : PLANK;
                else if (u > a - 0.2 && !rib) state = null;
                else if (skin && rib) state = up <= roof * (0.5 + 0.9 * o.whole()) ? wall(px, f + up, pz) : null;
                else if (skin) state = up <= 1 || d > b - 1.2 && up <= 2 ? wall(px, f + up, pz) : worn < 0.32 + 0.62 * o.whole() ? dyed && Math.floorMod((int) Math.floor((u + off) / 3.6), 3) == 0 ? RED : felt : null;
                if (state != null) w.pile().put(px, f + up, pz, state);
            }
        }
        furnish(w, o);
    }

    private void furnish(Work w, Lot o) {
        int y = o.floor() + 1;
        double a = o.a(), side = 0.55 * o.b();
        RandomSource r = w.r();
        switch (o.of()) {
            case "embalmers" -> {
                for (int k = 0; k < 3; k++) { int[] p = spot(o, a - 6 - 4.5 * k, side); for (int e = 0; e < 2; e++) set(w, spot(o, a - 6 - 4.5 * k - e, side), y, LID); if (free(w, spot(o, a - 6 - 4.5 * k, -side), y)) set(w, spot(o, a - 6 - 4.5 * k, -side), y, k == 1 ? Blocks.BREWING_STAND.defaultBlockState() : Blocks.CAULDRON.defaultBlockState()); }
                int[] p = spot(o, 3 - a, 0);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, -1, 0), y, 3, 1, new int[]{2, 1, 0, 0});
            }
            case "salt mint" -> {
                for (int k = 0; k < 3; k++) { set(w, spot(o, a - 5 - 4 * k, side), y, k == 1 ? named("smithing_table") : POWDER); set(w, spot(o, a - 5 - 4 * k, -side), y, k == 1 ? named("chipped_anvil") : SALT); }
                int[] p = spot(o, 3 - a, 0);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, -1, 0), y, 1, 1, new int[]{0, 0, 1, 0});
            }
            case "boiling house" -> { for (int k = 0; k < 4; k++) { int[] p = spot(o, a - 4 - 3 * k, k % 2 == 0 ? side : -side); set(w, p, y, k == 3 ? POWDER : Blocks.CAULDRON.defaultBlockState()); } set(w, spot(o, 3 - a, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); full(w, spot(o, 3 - a, side * 0.7), y); }
            case "felt house" -> { for (int k = 0; k < 4; k++) { int[] p = spot(o, a - 4 - 3 * k, side); BlockState bale = k == 1 ? RED : k == 2 ? GREY : FELT; set(w, p, y, bale); if (r.nextBoolean()) set(w, p, y + 1, bale); set(w, spot(o, a - 5 - 4 * k, -side), y, k < 2 ? named("loom") : named("white_carpet")); } full(w, spot(o, 3 - a, 0), y); }
            case "granary" -> { for (int k = 0; k < 9; k++) { int[] p = spot(o, a - 3.5 - 1.5 * k, (k % 2 == 0 ? 1 : -1) * side); set(w, p, y, HAY); if (r.nextInt(3) > 0) set(w, p, y + 1, HAY); } full(w, spot(o, 3 - a, 0), y); full(w, spot(o, 3 - a, 1.5), y); }
            case "wagon shed" -> { for (int k = -3; k <= 3; k++) { set(w, spot(o, k, 1), y + 0, k % 3 == 0 ? BEAM : named("oak_slab")); set(w, spot(o, k, -1), y, k % 3 == 0 ? BEAM : named("oak_slab")); set(w, spot(o, k, 0), y, named("oak_slab")); } full(w, spot(o, 3 - a, 0), y); }
            case "inn" -> { for (int k = 0; k < 3; k++) { set(w, spot(o, a - 5 - 3 * k, side), y, named("red_carpet")); set(w, spot(o, a - 5 - 3 * k, -side), y, named("white_carpet")); } set(w, spot(o, 0, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)); full(w, spot(o, 3 - a, 0), y); }
            default -> {
                set(w, spot(o, 2.5 - a, 0), y, r.nextInt(3) == 0 ? named("red_carpet") : named("white_carpet"));
                if (r.nextInt(2) == 0) set(w, spot(o, 0, side), y, named(r.nextInt(3) == 0 ? "crafting_table" : "loom"));
                if (r.nextInt(3) == 0) set(w, spot(o, -1, -side), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
                if (r.nextInt(3) == 0) set(w, spot(o, 1, -side), y, Blocks.DECORATED_POT.defaultBlockState());
                if (r.nextInt(16) == 0) full(w, spot(o, 3 - a, side * 0.6), y);
            }
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    /** The tomb of a great house: a dome of salt with a stoop to the avenue, and a trough inside. */
    private void mound(Work w, Lot o) {
        double b = o.b(), a = o.a(), high = 0.95 * b;
        int f = o.floor(), reach = (int) a + 2;
        double lookU = Math.cos(o.door() - o.turn()), lookV = Math.sin(o.door() - o.turn());
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double u = o.along(px + 0.5, pz + 0.5), v = o.across(px + 0.5, pz + 0.5), k = Math.hypot(u / a, v / b), to = u * lookU + v * lookV, side = Math.abs(-u * lookV + v * lookU);
            if (k > 1.06) continue;
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && k < 0.75 ? paving(px, pz) : wall(px, y, pz));
            double gone = wear(px, 0, pz) - 0.35 - 0.75 * o.whole(), roof = k >= 1.05 ? 0 : high * Math.sqrt(1 - k * k / 1.11), in = k >= 0.74 ? 0 : (high - 1.7) * Math.sqrt(1 - k * k / 0.55);
            for (int up = 1; up <= high + 1; up++) {
                BlockState state = null;
                if (up <= in || to > 0 && side < 1.3 && up <= 3 && k > 0.6) state = AIR;
                else if (up <= roof && !(gone > 0 && up > 1.5 + 2 * (1 - gone))) state = Math.abs(up - 0.62 * high) < 0.5 && noise.hash(px, pz, 880) < 0.8 ? STONE : wall(px, f + up, pz);
                if (state != null) w.pile().put(px, f + up, pz, state);
            }
        }
        int y = f + 1;
        for (int k = -1; k <= 1; k++) { set(w, spot(o, k, -0.25 * b * lookV), y, STONE); if (w.r().nextInt(3) > 0) set(w, spot(o, k, -0.25 * b * lookV), y + 1, LID); }
        if (w.r().nextInt(5) == 0) set(w, spot(o, 2, 0), y, Blocks.DECORATED_POT.defaultBlockState());
        if (w.r().nextInt(9) == 0) full(w, spot(o, -2, 0), y);
        // A stake before it, for whoever it was.
        int[] p = spot(o, (a - 1) * (w.r().nextBoolean() ? 1 : -1), (b + 1.2) * lookV);
        int high2 = 3 + w.r().nextInt(4);
        if (way(p[0] + 0.5, p[1] + 0.5) > 0) for (int h = 0; h <= high2; h++) w.pile().put(p[0], dug(p[0], p[1]) + h, p[1], h == high2 ? named("diorite_wall") : STONE);
    }

    /** A ring of loose stones for sheep, with a few still in it. */
    private void fold(Work w, Lot o) {
        int f = o.floor(), reach = (int) o.a() + 1;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double q = Math.hypot(px + 0.5 - o.x(), pz + 0.5 - o.z()), a = Math.atan2(pz + 0.5 - o.z(), px + 0.5 - o.x()), wide = o.a() * (1 + 0.05 * Math.sin(3 * a + o.x()));
            if (q > wide || q < wide - 1.5) continue;
            boolean gap = turned(a, o.door()) * q < 1.4;
            for (int y = Math.min(f, dug(px, pz)); y <= f + 2; y++) if (y <= f || !gap) w.pile().put(px, y, pz, y == f + 2 ? named("cobblestone_wall") : noise.hash(px, pz + y, 881) < 0.5 ? ROUGH : named("cobblestone"));
            if (gap && q > wide - 0.8) w.pile().put(px, f + 1, pz, named("oak_fence"));
        }
        for (int k = 0; k < 4; k++) set(w, spot(o, -4 + k % 2, -1 + k / 2), f + 1, HAY);
        for (int k = 1 + w.r().nextInt(3); k > 0; k--) {
            CompoundTag sheep = new CompoundTag();
            sheep.putString("id", "minecraft:sheep");
            sheep.putBoolean("PersistenceRequired", true);
            int[] p = spot(o, 2 * w.r().nextDouble(), 5 * (w.r().nextDouble() - 0.5));
            if (free(w, p, f + 1)) w.pile().live(p[0], f + 1, p[1], sheep);
        }
    }

    // Fields and ground --------------------------------------------------------------------------

    /** The corners beyond the pans, where the ground is sweet enough. */
    private boolean field(double px, double pz) { double u = Math.abs(u(px, pz)), v = Math.abs(v(px, pz)); return u > 212 && u < 272 && v > 33 && v < 116; }
    private int bed(double cx, double cz) {
        if (!field(cx, cz) || in(cx, cz) < 34 || way(cx, cz) < 2) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        double k = (v(cx, cz) + 3 * Math.sin(u(cx, cz) / 17)) / 7;
        return Math.abs(k - Math.rint(k)) > 0.41 ? -1 : 500 + (int) Math.rint(k);
    }
    private void fields() {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            boolean any = false;
            for (int k = 0; k < 16 && !any; k++) any = bed(px0 + 2 + k % 4 * 8, pz0 + 2 + k / 4 * 8) >= 0;
            if (any) part("field", px0 + size / 2.0, pz0 + size / 2.0, size * 0.72, floor(px0 + size / 2.0, pz0 + size / 2.0) + 12, w -> grown(w, px0, pz0, size));
        }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 882);
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.25) w.pile().put(px, dug(px, pz) + 1, pz, named("short_dry_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed, CROPS.length)]);
            crop = crop.is(Blocks.BEETROOTS) ? crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one))) : crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }

    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, off = Math.abs(v(cx, cz)), past = u(cx, cz) - rim(way);
        double road = past > -20 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 883)) / 9, (past - 30) / 16) : 1;
        return Math.clamp(Math.min(road, super.trees(px, pz)), 0, 1);
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), w = way(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 884) + 0.45 * noise.hash(px, pz, 885);
        if (in < -8 && w >= 0) return null;
        if (w < 0) return mix < 0.28 ? STONE : mix < 0.5 ? ROUGH : mix < 0.68 ? GRAVEL : mix < 0.84 ? SALT : DIRT;
        double[] deep = {0};
        Pan p = pan(cx, cz, deep);
        if (p != null && deep[0] > 0) return p.wet ? mix < 0.5 ? SALT : mix < 0.75 ? Blocks.CLAY.defaultBlockState() : ROUGH : Gatsaga.plates(noise, px, pz);
        if (p != null && deep[0] > -3) return mix < 0.6 ? SALT : mix < 0.85 ? ROUGH : POWDER;
        BlockState own = tombs.cover(px, pz);
        if (own != null) return own;
        if (bed(cx, cz) >= 0) return mix < 0.6 ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        boolean salty = Math.abs(v(cx, cz)) < 122 && Math.abs(u(cx, cz)) < 212;
        return salty ? mix < 0.34 ? SALT : mix < 0.46 ? DIRT : mix > 0.72 ? named("sand") : null : w < 2.5 && mix < 0.4 ? DIRT : mix > 0.8 ? GRAVEL : null;
    }
}
