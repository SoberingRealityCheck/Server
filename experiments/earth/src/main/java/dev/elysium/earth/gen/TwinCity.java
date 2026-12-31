package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The city of the joiners, about the two footings that are its heart ({@link Kigume}): two round cities that touch, alike to the ring and
 * lane. Each generation takes the houses down and raises them again on the other half, and lets the forest have the one it left. The
 * road enters by the empty half, among mossed footings and grown trees. Toward the seam new frames stand, for the move to come; past the
 * pond people live, ring on ring of shingled houses with painted hems and lights behind their paper, with their yards and gardens.
 *
 * <p>The wall about both is of leaning timbers in two rows, each locking the other. On the empty side most of it has rotted down.
 */
final class TwinCity extends City {
    private static final double[] RINGS = {60, 86, 112, 141, 169};
    private static final BlockState LOG = named("dark_oak_log"), PALE = named("stripped_spruce_log"), SHINGLE = named("spruce_planks"), DARK = named("dark_oak_planks"), PAPER = named("white_terracotta"), GLOW = named("shroomlight"),
            MOSS = named("moss_block"), PODZOL = Blocks.PODZOL.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState();
    private static final BlockState[] FOOT = {named("mossy_cobblestone"), named("mossy_cobblestone"), named("cobblestone"), named("mossy_stone_bricks"), named("stone")};
    private static final BlockState[] HEMS = {Kigume.PAINTED, Kigume.PAINTED, named("red_terracotta"), named("cyan_terracotta"), named("yellow_terracotta"), PAPER};
    private static final String[] CROPS = {"potatoes", "beetroots", "wheat", "sweet_berry_bush"};

    private final Kigume two;
    private final double way, half;
    private final List<double[]> posts = new ArrayList<>();

    TwinCity(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, seed, gloom, noise, decay, land);
        two = new Kigume(x, z, seed, gloom, noise, decay, eased(), mounts);
        heart = two;
        kingdom = Kigume.WHOSE;
        stone = two.stone;
        way = two.way;
        half = two.half;
        RandomSource r = RandomSource.create(seed ^ 0x5457494E43495459L);
        double wide = 203 + 14 * r.nextDouble();
        reachOut(146, a -> half * Math.abs(Math.cos(a - way)) + Math.sqrt(wide * wide - Math.pow(half * Math.sin(a - way), 2)));
        streets();
        walls(r);
        market((px, pz) -> u(px, pz) < -14 && !garden(px, pz), new String[]{"green", "white", "red", "cyan", "yellow"}, new String[]{"taiga", "taiga", "snow", "plains"}, named("spruce_fence"));
        plots(r);
        gardens();
        life(r);
    }

    // The plan ----------------------------------------------------------------------------------

    private double u(double px, double pz) { return two.u(px, pz); }
    /** Whether a place is in the half that was given back. */
    private boolean wild(double px, double pz) { return u(px, pz) > 6 * noise.at(px, pz, 18, 830); }
    /** Out from the middle of whichever half it is in. */
    private double[] round(int side, double a, double d) { return two.at(side * half + side * d * Math.cos(a), side * d * Math.sin(a)); }

    private void streets() {
        double end = rim(way);
        List<double[]> main = new ArrayList<>();
        for (double u = half + Kigume.EMPTY; u < end + 15; u += 8) main.add(two.at(u, 0));
        street(2.4, main.toArray(double[][]::new));
        for (int side = -1; side <= 1; side += 2) {
            // The same rings about both, so that they meet at the seam.
            for (double ring : RINGS) for (int k = 0; k < 150; k++) {
                double[] p = round(side, k * Math.PI / 75, ring), q = round(side, (k + 1) * Math.PI / 75, ring);
                if (path(p, side) && path(q, side)) street(1.5, p, q);
            }
            for (int k = -2; k <= 2; k++) {
                double a = k * 0.62;
                if (side > 0 && k == 0) continue;
                List<double[]> line = new ArrayList<>();
                for (double d = side < 0 ? Kigume.HALL + 4 : RINGS[0]; d < RINGS[4]; d += 6) { double[] p = round(side, a + 0.09 * Math.sin(d / 25), d); if (!path(p, side)) break; line.add(p); }
                if (line.size() > 1) street(k == 0 ? 2.2 : 1.5, line.toArray(double[][]::new));
            }
        }
    }
    private boolean path(double[] p, int side) { return side * u(p[0], p[1]) > -1 && in(p[0], p[1]) > 15 && two.pond(p[0], p[1]) < -4; }

    @Override protected boolean open(double px, double pz) { return two.pond(px, pz) < -6 && two.fromHall(px, pz) > 53 && two.fromEmpty(px, pz) > Kigume.EMPTY + 9 && (Math.abs(two.v(px, pz)) > 15 || Math.abs(u(px, pz)) > half); }

    // Walls -------------------------------------------------------------------------------------

    private void walls(RandomSource r) {
        double shoulder = 1.02 + 0.12 * r.nextDouble();
        for (double off : new double[]{Math.PI, shoulder, -shoulder, Math.PI - shoulder, Math.PI + shoulder}) {
            double a = way + off, wide = 8.8 + 1.4 * r.nextDouble(), whole = Math.abs(off) > 1.5 ? 1 : 0.3 + 0.35 * r.nextDouble();
            double[] p = at(a, rim(a));
            int foot = floor(p[0], p[1]), high = 13 + r.nextInt(5);
            posts.add(new double[]{p[0], p[1], wide});
            part("fort", p[0], p[1], wide + 6, foot + high + 9, w -> { drum(w, p[0], p[1], foot, wide, high, 0.62, a + Math.PI, a + Math.PI + 4 / wide, whole); hood(w, p[0], p[1], foot + high - 5, wide - 0.6, wide + 3.6, 5, 9, whole); });
            marks.putIfAbsent("fort", new int[]{(int) Math.floor(p[0]), foot + high + 1, (int) Math.floor(p[1])});
        }
        double d = rim(way);
        double[] g = at(way, d), in = at(way, d - 6);
        part("gate", g[0], g[1], 20, floor(g[0], g[1]) + 26, w -> gate(w, d));
        marks.put("gate", new int[]{(int) Math.floor(in[0]), floor(in[0], in[1]) + 1, (int) Math.floor(in[1])});
        double[] stand = along(way, 24);
        for (int k = 0; k < stand.length; k++) {
            double a = stand[k], span = Math.IEEEremainder(stand[(k + 1) % stand.length] - a, 2 * Math.PI), b = a + span;
            double[] p = at(a, rim(a)), q = at(b, rim(b)), m = at(a + span / 2, rim(a + span / 2));
            part("wall", m[0], m[1], Math.hypot(p[0] - q[0], p[1] - q[1]) / 2 + 7, (int) Math.max(eased().applyAsDouble(p[0], p[1]), eased().applyAsDouble(q[0], q[1])) + 16, w -> stakes(w.pile(), a, span));
        }
    }

    /** Two rows of timbers that lean against each other's way on a foot of stone, under a cap of shingle. */
    private void stakes(Masonry pile, double from, double span) {
        double length = Math.abs(span) * rim(from + span / 2);
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = 0; t <= 1; t += 0.4 / length) for (double off = -4; off <= 4; off += 0.5) {
            double a = from + span * t;
            double[] p = at(a, rim(a) - off);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            if (!done.add((long) px << 32 ^ pz & 0xFFFFFFFFL)) continue;
            double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), here = Math.atan2(cz - z - 0.5, cx - x - 0.5), run = here * 230;
            if (way(cx, cz) < 1 || posts.stream().anyMatch(o -> Math.hypot(cx - o[0], cz - o[1]) < o[2] - 0.6)) continue;
            int foot = dug(px, pz), level = (int) Math.round(eased().applyAsDouble(at(here, rim(here))[0], at(here, rim(here))[1]));
            boolean wild = u(cx, cz) > 0;
            double left = noise.even(cx, cz, 26, 831), stands = wild && left < 0.62 ? 12 * (0.12 + 0.9 * left) : 99;
            stands += 4 * (noise.even(cx, cz, 5, 832) - 0.5);
            for (int y = Math.min(foot, level) - 2; y <= level + 13; y++) {
                double up = y - level;
                BlockState state = null;
                if (up <= 2) { if (Math.abs(in) < 2.3 - 0.2 * Math.max(0, up)) state = wall(px, y, pz); }
                else if (up > stands) break;
                else if (up <= 11) {
                    double lay = in > 0 ? run + 0.55 * up : run - 0.55 * up;
                    if (Math.abs(in) < 1.7 && Math.abs(Math.IEEEremainder(lay, 3.6)) < 1.25) state = in > 0 ? LOG : noise.hash((long) Math.rint(lay / 3.6), 5, 833) < 0.5 ? PALE : LOG;
                }
                if (up >= 9 && stands > 20 && Math.abs(in) < 3.6 - 1.1 * (up - 9) && Math.abs(in) > 2.2 - 1.1 * (up - 9) && (!wild || noise.even(px, pz, 4, 834) < 0.68)) state = noise.even(px, pz + y, 5, 835) > (wild ? 0.6 : 0.85) ? MOSS : SHINGLE;
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** Two of the great logs, crossed over the road, with a skirt of shingle where they lock. */
    private void gate(Work w, double d) {
        int foot = floor(at(way, d)[0], at(way, d)[1]);
        for (int row = 0; row < 2; row++) for (int side = -1; side <= 1; side += 2) {
            double u = d + (row == 0 ? 1.8 : -1.8) + side * 0.9;
            double[] a = two.at(u, side * 9), b = two.at(u, -side * (row == 0 ? 6 : 3));
            Kigume.tube(w.pile(), new double[]{a[0], foot - 1, a[1]}, new double[]{b[0], foot + (row == 0 ? 23 : 18), b[1]}, 1.6, row == 0 ? LOG : PALE, true);
        }
        for (int side = -1; side <= 1; side += 2) {
            double[] p = two.at(d - 8, side * 5);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            Guards.flag(w.pile(), px, dug(px, pz) + 1, pz, 3, colors(), facing(way));
            double[] q = two.at(d - 14, side * 4.4);
            int qx = (int) Math.floor(q[0]), qz = (int) Math.floor(q[1]);
            Kigume.lantern(w.pile(), qx, dug(qx, qz) + 1, qz, side == 1);
        }
        double[] p = two.at(d - 15, 0);
        int[] c = {(int) Math.floor(p[0]), (int) Math.floor(p[1])};
        keepers(w.pile(), c, dug(c[0], c[1]) + 1, 4 + w.r().nextInt(2), 2, new int[]{3, 1, 1, 0});
    }

    /** A ring of shingle hung about something round. */
    private void hood(Work w, double cx, double cz, int foot, double top, double hem, int high, int scales, double whole) {
        int reach = (int) hem + 1;
        for (int px = (int) cx - reach; px <= cx + reach; px++) for (int pz = (int) cz - reach; pz <= cz + reach; pz++) {
            double q = Math.hypot(px + 0.5 - cx, pz + 0.5 - cz), a = Math.atan2(pz + 0.5 - cz, px + 0.5 - cx), da = Math.abs(Math.cos(a * scales / 2));
            for (int up = 0; up <= high; up++) {
                double t = (double) up / high, out = hem + (top - hem) * Math.pow(t, 0.8) - 1.2 * (1 - da);
                if (q > out || q < out - 1.6 || up == 0 && da < 0.45 || wear(px, foot, pz) > 0.35 + 0.5 * whole) continue;
                BlockState there = w.pile().get(px, foot + up, pz);
                if (there == null) w.pile().put(px, foot + up, pz, roof(px, foot + up, pz));
            }
        }
    }
    private BlockState roof(int px, int y, int pz) { return noise.even(px + 0.3 * y, pz, 5, 836) > 0.88 ? MOSS : noise.hash(px * 5L + y, pz, 837) < 0.22 ? DARK : SHINGLE; }

    // Buildings ---------------------------------------------------------------------------------

    private void plots(RandomSource r) {
        String[] works = {"joiners' yard", "hall of plans", "joiners' yard", "shingle loft", "boat shed", "smokehouse", "shingle loft", "inn", "smokehouse", "boat shed", "inn", "tea house"};
        for (String of : works) {
            double a = of.equals("shingle loft") ? 6.4 : of.equals("hall of plans") ? 12 : 9, b = of.equals("shingle loft") ? 6.4 : of.equals("hall of plans") ? 8.5 : 6.4;
            for (int tries = 0; tries < 120; tries++) if (beside(r, -1, r.nextInt(3), of, a, b, 1)) break;
        }
        for (int n = 0; n < 1300; n++) beside(r, -1, r.nextInt(5), "home", 5 + 1.6 * r.nextDouble(), 4.6 + r.nextDouble(), 1);
        // The other half has the same houses, as far as they are left; near the seam they were being raised again.
        for (int n = 0; n < 900; n++) beside(r, 1, r.nextInt(5), "footing", 5 + 1.6 * r.nextDouble(), 4.6 + r.nextDouble(), r.nextDouble());
        for (Lot o : lots) {
            if (sold(o)) continue;
            boolean frame = o.of().equals("footing") && u(o.x(), o.z()) < 34 + 26 * o.whole();
            double wide = 1.45 * Math.max(o.a(), o.b()) + 2;
            part(frame ? "frame" : o.of(), o.x(), o.z(), wide, o.floor() + (o.of().equals("shingle loft") ? 26 : 19), w -> { if (o.of().equals("footing")) footing(w, o, frame); else house(w, o); });
            if (!o.of().equals("home") && !o.of().equals("footing")) marks.putIfAbsent(o.of(), new int[]{(int) Math.floor(o.x() + (o.b() + 2) * Math.cos(o.door())), o.floor() + 1, (int) Math.floor(o.z() + (o.b() + 2) * Math.sin(o.door()))});
        }
        lots.stream().filter(o -> o.of().equals("home")).limit(3).forEach(o -> marks.put("home " + marks.size(), new int[]{(int) Math.floor(o.x()), o.floor() + 1, (int) Math.floor(o.z())}));
        patrols(r, 60, 200);
    }

    /** Takes a plot by one of the rings, with its door to it. The outer gardens are left free. */
    private boolean beside(RandomSource r, int side, int n, String of, double a, double b, double whole) {
        double ring = RINGS[n], t = (r.nextDouble() - 0.5) * 2 * Math.PI;
        int out = r.nextBoolean() ? 1 : -1;
        double d = ring + out * (b + 3.6 + 1.2 * r.nextDouble());
        double[] p = round(side, t, d);
        if (side * u(p[0], p[1]) < 7 || garden(p[0], p[1])) return false;
        double from = Math.atan2(p[1] - two.at(side * half, 0)[1], p[0] - two.at(side * half, 0)[0]);
        return settle(new Lot(of, p[0], p[1], floor(p[0], p[1]), a, b, from + Math.PI / 2 + (r.nextDouble() - 0.5) * 0.2, out > 0 ? from + Math.PI : from, Math.min(1, whole)), 2.2, 9);
    }

    @Override protected double road() { return way; }
    @Override protected BlockState wall(int px, int y, int pz) { return FOOT[(int) (noise.hash(px * 7L + y, pz * 3L - y, 838) * FOOT.length)]; }
    @Override protected BlockState paving(int px, int pz) { return noise.hash(px, pz, 839) < 0.8 ? SHINGLE : DARK; }
    @Override protected BlockState band() { return PALE; }
    @Override protected BlockState crest() { return PALE; }
    @Override protected Guards.Colors colors() { return Kigume.WHOSE.colors; }
    @Override protected void keepers(Masonry pile, int[] at, int y, int all, int atOnce, int[] weights) { Kigume.WHOSE.keepers(pile, at[0], y, at[1], all, atOnce, weights); }
    @Override protected String heap(Lot o) { return switch (o.of()) { case "inn", "smokehouse" -> "kitchen"; default -> null; }; }

    /** A round house of posts and paper under two or three skirts of shingle, drawn in to an eye for the smoke. */
    private void house(Work w, Lot o) {
        double least = Math.min(o.a(), o.b());
        boolean loft = o.of().equals("shingle loft"), yard = o.of().equals("joiners' yard") || o.of().equals("boat shed");
        int tiers = loft ? 4 : o.of().equals("home") ? 2 : 3, eave = 4, step = 4, f = o.floor(), reach = (int) (1.35 * o.reach()) + 2, beams = Math.max(7, (int) (1.5 * o.reach()));
        double high = eave + step * tiers + 1;
        BlockState dyed = HEMS[w.r().nextInt(HEMS.length)];
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double cx = px + 0.5, cz = pz + 0.5, u = o.along(cx, cz), v = o.across(cx, cz), k = Math.hypot(u / o.a(), v / o.b()), a = Math.atan2(v / o.b(), u / o.a()), edge = 1.2 / least;
            double to = Math.cos(o.turn() - o.door()) * u + Math.cos(o.turn() + Math.PI / 2 - o.door()) * v, side = Math.abs(-Math.sin(o.turn() - o.door()) * u - Math.sin(o.turn() + Math.PI / 2 - o.door()) * v);
            double stands = 99;
            if (k <= 1) for (int y = Math.min(dug(px, pz), f) - 1; y <= f; y++) w.pile().put(px, y, pz, y == f && k < 1 - edge ? paving(px, pz) : wall(px, y, pz));
            double bar = Math.abs(Math.IEEEremainder(a * beams / (2 * Math.PI), 1));
            for (int up = 1; up <= high; up++) {
                BlockState state = null;
                if (k <= 1 && k > 1 - edge && up <= eave + 1) {
                    boolean door = to > 0 && side < 1.7 && up <= 3;
                    state = door ? AIR : bar < 0.5 * 1.2 * beams / (2 * Math.PI * least) ? LOG : yard ? null : up == 1 || up == eave ? PALE : up == 3 && noise.hash((int) (a * beams / (2 * Math.PI) + 90), o.floor(), 840) < 0.35 ? GLOW : PAPER;
                }
                // Each skirt overhangs the one below it by a little.
                for (int i = 0; i < tiers && state == null; i++) {
                    double from = eave - 1 + step * i, t = (up - from) / (step + 1.6);
                    if (t < 0 || t > 1) continue;
                    double hem = 1.36 * Math.pow(1 - (double) i / (tiers + 0.35), 0.85), top = 1.36 * Math.pow(1 - (i + 1.0) / (tiers + 0.35), 0.85) - 0.1, scale = Math.abs(Math.cos(a * (4 - (i & 1) * 0.5) + i));
                    double out = hem + (Math.max(0.16, top) - hem) * Math.pow(t, 0.75) - 0.12 * (1 - scale);
                    if (k <= out && k > out - 1.75 / least && !(t < 0.15 && scale < 0.4)) state = t < 0.2 && i == 0 || t < 0.16 ? dyed : roof(px, f + up, pz);
                }
                if (state == null || up > stands && state != AIR || up > eave && o.whole() < 0.75 && noise.even(px, pz + up, 4, 841) > 0.45 + 0.5 * o.whole()) { if (k < 1 - edge && up <= 4) w.pile().put(px, f + up, pz, AIR); continue; }
                w.pile().put(px, f + up, pz, state);
            }
        }
        furnish(w, o);
        people(w, o);
    }

    private void furnish(Work w, Lot o) {
        int y = o.floor() + 1;
        double back = Math.cos(o.turn() + Math.PI / 2 - o.door()) > 0 ? -1 : 1, a = 0.62 * o.a(), b = 0.52 * o.b() * back;
        RandomSource r = w.r();
        BlockState lying = PALE.setValue(BlockStateProperties.AXIS, Math.abs(Math.cos(o.turn())) > 0.7 ? Direction.Axis.X : Direction.Axis.Z);
        switch (o.of()) {
            case "joiners' yard" -> {
                for (int k = -3; k <= 3; k++) { set(w, spot(o, k, b), y, lying); if (r.nextInt(3) > 0) set(w, spot(o, k, b), y + 1, lying); }
                set(w, spot(o, a, 0), y, named("stonecutter")); set(w, spot(o, -a, 0), y, named("crafting_table")); set(w, spot(o, 0, 0), y, named("fletching_table"));
                if (o.whole() > 0.6) keepers(w.pile(), spot(o, 2, -0.3 * b), y, 3, 1, new int[]{3, 1, 0, 0});
                full(w, spot(o, a, b * 0.6), y);
            }
            case "hall of plans" -> {
                for (int k = -3; k <= 3; k++) { set(w, spot(o, k * 1.6, b), y, named("bookshelf")); if (r.nextInt(3) > 0) set(w, spot(o, k * 1.6, b), y + 1, named("bookshelf")); }
                for (int k = -1; k <= 1; k++) set(w, spot(o, k * 3.4, 0), y, named(k == 0 ? "cartography_table" : "lectern"));
                set(w, spot(o, a, 0), y, GLOW);
                int[] p = spot(o, -a, 0);
                if (free(w, p, y)) chest(w.pile(), r, p[0], y, p[1], "store");
                keepers(w.pile(), spot(o, 1, -0.4 * b), y, 1, 1, new int[]{0, 0, 1, 0});
            }
            case "shingle loft" -> { for (int k = 0; k < 14; k++) { int[] p = spot(o, (r.nextDouble() - 0.5) * 7, (r.nextDouble() - 0.5) * 6); BlockState pile = named(r.nextInt(3) == 0 ? "dark_oak_slab" : "spruce_planks"); set(w, p, y, pile); if (pile == SHINGLE && r.nextInt(2) == 0) set(w, p, y + 1, named("spruce_slab")); } }
            case "boat shed" -> { for (int k = -4; k <= 4; k++) { double rib = 1.6 * Math.cos(k * 0.34); for (int s = -1; s <= 1; s += 2) set(w, spot(o, k, s * rib), y, k % 2 == 0 ? SHINGLE : named("spruce_slab")); set(w, spot(o, k, 0), y, named("spruce_slab")); } full(w, spot(o, 0, b), y); }
            case "smokehouse" -> { for (int k = -1; k <= 1; k++) { set(w, spot(o, k * 3, b * 0.3), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true)); set(w, spot(o, k * 2, b), y, k == 0 ? named("smoker") : BARREL); } full(w, spot(o, a, 0), y); }
            case "inn", "tea house" -> { for (int k = -1; k <= 1; k++) set(w, spot(o, k * 2.6, b), y, named(k == 0 ? "green_carpet" : "white_carpet")); set(w, spot(o, 0, 0), y, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true)); set(w, spot(o, a, 0), y, Blocks.CAULDRON.defaultBlockState()); full(w, spot(o, -a, 0), y); }
            default -> {
                set(w, spot(o, 0, 0), y, r.nextInt(3) == 0 ? Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true) : named("moss_carpet"));
                if (r.nextInt(2) == 0) set(w, spot(o, a, b * 0.6), y, named(r.nextInt(3) == 0 ? "crafting_table" : "loom"));
                if (r.nextInt(2) == 0) set(w, spot(o, -a, b * 0.6), y, named("green_carpet"));
                if (r.nextInt(3) == 0) set(w, spot(o, 0, b), y, named(r.nextBoolean() ? "potted_fern" : "potted_spruce_sapling"));
                if (r.nextInt(16) == 0) full(w, spot(o, -a, 0), y);
            }
        }
    }
    /** Who lives there: a bed for each, and a trade where there is work. */
    private void people(Work w, Lot o) {
        RandomSource r = w.r();
        int y = o.floor() + 1, slept = 0, most = switch (o.of()) { case "inn" -> 4; case "home" -> 1 + r.nextInt(2); default -> 1; };
        for (int n = 0; n < 30 && slept < most; n++) if (Folk.bed(w.pile(), spot(o, (1.2 * r.nextDouble() - 0.6) * o.a(), (1.2 * r.nextDouble() - 0.6) * o.b()), y, o.turn() + (r.nextBoolean() ? Math.PI / 2 : 0), new String[]{"green", "white", "brown", "red"}[r.nextInt(4)])) slept++;
        String work = switch (o.of()) { case "joiners' yard" -> "toolsmith"; case "hall of plans" -> "cartographer"; case "shingle loft" -> "fletcher"; case "boat shed" -> "fisherman"; case "smokehouse" -> "butcher"; case "tea house" -> "farmer"; case "inn" -> "cleric"; default -> "none"; };
        for (int n = 0; n < slept; n++) if (n == 0 && !work.equals("none") || r.nextInt(5) < 2) for (int k = 0; k < 12; k++) {
            int[] p = spot(o, (r.nextDouble() - 0.5) * o.a(), (r.nextDouble() - 0.5) * o.b());
            if (!free(w, p, y) || !free(w, p, y + 1) && w.pile().solid(p[0], y + 1, p[1])) continue;
            w.pile().live(p[0], y, p[1], Folk.villager(r, "taiga", n == 0 ? work : "none", n > 0 && r.nextInt(3) == 0));
            break;
        }
        // A stone lantern at the door.
        int dx = (int) Math.floor(o.x() + (o.b() * 1.36 + 1) * Math.cos(o.door()) - 2.6 * Math.sin(o.door())), dz = (int) Math.floor(o.z() + (o.b() * 1.36 + 1) * Math.sin(o.door()) + 2.6 * Math.cos(o.door()));
        if (way(dx, dz) > 0.5 && w.pile().get(dx, dug(dx, dz) + 1, dz) == null && w.pile().get(dx, dug(dx, dz) + 2, dz) == null) Kigume.lantern(w.pile(), dx, dug(dx, dz) + 1, dz, true);
    }
    /** Golems and cats in the lanes of the living half. */
    private void life(RandomSource r) {
        for (int n = 0, put = 0; n < 600 && put < 11; n++) {
            double[] p = round(-1, r.nextDouble() * 2 * Math.PI, 45 + 130 * r.nextDouble());
            if (way(p[0], p[1]) > -0.6 || in(p[0], p[1]) < 14 || u(p[0], p[1]) > -10) continue;
            String kind = put++ < 4 ? "iron_golem" : "cat";
            part("animal", p[0], p[1], 2, floor(p[0], p[1]) + 5, w -> { int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]); w.pile().live(px, dug(px, pz) + 1, pz, being(kind, w.r())); });
        }
    }
    private void full(Work w, int[] p, int y) { if (free(w, p, y)) store(w.pile(), w.r(), p[0], y, p[1], BARREL, "barrel", "elysium_atlas:chests/court/store"); }

    /** What a house leaves when it is moved: its ring of stones. Or, by the seam, new posts and rafters on it that nobody roofed. */
    private void footing(Work w, Lot o, boolean frame) {
        double least = Math.min(o.a(), o.b());
        int reach = (int) o.reach() + 1, f = o.floor();
        for (int px = (int) o.x() - reach; px <= o.x() + reach; px++) for (int pz = (int) o.z() - reach; pz <= o.z() + reach; pz++) {
            double k = Math.hypot(o.along(px + 0.5, pz + 0.5) / o.a(), o.across(px + 0.5, pz + 0.5) / o.b());
            if (k > 1) continue;
            if (k > 1 - 1.3 / least) { if (frame || noise.even(px, pz, 3, 842) < 0.62) for (int y = Math.min(f, dug(px, pz)); y <= f + (frame || noise.hash(px, pz, 843) > 0.7 ? 1 : 0); y++) w.pile().put(px, y, pz, wall(px, y, pz)); }
            else if (frame && noise.hash(px, pz, 844) < 0.5) w.pile().put(px, f, pz, SHINGLE);
        }
        if (!frame) return;
        int posts = 7 + w.r().nextInt(3);
        for (int n = 0; n < posts; n++) {
            double t = 2 * Math.PI * n / posts;
            int[] p = spot(o, 0.9 * o.a() * Math.cos(t), 0.9 * o.b() * Math.sin(t)), q = spot(o, 0.12 * o.a() * Math.cos(t), 0.12 * o.b() * Math.sin(t));
            if (w.r().nextInt(6) == 0) continue;
            for (int y = f + 1; y <= f + 5; y++) w.pile().put(p[0], y, p[1], PALE);
            if (n % 2 == 0 || o.whole() > 0.5) Kigume.tube(w.pile(), new double[]{p[0] + 0.5, f + 5.5, p[1] + 0.5}, new double[]{q[0] + 0.5, f + 12.5, q[1] + 0.5}, 0.8, PALE, false);
        }
        int[] p = spot(o, 0.2 * o.a(), 0);
        if (w.r().nextInt(3) == 0) for (int k = 0; k < 4; k++) set(w, new int[]{p[0] + k - 2, p[1]}, f + 1, PALE.setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
    }

    // Gardens and forest ------------------------------------------------------------------------

    /** The far side of either half, between two rings, was dug. */
    private boolean garden(double px, double pz) {
        double u = u(px, pz), v = two.v(px, pz);
        int side = u < 0 ? -1 : 1;
        double d = Math.hypot(u - side * half, v), a = Math.atan2(v, side * (u - side * half));
        return Math.abs(a) < 1.15 && d > RINGS[2] + 4 && d < RINGS[3] - 4 || Math.abs(a) < 0.8 && d > RINGS[3] + 4 && d < RINGS[4] - 4;
    }
    private int bed(double cx, double cz) {
        if (!garden(cx, cz) || in(cx, cz) < 11 || way(cx, cz) < 2) return -1;
        for (Lot o : lotsBy((int) Math.floor(cx), (int) Math.floor(cz))) if (o.outside(cx, cz) < 3) return -1;
        int side = u(cx, cz) < 0 ? -1 : 1;
        double a = Math.atan2(two.v(cx, cz), side * (u(cx, cz) - side * half)), k = a * RINGS[3] / 7 + 0.3 * noise.at(cx, cz, 20, 845);
        return Math.abs(k - Math.rint(k)) > 0.41 ? -1 : 500 + (int) Math.rint(k);
    }
    private void gardens() {
        int size = 28;
        for (int i = -WIDE; i < WIDE; i += size) for (int j = -WIDE; j < WIDE; j += size) {
            int px0 = x + i, pz0 = z + j;
            double mx = px0 + size / 2.0, mz = pz0 + size / 2.0;
            boolean any = false;
            for (int k = 0; k < 16 && !any; k++) any = bed(px0 + 2 + k % 4 * 8, pz0 + 2 + k / 4 * 8) >= 0;
            if (any) part("field", mx, mz, size * 0.72, floor(mx, mz) + 12, w -> grown(w, px0, pz0, size));
            // A few of the oldest trees are its own; the country's fill in between.
            RandomSource r = RandomSource.create(seed ^ (px0 * 31L + pz0) * 0x9E3779B97F4A7C15L);
            double tx = px0 + size * r.nextDouble(), tz = pz0 + size * r.nextDouble();
            boolean wild = u(mx, mz) > 20;
            if (r.nextDouble() < (wild ? 0.45 : 0.07) && in(tx, tz) > 13 && way(tx, tz) > 6 && open(tx, tz) && lotsNear(tx, tz, 5)) {
                double tall = 34 + 30 * r.nextDouble(), wide = 1.5 + r.nextDouble();
                part("old tree", tx, tz, 3 + 0.13 * tall, floor(tx, tz) + (int) tall + 6, w -> two.giant(w.pile(), w.r(), tx, tz, tall, wide));
            }
        }
    }
    private boolean lotsNear(double px, double pz, double off) { return lotsBy((int) Math.floor(px), (int) Math.floor(pz)).stream().noneMatch(o -> o.outside(px, pz) < off); }
    private void grown(Work w, int px0, int pz0, int size) {
        for (int px = px0; px < px0 + size; px++) for (int pz = pz0; pz < pz0 + size; pz++) {
            int bed = bed(px + 0.5, pz + 0.5);
            if (bed < 0) continue;
            BlockState on = cover(px, pz);
            double one = noise.hash(px, pz, 846);
            boolean wild = u(px, pz) > 0;
            if (on == null || !on.is(Blocks.FARMLAND)) { if (one < 0.3) w.pile().put(px, dug(px, pz) + 1, pz, named(one < 0.15 ? "fern" : "short_grass")); continue; }
            BlockState crop = named(CROPS[Math.floorMod(bed + (wild ? 3 : 0), CROPS.length)]);
            if (crop.is(Blocks.SWEET_BERRY_BUSH)) crop = crop.setValue(BlockStateProperties.AGE_3, 1 + (int) (2.9 * one));
            else if (crop.is(Blocks.BEETROOTS)) crop = crop.setValue(BlockStateProperties.AGE_3, Math.min(3, (int) (1 + 3 * one)));
            else crop = crop.setValue(BlockStateProperties.AGE_7, Math.min(7, (int) (3 + 6 * one)));
            w.pile().put(px, dug(px, pz) + 1, pz, crop);
        }
    }

    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz);
        if (in < -4) {
            // It keeps back from the road before the gate.
            double off = Math.abs(two.v(cx, cz)), past = u(cx, cz) - rim(way);
            double road = past > -20 ? Math.max((off - 9 - 3 * noise.at(cx, cz, 13, 847)) / 9, (past - 30) / 16) : 1;
            return Math.clamp(Math.min(road, (-in - 6) / 14), 0, 1);
        }
        double u = u(cx, cz);
        if (u < 4 || in < 6) return 0;
        // The forest has come back through the empty half, but not yet over its streets and stones.
        return lotsNear(cx, cz, 4) ? 0.85 * Math.clamp((u - 4) / 40, 0, 1) * Math.clamp((way(cx, cz) - 3) / 4, 0, 1) * two.trees(px, pz) * (garden(cx, cz) ? 0.4 : 1) : 0;
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), mix = 0.55 * noise.even(px, pz, 6, 848) + 0.45 * noise.hash(px, pz, 849), w = way(cx, cz);
        if (in < -8 && w >= 0) return null;
        boolean wild = wild(cx, cz);
        if (w < 0) return wild ? mix < 0.3 ? FOOT[0] : mix < 0.55 ? GRAVEL : mix < 0.8 ? MOSS : PODZOL : mix < 0.3 ? SHINGLE : mix < 0.62 ? GRAVEL : mix < 0.78 ? FOOT[2] : DIRT;
        BlockState own = two.cover(px, pz);
        if (own != null) return own;
        if (bed(cx, cz) >= 0) return mix < (wild ? 0.3 : 0.6) ? Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7) : null;
        return wild ? mix < 0.36 ? MOSS : mix < 0.6 ? PODZOL : null : w < 2.5 && mix < 0.4 ? DIRT : mix < 0.22 ? MOSS : mix > 0.78 ? PODZOL : null;
    }
}
