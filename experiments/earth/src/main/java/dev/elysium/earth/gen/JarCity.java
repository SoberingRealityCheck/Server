package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
 * The city of the desert wardens, about the ring of jars that is its heart ({@link Tinahar}). All of it faces inward. Streets run
 * out from the gate like spokes, with lanes across them; houses of mud have their doors toward the middle and blind backs to the
 * world. Beyond them lie the fields, in strips that bend with the wall, and the wall is a string of granary jars whose
 * battlements look in. Four drum forts stand on it.
 *
 * <p>Everything has a use: homes, potters' kilns, a cistern, a seed store, bakers' ovens, barracks. One field still bears, gone wild.
 */
final class JarCity extends City {
    private static final BlockState AIR = Masonry.AIR, BRICK = named("mud_bricks"), MUD = named("packed_mud"), CLAY = named("orange_terracotta"), PALE = named("white_terracotta"), SAND = Blocks.SAND.defaultBlockState(),
            PLANK = named("oak_planks"), BEAM = named("stripped_oak_log"), POT = named("decorated_pot"), DIRT = Blocks.COARSE_DIRT.defaultBlockState();
    /** The outline of a squat store jar. */
    private static final double[] UP = {0, 0.15, 0.45, 0.72, 0.86, 0.92, 1}, OUT = {0.8, 0.96, 1, 0.82, 0.5, 0.46, 0.58};
    private static final double FIELDS = 196;

    private final double way;
    /** The lanes across the streets, by their blocks from the middle. */
    private final double[] lanes;
    /** The ways of the streets, and those of the gates. */
    private final List<Double> spokes = new ArrayList<>(), gates = new ArrayList<>(), forts = new ArrayList<>();
    private final int alive;
    /** What stands in the wall's line: middle and girth. */
    private final List<double[]> posts = new ArrayList<>();
    private final Map<String, int[]> marks = new LinkedHashMap<>();

    JarCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, seed, gloom, noise, decay, land, 92, 285 + 40 * RandomSource.create(seed ^ 0x52494DL).nextDouble());
        Tinahar jars = new Tinahar(x, z, seed, gloom, noise, decay, eased(), mounts);
        heart = jars;
        stone = jars.stone;
        way = jars.faces();
        RandomSource r = RandomSource.create(seed ^ 0x4A4152434954L);
        double near = jars.ring() + 58 + 5 * r.nextDouble();
        lanes = new double[]{near, near + 27 + 4 * r.nextDouble(), near + 56 + 6 * r.nextDouble()};
        int n = 7 + r.nextInt(3);
        for (int k = 0; k < n; k++) {
            double a = k == 0 ? way : way + (k + 0.35 * (r.nextDouble() - 0.5)) * 2 * Math.PI / n;
            if (k == 0 || rim(a) > lanes[0] + 30) spokes.add(a);
        }
        streets(r, jars);
        walls(r);
        plots(r);
        alive = r.nextInt(64);
        fields(r);
    }

    // The plan ----------------------------------------------------------------------------------

    private void streets(RandomSource r, Tinahar jars) {
        // Gates at the road's end, and at the street that comes nearest to facing it.
        gates.add(way);
        spokes.stream().filter(a -> turned(a, way) > 1.2 && rim(a) > 180).max(java.util.Comparator.comparingDouble(a -> turned(a, way))).ifPresent(gates::add);
        for (double a : spokes) {
            boolean main = gates.contains(a);
            double bend = (3 + 6 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1), from = a == way ? 97 : jars.ring() + 30, to = main ? rim(a) + 14 : rim(a) - 10;
            List<double[]> line = new ArrayList<>();
            if (a == way) line.add(jars.end());
            for (int k = 0; k <= 12; k++) { double t = k / 12.0, d = from + (to - from) * t, off = bend * Math.sin(Math.PI * 2 * t) * Math.min(1, 4 * t * (1 - t) * 1.5); double[] p = at(a, d); line.add(new double[]{p[0] - off * Math.sin(a), p[1] + off * Math.cos(a)}); }
            street(main ? 2.4 : 1.7, line.toArray(double[][]::new));
        }
        for (double lane : lanes) for (int k = 0; k < 120; k++) {
            double a = k * Math.PI / 60, b = a + Math.PI / 60;
            if (rim(a) - 14 > lane && rim(b) - 14 > lane) street(1.4, at(a, lane + 3 * Math.sin(3 * a + lane)), at(b, lane + 3 * Math.sin(3 * b + lane)));
        }
    }
    static double turned(double a, double b) { return Math.abs(Math.IEEEremainder(a - b, 2 * Math.PI)); }

    private void walls(RandomSource r) {
        double[] stand = along(way, 31 + 6 * r.nextDouble());
        int n = stand.length, every = Math.max(3, n / 4);
        boolean due = false;
        for (int k = 0; k < n; k++) {
            double a = stand[k], next = stand[(k + 1) % n], d = rim(a);
            double[] p = at(a, d);
            double off = gates.stream().mapToDouble(g -> turned(g, a) * d).min().orElse(1e9);
            due |= k % every == every / 2;
            // Forts stand between the gates, where the wall has open ground before it.
            double[] before = at(a, d - 14);
            if (due && off > 38 && d > 150 && level(before[0], before[1], floor(p[0], p[1]), 2.6)) { fort(r, a, p); due = false; }
            else if (off > 27) {
                double girth = 5.6 + 1.8 * r.nextDouble(), high = girth * (2.5 + 0.8 * r.nextDouble()), lim = r.nextInt(4) == 0 ? high + 1 : high * (0.3 + 0.7 * r.nextDouble());
                int foot = floor(p[0], p[1]);
                posts.add(new double[]{p[0], p[1], girth});
                part("granary", p[0], p[1], girth + 3, foot + (int) high + 3, w -> jar(w, p[0], p[1], foot, girth, high, lim, a + Math.PI, true));
            }
            double span = Math.IEEEremainder(next - a, 2 * Math.PI), mid = a + span / 2;
            double[] m = at(mid, rim(mid));
            int top = (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(at(next, rim(next))[0], at(next, rim(next))[1])) + 24;
            part("wall", m[0], m[1], Math.hypot(p[0] - at(next, rim(next))[0], p[1] - at(next, rim(next))[1]) / 2 + 9, top, w -> curtain(w.pile(), a, span));
        }
        for (double g : gates) {
            double d = rim(g);
            for (int side = -1; side <= 1; side += 2) {
                double a = g + side * 10.5 / d, girth = 6.6 + 1.2 * r.nextDouble(), high = girth * (3.2 + 0.5 * r.nextDouble()), lim = side > 0 || r.nextBoolean() ? high + 1 : high * 0.7;
                double[] p = at(a, rim(a));
                int foot = floor(p[0], p[1]);
                posts.add(new double[]{p[0], p[1], girth});
                part("gate jar", p[0], p[1], girth + 3, foot + (int) high + 3, w -> jar(w, p[0], p[1], foot, girth, high, lim, a + Math.PI, false));
            }
            double[] p = at(g, d);
            part("gate", p[0], p[1], 16, floor(p[0], p[1]) + 24, w -> gate(w, g));
            marks.put(g == way ? "gate" : "far gate", new int[]{(int) at(g, d - 6)[0], floor(at(g, d - 6)[0], at(g, d - 6)[1]) + 1, (int) at(g, d - 6)[1]});
        }
    }

    /** The works that a city cannot do without first, on the best plots, then homes wherever a lane has room. */
    private void plots(RandomSource r) {
        String[] first = {"cistern", "seed store", "kilns", "barracks", "ovens", "kilns", "cistern", "barracks", "weavers", "ovens"};
        for (String of : first) {
            double a0 = of.equals("cistern") ? 10 : of.equals("barracks") ? 12.5 : of.equals("seed store") ? 11 : 8.5, b0 = of.equals("cistern") || of.equals("seed store") ? a0 : of.equals("barracks") ? 6 : 7;
            for (int tries = 0; tries < 90; tries++) {
                double a = r.nextDouble() * 2 * Math.PI, d = lanes[of.equals("cistern") ? 0 : r.nextInt(3)] + (r.nextBoolean() ? 1 : -1) * (b0 + 6 + 5 * r.nextDouble());
                double[] p = at(a, d);
                boolean apart = lots.stream().noneMatch(o -> o.of().equals(of) && Math.hypot(o.x() - p[0], o.z() - p[1]) < 110);
                if (apart && settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a0, b0, a + Math.PI / 2, a + Math.PI, 0.35 + 0.55 * r.nextDouble()), 3, 9)) break;
            }
        }
        for (double lane : lanes) for (int side = -1; side <= 1; side += 2) for (double a = way + 0.05; a < way + 2 * Math.PI; a += (4 + 5 * r.nextDouble()) / lane) {
            double b = 4.2 + 1.4 * r.nextDouble(), l = 4.6 + 2.8 * r.nextDouble(), d = lane + 3 * Math.sin(3 * a + lane) + side * (b + 3.6 + 1.6 * r.nextDouble());
            double[] p = at(a, d);
            home(r, p, l, b, a + (r.nextDouble() - 0.5) * 0.3);
        }
        for (double s : spokes) for (double d = lanes[0]; d < Math.min(rim(s) - 20, FIELDS + 24); d += 15 + 4 * r.nextDouble()) for (int side = -1; side <= 1; side += 2) {
            double b = 4.2 + r.nextDouble(), a = s + side * (b + 8 + 5 * r.nextDouble()) / d;
            home(r, at(a, d), 4.6 + 1.6 * r.nextDouble(), b, a);
        }
        for (Lot o : lots) {
            int tall = switch (o.of()) { case "seed store" -> 26; case "home" -> 14; default -> 16; };
            part(o.of(), o.x(), o.z(), Math.hypot(o.a(), o.b()) + 4, o.floor() + tall, w -> {
                switch (o.of()) {
                    case "cistern" -> cistern(w, o);
                    case "seed store" -> store(w, o);
                    case "kilns", "ovens" -> kilns(w, o);
                    default -> house(w, o);
                }
            });
            // In front of each; for a cistern, down on its steps.
            double before = switch (o.of()) { case "cistern" -> o.b() - 5; case "kilns", "ovens" -> o.b() - 2; default -> o.b() + 2; };
            if (!o.of().equals("home")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x() + before * Math.cos(o.door())), o.floor() + (o.of().equals("cistern") ? -2 : 1), (int) Math.floor(o.z() + before * Math.sin(o.door()))});
        }
        // Homes one should be able to walk into.
        lots.stream().filter(o -> o.of().equals("home")).limit(3).forEach(o -> marks.put("home " + (marks.size()), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        // Patrols in the streets, far enough apart that one waking does not wake the next.
        List<double[]> posted = new ArrayList<>();
        for (int tries = 0; tries < 400 && posted.size() < 6; tries++) {
            double[] p = at(r.nextDouble() * 2 * Math.PI, lanes[0] + r.nextDouble() * 90);
            if (way(p[0], p[1]) > -0.8 || in(p[0], p[1]) < 20 || posted.stream().anyMatch(q -> Math.hypot(q[0] - p[0], q[1] - p[1]) < 60)) continue;
            posted.add(p);
            int archers = r.nextInt(3);
            part("patrol", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])}; Tinahar.warden(w.pile(), c, dug(c[0], c[1]) + 1, 3 + archers, 2, new int[]{3, 1 + archers, 0, 0}); });
        }
    }
    private void home(RandomSource r, double[] p, double l, double b, double a) {
        settle(new Lot("home", p[0], p[1], floor(p[0], p[1]), l, b, a + Math.PI / 2, a + Math.PI, Math.clamp(0.1 + 0.95 * r.nextDouble(), 0, 1)), 1.3, 9);
    }

    // Ground ------------------------------------------------------------------------------------

    /** The strip of a field that a place is in, or -1: how far out it lies, and which part of the round. */
    private int strip(double cx, double cz) {
        double d = Math.hypot(cx - x, cz - z), in = in(cx, cz);
        if (d < FIELDS + 5 * Math.sin(5 * Math.atan2(cz - z, cx - x)) || in < 13 || way(cx, cz) < 2.5) return -1;
        for (Lot o : lotsBy((int) cx, (int) cz)) if (o.outside(cx, cz) < 4) return -1;
        int ring = (int) ((in - 13) / 8.5);
        return ring * 16 + (int) (8 + 8 * Math.atan2(cz - z, cx - x) / Math.PI) % 16;
    }
    /** Whether a field still bears: those in one part of the round. */
    private boolean bears(int strip) { return strip >= 0 && (strip % 16 == alive % 16 || strip % 16 == (alive + 1) % 16 && strip / 16 % 2 == 0); }
    /** A bank of earth between two strips. */
    private boolean bank(double cx, double cz) { return (in(cx, cz) - 13) % 8.5 < 1.3; }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 741) + 0.45 * noise.hash(px, pz, 742);
        if (in < -10) return null;
        for (Lot o : lotsBy(px, pz)) { double off = o.outside(cx, cz); if (off < 0) return mix < 0.5 ? MUD : mix < 0.62 ? BRICK : mix < 0.62 + 0.38 * (1 - o.whole()) ? DIRT : MUD; }
        double w = way(cx, cz);
        if (w < 0) return mix < 0.66 ? MUD : mix < 0.8 ? BRICK : mix < 0.92 ? DIRT : null;
        if (Math.hypot(cx - x, cz - z) < heart.wide - 30) { BlockState own = heart.cover(px, pz); if (own != null) return own; }
        int strip = strip(cx, cz);
        if (strip >= 0) {
            if (bank(cx, cz)) return mix < 0.75 ? MUD : DIRT;
            if (bears(strip) && noise.even(px, pz, 7, 743) > 0.34) return Blocks.FARMLAND.defaultBlockState();
            // Furrows, blown full in places.
            return noise.even(px, pz, 13, 744) > 0.6 ? null : Math.floorMod((int) Math.floor(in), 2) == 0 ? DIRT : Blocks.ROOTED_DIRT.defaultBlockState();
        }
        double worn = 0.8 * noise.even(px, pz, 11, 762) + 0.2 * mix;
        if (in < 13) return worn < 0.4 ? MUD : worn < 0.5 ? DIRT : null;
        // Trodden bare about the houses and beside the ways; the desert's own soil elsewhere.
        return worn < 0.34 - 0.03 * w ? MUD : worn < 0.46 - 0.02 * w ? DIRT : null;
    }

    /** What grows in the strips now, a patch at a time: stubble and dead bushes, and where one still bears, what sowed itself. */
    private void fields(RandomSource r) {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            boolean any = false;
            for (int k = 0; k < 16 && !any; k++) any = strip(px0 + 2 + k % 4 * 8, pz0 + 2 + k / 4 * 8) >= 0;
            if (!any) continue;
            part("field", px0 + size / 2.0, pz0 + size / 2.0, size * 0.72, floor(px0 + size / 2.0, pz0 + size / 2.0) + 12, w -> grown(w, px0, pz0, size));
        }
    }
    private void grown(Work w, int px0, int pz0, int size) {
        String[] crops = {"wheat", "beetroots", "potatoes", "carrots"};
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int strip = strip(px + 0.5, pz + 0.5);
            if (strip < 0) continue;
            double one = noise.hash(px, pz, 745);
            int y = dug(px, pz) + 1;
            BlockState on = cover(px, pz);
            if (on != null && on.is(Blocks.FARMLAND)) {
                BlockState crop = named(crops[Math.floorMod(strip * 7 + (int) seed, crops.length)]);
                var age = crop.is(Blocks.BEETROOTS) ? BlockStateProperties.AGE_3 : BlockStateProperties.AGE_7;
                int most = crop.is(Blocks.BEETROOTS) ? 3 : 7;
                w.pile().put(px, y, pz, crop.setValue(age, Math.min(most, (int) (most * (0.45 + 0.8 * one)))));
            } else if (!bank(px + 0.5, pz + 0.5)) {
                double old = noise.even(px, pz, 9, 746);
                if (one < 0.2 * old) w.pile().put(px, y, pz, Blocks.DEAD_BUSH.defaultBlockState());
                else if (one > 1 - 0.55 * old) w.pile().put(px, y, pz, named(one > 0.93 ? "tall_dry_grass" : "short_dry_grass"));
            }
        }
        // A scarecrow in some, a stook left standing in others.
        for (int tries = 0; tries < 6; tries++) {
            int px = px0 + 4 + w.r().nextInt(size - 8), pz = pz0 + 4 + w.r().nextInt(size - 8);
            if (strip(px, pz) < 0 || strip(px + 2, pz) < 0 || strip(px - 2, pz) < 0) continue;
            int y = dug(px, pz) + 1;
            if (w.r().nextInt(3) == 0) {
                w.pile().put(px, y, pz, Blocks.OAK_FENCE.defaultBlockState()); w.pile().put(px, y + 1, pz, Blocks.HAY_BLOCK.defaultBlockState());
                w.pile().put(px, y + 2, pz, Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.getApproximateNearest(x - px, 0, z - pz)));
            } else if (w.r().nextInt(2) == 0) for (int k = 0; k < 3 + w.r().nextInt(4); k++) { int qx = px + w.r().nextInt(3), qz = pz + w.r().nextInt(3), qy = dug(qx, qz) + 1; w.pile().put(qx, w.pile().solid(qx, qy, qz) ? qy + 1 : qy, qz, Blocks.HAY_BLOCK.defaultBlockState()); }
            break;
        }
    }

    // Mud ---------------------------------------------------------------------------------------

    private BlockState mud(int px, int y, int pz) { return 0.7 * noise.even(px + 0.6 * y, pz - 0.4 * y, 8, 747) + 0.3 * noise.hash(px * 7L + y, pz * 3L - y, 748) < 0.5 ? MUD : BRICK; }
    /** How far a place has worn down: 0 to 1, in the round. */
    private double wear(double px, double y, double pz) { return 0.65 * noise.even(px + 0.5 * y, pz - 0.35 * y, 7, 749) + 0.35 * noise.even(px - 0.4 * y, pz + 0.6 * y, 3, 750); }

    private static double out(double k) {
        int i = 0;
        while (i < UP.length - 2 && k > UP[i + 1]) i++;
        return OUT[i] + (OUT[i + 1] - OUT[i]) * (k - UP[i]) / (UP[i + 1] - UP[i]);
    }
    /** A store jar. @param door the way its hatch faces  @param grain whether something of what it held is left */
    private void jar(Work w, double cx, double cz, int foot, double girth, double high, double lim, double door, boolean grain) {
        int reach = (int) girth + 2;
        double cut = 2 * Math.PI * w.r().nextDouble(), rent = lim < high ? 0.25 + 0.5 * w.r().nextDouble() : 0;
        for (int px = (int) cx - reach; px <= cx + reach; px++) for (int pz = (int) cz - reach; pz <= cz + reach; pz++) {
            double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            int low = Math.min(dug(px, pz), foot) - 2;
            for (int y = low; y <= foot + high; y++) {
                double up = y - foot, k = Math.clamp(up / high, 0, 1), wide = girth * out(k) + 1.4 * Math.exp(-Math.max(0, up) / 2);
                if (q > wide) continue;
                double worn = wear(px, y, pz);
                boolean stands = up < lim + 5 * (worn - 0.5) - 1 && !(rent > 0 && up > 0.35 * high && turned(a, cut) < rent);
                boolean hatch = turned(a, door) * q < 1.25 && up > 0 && up < 3.5;
                if (q < wide - 1.7 && up > 0) {
                    // Husks at the bottom, where the rain has not been.
                    double heap = 1 + 2.2 * noise.even(px, pz, 4, 751) - 0.35 * (Math.cos(a - door) * q);
                    w.pile().put(px, y, pz, grain && up <= heap && !(Math.abs(turned(a, door)) * q < 1.6 && q > girth * 0.4) ? up + 1 > heap ? SAND : Blocks.HAY_BLOCK.defaultBlockState() : AIR);
                    continue;
                }
                if (up > 0 && (!stands || hatch)) continue;
                w.pile().put(px, y, pz, k > 0.93 ? PALE : q > wide - 1 && Math.abs(up - 0.62 * high) < 0.7 ? CLAY : mud(px, y, pz));
            }
        }
        if (lim >= high && w.r().nextInt(3) == 0) store(w.pile(), w.r(), (int) Math.floor(cx - 0.4 * girth * Math.cos(door)), foot + 4, (int) Math.floor(cz - 0.4 * girth * Math.sin(door)), Blocks.BARREL.defaultBlockState(), "barrel", "elysium_atlas:chests/court/store");
    }

    /** The wall between two jars: thick at the foot, with a walk along its head, and battlements on the inner side only. */
    private void curtain(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -4; off <= 5; off += 0.5) {
            double a = from + span * t;
            double[] p = at(a, rim(a) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = Math.atan2(cz - z, cx - x), d = Math.hypot(cx - x, cz - z);
            if (gates.stream().anyMatch(g -> turned(g, here) * d < 6.5) || way(cx, cz) < 0.6 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            int foot = dug(px, pz), head = (int) Math.round(eased().applyAsDouble(at(a, rim(a))[0], at(a, rim(a))[1])) + 9;
            double left = noise.even(cx, cz, 24, 752), stands = left < 0.3 ? 9 * (left / 0.3) * 0.7 + 1 : 14;
            stands += 3 * (noise.even(cx, cz, 5, 753) - 0.5);
            for (int y = Math.min(foot, head - 9) - 2; y <= head + 2; y++) {
                double up = y - head + 9, thick = 2.1 + 1.5 * Math.exp(-Math.max(0, up) / 3);
                if (Math.abs(in) > thick || up > stands) continue;
                if (y > head && (in < 1.1 || y > head + 1 && Math.floorMod((int) Math.floor(here * d / 2), 2) == 0)) continue;
                pile.put(px, y, pz, y > head && y == head + 2 ? PALE : mud(px, y, pz));
            }
        }
    }

    /** A brow of clay over the road between two jars, a flag to either side, and those who hold it, turned the wrong way. */
    private void gate(Work w, double g) {
        double d = rim(g);
        double[] m = at(g, d);
        int foot = floor(m[0], m[1]);
        boolean stands = noise.hash(x, (long) (g * 1000), 754) < 0.6;
        for (int px = (int) m[0] - 14; px <= m[0] + 14; px++) for (int pz = (int) m[1] - 14; pz <= m[1] + 14; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, dx = cx - x - 0.5, dz = cz - z - 0.5, side = -dx * Math.sin(g) + dz * Math.cos(g), out = dx * Math.cos(g) + dz * Math.sin(g) - d;
            if (Math.abs(out) > 1.9 || Math.abs(side) > 7) continue;
            for (int up = 6; up <= 14; up++) {
                double under = 5.5 + 4 * Math.sqrt(Math.max(0, 1 - Math.pow(side / 6, 2))), over = 13 - Math.abs(side) * 0.25;
                if (up < under || up > over || !stands && Math.abs(side) < 4.4 - 3 * noise.even(px, pz, 3, 755)) continue;
                w.pile().put(px, foot + up, pz, up > over - 1 ? PALE : up < under + 1 ? CLAY : mud(px, up, pz));
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            double[] p = {m[0] - 7 * Math.cos(g) - side * 6 * Math.sin(g), m[1] - 7 * Math.sin(g) + side * 6 * Math.cos(g)};
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 3, Tinahar.ORANGE, facing(g + Math.PI));
            double[] q = {m[0] - 9 * Math.cos(g) - side * 4 * Math.sin(g), m[1] - 9 * Math.sin(g) + side * 4 * Math.cos(g)};
            int qx = (int) Math.floor(q[0]), qz = (int) Math.floor(q[1]);
            w.pile().live(qx, dug(qx, qz) + 1, qz, Tinahar.watching(g));
        }
        double[] p = at(g, d - 13);
        int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        Tinahar.warden(w.pile(), c, dug(c[0], c[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 2, g == way ? 1 : 0, 0});
    }
    /** Sixteenths of a turn for something that faces a way. */
    private static int facing(double a) { return (int) Math.round(Math.toDegrees(a - Math.PI / 2) / 22.5) & 15; }

    /** A drum on the wall: a store below, a stair round the inside, and a deck with a flag. */
    private void fort(RandomSource r, double a, double[] p) {
        double wide = 9.5 + 2 * r.nextDouble();
        int foot = floor(p[0], p[1]), high = 13 + r.nextInt(4);
        double slope = 0.62, from = a + Math.PI + 4 / wide, whole = 0.55 + 0.45 * r.nextDouble();
        forts.add(a);
        posts.add(new double[]{p[0], p[1], wide});
        part("fort", p[0], p[1], wide + 4, foot + high + 9, w -> drum(w, p[0], p[1], foot, wide, high, slope, a + Math.PI, from, whole));
        if (!marks.containsKey("fort")) marks.put("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
    }
    private void drum(Work w, double cx, double cz, int foot, double wide, int high, double slope, double door, double from, double whole) {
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
                if (up <= 0) state = up == 0 && q < inner ? noise.hash(px, pz, 756) < 0.6 ? MUD : BRICK : mud(px, y, pz);
                else if (q > inner) {
                    boolean hatch = turned(a, door) * q < 1.6 && up < 4.2, slit = up > 5 && up < 8 && Math.abs(Math.IEEEremainder(a - door - 0.4, Math.PI / 3)) * q < 0.6;
                    if (hatch || slit) state = AIR;
                    else if (up <= high * Math.min(1, broken * 1.35) + (up > high ? -1 : 0) && up <= high) state = Math.abs(up - high + 3) < 0.6 && q > side - 1 ? CLAY : mud(px, y, pz);
                    else if (up > high && broken > 0.8 && q > side - 1.3 && (up < high + 2 || Math.floorMod((int) (a * wide / 1.7), 2) == 0) && up < high + 3.5) state = up > high + 1.5 ? PALE : mud(px, y, pz);
                } else {
                    boolean onStair = q > inner - 2.9;
                    if (onStair && up <= up0 && up > up0 - 2 && up0 < 99) state = mud(px, y, pz);
                    else if (up == high && !(onStair && up0 < 99 && up0 > high - 4.5)) state = Math.floorMod(px, 4) == 0 ? BEAM.setValue(BlockStateProperties.AXIS, Direction.Axis.Z) : PLANK;
                    else state = AIR;
                    // Boards rot where nobody has to walk.
                    if (up == high && !onStair && noise.even(px, pz, 3.5, 757) > 0.8 && q > 3) state = AIR;
                }
                if (state != null) w.pile().put(px, y, pz, state);
            }
        }
        int mx = (int) Math.floor(cx), mz = (int) Math.floor(cz);
        Guards.flag(w.pile(), mx, foot + high + 1, mz, 5, Tinahar.ORANGE, facing(door));
        int[] c = {(int) Math.floor(cx + 2 * Math.cos(door + 2)), (int) Math.floor(cz + 2 * Math.sin(door + 2))};
        Tinahar.warden(w.pile(), c, foot + 1, 3 + w.r().nextInt(2), 2, new int[]{2, 2, 1, 0});
        double b = door + Math.PI;
        store(w.pile(), w.r(), (int) Math.floor(cx + 3 * Math.cos(b)), foot + 1, (int) Math.floor(cz + 3 * Math.sin(b)), Blocks.BARREL.defaultBlockState(), "barrel", "elysium_atlas:chests/court/store");
    }

    // Works and homes ----------------------------------------------------------------------------

    /** Mud walls with rounded corners, blind but for the side that looks in; beams that poke through; a flat roof with a low rim. */
    private void house(Work w, Lot o) {
        boolean home = o.of().equals("home"), two = home && o.a() > 5.4 && noise.hash((long) o.x(), (long) o.z(), 758) < 0.55;
        int high = home ? 4 : 5, reach = (int) Math.hypot(o.a(), o.b()) + 2, f = o.floor();
        double set = w.r().nextBoolean() ? 1 : -1;
        // How it was finished: bare brick, plain mud, or a band of color under the roof.
        double coat = w.r().nextDouble();
        BlockState band = coat < 0.16 ? CLAY : coat < 0.26 ? PALE : coat < 0.34 ? named("brown_terracotta") : null;
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, off = o.outside(cx, cz), u = o.along(cx, cz), v = o.across(cx, cz), front = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? v : -v;
            boolean beam = Math.floorMod((int) Math.floor(u), 3) == 0, upper = two && u * set > 0.5;
            int top = high + (upper ? 4 : 0);
            double stands = (top + 1.8) * (0.25 + 1.5 * o.whole()) * (0.55 + 0.9 * wear(px, 0, pz));
            if (off > 0.9) continue;
            if (off > 0) {
                // The ends of the roof's beams.
                if (beam && Math.abs(v) > o.b() - 1 && stands > top + 0.6 && Math.abs(u) < o.a() - 1.5) w.pile().put(px, f + top, pz, BEAM.setValue(BlockStateProperties.AXIS, Math.abs(Math.sin(o.turn())) > 0.7 ? Direction.Axis.X : Direction.Axis.Z));
                continue;
            }
            boolean wall = off > -1.15;
            for (int y = Math.min(dug(px, pz), f) - 1; y <= f + top + 1; y++) {
                int up = y - f;
                if (up <= 0) { w.pile().put(px, y, pz, up == 0 && !wall ? noise.hash(px, pz, 759) < 0.7 ? MUD : BRICK : mud(px, y, pz)); continue; }
                BlockState state = AIR;
                if (wall || upper && u * set < 1.5 && up > high) {
                    boolean door = front > 0 && Math.abs(u) < 1.1 && up <= 3, window = front > 0 && up == 3 && Math.abs(Math.abs(u) - o.a() * 0.58) < 0.8 || upper && front > 0 && up == high + 2 && Math.abs(u - set * o.a() * 0.5) < 1.1;
                    boolean rim = up == top + 1;
                    if (!door && !window && up <= stands && (!rim || wear(px, 5, pz) > 0.42)) state = Math.abs(u) < 2.1 && front > 0 && up == 4 && home ? BEAM.setValue(BlockStateProperties.AXIS, Math.abs(Math.sin(o.turn())) > 0.7 ? Direction.Axis.Z : Direction.Axis.X) : band != null && up == top - 1 && off > -1 ? band : coat > 0.6 && wear(px, y, pz) < 0.62 ? MUD : mud(px, y, pz);
                } else if ((up == top || upper && up == high) && stands > top + 0.4 * (noise.even(px, pz, 4, 760) * 6)) state = beam ? BEAM.setValue(BlockStateProperties.AXIS, Math.abs(Math.sin(o.turn())) > 0.7 ? Direction.Axis.X : Direction.Axis.Z) : up == top ? MUD : PLANK;
                w.pile().put(px, y, pz, state);
            }
        }
        furnish(w, o, high);
    }

    private int[] spot(Lot o, double u, double v) { return new int[]{(int) Math.floor(o.x() + u * Math.cos(o.turn()) - v * Math.sin(o.turn())), (int) Math.floor(o.z() + u * Math.sin(o.turn()) + v * Math.cos(o.turn()))}; }
    private boolean free(Work w, int[] p, int y) { BlockState here = w.pile().get(p[0], y, p[1]); return (here == null || here.isAir()) && (w.pile().solid(p[0], y - 1, p[1]) || dug(p[0], p[1]) == y - 1); }
    private void pot(Work w, int[] p, int y) {
        if (!free(w, p, y)) return;
        w.pile().put(p[0], y, p[1], POT);
        CompoundTag pot = new CompoundTag();
        pot.putString("id", "minecraft:decorated_pot");
        w.pile().tag(p[0], y, p[1], pot);
    }
    private void set(Work w, int[] p, int y, BlockState state) { if (free(w, p, y)) w.pile().put(p[0], y, p[1], state); }

    /** What is left in a room says what it was for. */
    private void furnish(Work w, Lot o, int high) {
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, a = o.a() - 2.1, b = (o.b() - 2.1) * back;
        switch (o.of()) {
            case "barracks" -> {
                for (int k = -3; k <= 3; k++) if (w.r().nextInt(4) > 0) set(w, spot(o, k * 2.9, b), y, named("orange_carpet"));
                set(w, spot(o, -a, 0), y, named("target")); set(w, spot(o, a, 0), y, named("grindstone").setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
                int[] c = spot(o, 3, 0), s = spot(o, a - 1, b);
                Tinahar.warden(w.pile(), c, y, 5, 2, new int[]{3, 2, 1, 0});
                if (free(w, s, y)) chest(w.pile(), w.r(), s[0], y, s[1], "store");
            }
            case "weavers" -> { for (int k = -1; k <= 1; k++) { set(w, spot(o, k * 3.5, b), y, Blocks.LOOM.defaultBlockState()); set(w, spot(o, k * 3.5 + 1, b), y, named(k == 0 ? "orange_wool" : "white_wool")); } }
            default -> {
                double side = w.r().nextBoolean() ? 1 : -1;
                set(w, spot(o, side * a, b), y, w.r().nextInt(4) == 0 ? Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false) : Blocks.CAULDRON.defaultBlockState());
                for (int k = w.r().nextInt(3); k > 0; k--) pot(w, spot(o, -side * (a - k), b), y);
                if (w.r().nextInt(3) == 0) for (int k = 0; k < 2; k++) set(w, spot(o, side * (a - 2 - k), b), y, named("orange_carpet"));
                if (w.r().nextInt(14) == 0) { int[] p = spot(o, -side * a, 0); if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], Blocks.BARREL.defaultBlockState(), "barrel", "elysium_atlas:chests/court/store"); }
            }
        }
    }

    /** Beehives of mud with their mouths to the middle: large ones and shards about them for a potter, small ones on a bench for a baker. */
    private void kilns(Work w, Lot o) {
        boolean potter = o.of().equals("kilns");
        int n = potter ? 3 : 4, f = o.floor();
        for (int k = 0; k < n; k++) {
            double u = (k - (n - 1) / 2.0) * 2 * (o.a() - 1.5) / n, size = potter ? 2.8 + 0.7 * w.r().nextDouble() : 2.1;
            double cx = o.x() + u * Math.cos(o.turn()), cz = o.z() + u * Math.sin(o.turn()), lim = o.whole() + 0.6 * w.r().nextDouble();
            for (int px = (int) (cx - size - 1); px <= cx + size + 1; px++) for (int pz = (int) (cz - size - 1); pz <= cz + size + 1; pz++) for (int up = -1; up <= size * 1.5 + 2; up++) {
                double dx = px + 0.5 - cx, dz = pz + 0.5 - cz, q = Math.sqrt(dx * dx + dz * dz + Math.pow(Math.max(0, up - 0.5) / 1.35, 2));
                double flue = Math.hypot(dx, dz);
                if (q > size) { if (potter && up > 0 && flue < 1.2 && flue > 0.55 && up <= size * 1.35 + 2 && lim > 0.8) w.pile().put(px, f + up, pz, BRICK); continue; }
                boolean mouth = dx * Math.cos(o.door()) + dz * Math.sin(o.door()) > 0 && Math.abs(-dx * Math.sin(o.door()) + dz * Math.cos(o.door())) < 0.8 && up > 0 && up < 3;
                if (up > 0 && (q < size - 1.1 || mouth || flue < 0.6 && up > 1)) { w.pile().put(px, f + up, pz, up == 1 && flue < 1 ? Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false) : AIR); continue; }
                if (up > size * 1.5 * lim) continue;
                w.pile().put(px, f + up, pz, up <= 0 || w.r().nextInt(3) > 0 ? MUD : CLAY);
            }
        }
        double front = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? 1 : -1;
        for (int k = 0; k < 7; k++) {
            int[] p = spot(o, (w.r().nextDouble() - 0.5) * 2 * (o.a() - 1), front * (o.b() - 0.5 - 1.5 * w.r().nextDouble()));
            int y = dug(p[0], p[1]) + 1;
            if (potter && k < 5) pot(w, p, y); else set(w, p, y, potter ? named("terracotta") : named("smoker"));
        }
    }

    /** A round pool sunk in rings of steps, to be walked down to the last of the water. */
    private void cistern(Work w, Lot o) {
        double wide = o.a() - 0.6;
        int f = o.floor(), deep = 6;
        for (int px = (int) (o.x() - wide - 2); px <= o.x() + wide + 2; px++) for (int pz = (int) (o.z() - wide - 2); pz <= o.z() + wide + 2; pz++) {
            double q = Math.hypot(px + 0.5 - o.x(), pz + 0.5 - o.z()), a = Math.atan2(pz + 0.5 - o.z(), px + 0.5 - o.x());
            if (q > wide) continue;
            int down = q > wide - 1.2 ? 0 : (int) Math.min(deep, Math.floor((wide - 1.2 - q) / 1.05) + 1);
            for (int y = f - deep - 2; y <= f; y++) w.pile().put(px, y, pz, y < f - down ? mud(px, y, pz) : y == f - down ? down % 2 == 0 ? BRICK : noise.hash(px, pz, 761) < 0.7 ? MUD : PALE : y <= f - deep + 1 ? Blocks.WATER.defaultBlockState() : AIR);
            // Four piers about it that held a roof of reeds.
            if (q > wide - 1.2 && turned(a * 4, o.door() * 4 + Math.PI) * q / 4 < 1.1) for (int up = 1; up <= 1 + (int) (5 * wear(px, 0, pz) * (0.5 + o.whole())); up++) w.pile().put(px, f + up, pz, mud(px, f + up, pz));
        }
    }

    /** A clutch of tall jars under one brow: seed, kept apart from grain, and better guarded. */
    private void store(Work w, Lot o) {
        int n = 4;
        for (int k = 0; k < n; k++) {
            double a = o.door() + Math.PI / 4 + k * Math.PI / 2, girth = 4.2 + 0.7 * w.r().nextDouble(), high = girth * (3.4 + 1.2 * w.r().nextDouble()), cx = o.x() + (o.a() - 4.6) * Math.cos(a), cz = o.z() + (o.a() - 4.6) * Math.sin(a);
            jar(w, cx, cz, o.floor(), girth, high, w.r().nextDouble() < o.whole() ? high + 1 : high * (0.35 + 0.4 * w.r().nextDouble()), o.door() + (k == 1 || k == 2 ? 0.9 * (k == 1 ? 1 : -1) : 0), true);
        }
        double[] p = {o.x() + (o.a() + 1) * Math.cos(o.door()), o.z() + (o.a() + 1) * Math.sin(o.door())};
        int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        Tinahar.warden(w.pile(), c, dug(c[0], c[1]) + 1, 4, 2, new int[]{2, 2, 0, 1});
    }

    // For those who look ------------------------------------------------------------------------

    @Override int[] approach() { double[] p = at(way, rim(way) + 9); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }
    @Override Map<String, int[]> landmarks() { Map<String, int[]> all = new LinkedHashMap<>(heart.landmarks()); all.putAll(marks); return all; }
    /** The heart's own, and what potters and bakers threw out. */
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>(heart.buried());
        for (Lot o : lots) {
            String of = switch (o.of()) { case "kilns" -> Trade.POTTER.heap(); case "ovens" -> Trade.BAKER.heap(); case "weavers" -> Trade.WEAVER.heap(); default -> null; };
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
        return "city wall " + (int) least + ".." + (int) most + " gates " + gates.size() + " forts " + forts.size() + " " + what + " | " + heart.plan();
    }
}
