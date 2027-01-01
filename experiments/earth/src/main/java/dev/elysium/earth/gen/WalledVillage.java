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
 *
 * <p>Or, rarely, not left: then the wall is whole, fires burn, there are stalls on the market and people in the houses, though
 * fewer than there once were, and some houses have been let go.
 */
final class WalledVillage extends Ruin {
    static final int WIDE = 116;
    private static final BlockState PATH = Blocks.DIRT_PATH.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState();

    private final double size, turn;
    /** The two gates as directions from the middle. */
    private final double[] gates;
    private final double[][] street;
    private final double[] tower;
    private final List<Cottage> houses = new ArrayList<>();
    private final int gateHigh, wallHigh, posts;

    /** @param toward the direction of the castle, in radians */
    WalledVillage(int x, int z, double toward, long seed, double gloom, boolean lived, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, gloom, lived, noise, decay, land);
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
        work(r);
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
            for (Cottage h : houses) fits &= Math.abs(h.x() - hx) > (h.alongX() ? h.length() : h.half()) + (alongX ? length : half) + 3 || Math.abs(h.z() - hz) > (h.alongX() ? h.half() : h.length()) + (alongX ? half : length) + 3;
            if (!fits) continue;
            double whole = lived ? r.nextDouble() < 0.16 ? 0.12 : 1 : Math.clamp(0.15 + 0.9 * r.nextDouble() - 0.25 * gloom, 0, 1);
            // The door looks to whichever street is nearer.
            int door = alongX ? near(hx, hz + half + 3) < near(hx, hz - half - 3) ? 1 : -1 : near(hx + half + 3, hz) < near(hx - half - 3, hz) ? 1 : -1;
            houses.add(new Cottage(hx, hz, (int) Math.round(eased(hx, hz)), length, half, alongX, r.nextBoolean() ? 1 : -1, 3 + r.nextInt(3), whole, door, Trade.HOME));
        }
    }

    /** What each house was for: the inn is the largest, and the town cannot do without the first few trades. */
    private void work(RandomSource r) {
        if (houses.isEmpty()) return;
        int inn = 0;
        while (lived && inn < houses.size() - 1 && houses.get(inn).whole() < 1) inn++;
        for (int i = inn + 1; i < houses.size(); i++) if ((!lived || houses.get(i).whole() == 1) && houses.get(i).length() * houses.get(i).half() > houses.get(inn).length() * houses.get(inn).half()) inn = i;
        List<Trade> rest = new ArrayList<>(List.of(Trade.WEAVER, Trade.COOPER, Trade.BREWER, Trade.APOTHECARY, Trade.CHANDLER, Trade.FLETCHER, Trade.MASON, Trade.SCRIBE));
        java.util.Collections.shuffle(rest, new java.util.Random(r.nextLong()));
        rest.addAll(0, List.of(Trade.SMITH, Trade.BAKER));
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < houses.size(); i++) if (i != inn && (!lived || houses.get(i).whole() == 1)) order.add(i);
        java.util.Collections.shuffle(order, new java.util.Random(r.nextLong()));
        houses.set(inn, houses.get(inn).as(Trade.INN));
        for (int n = 0; n < order.size() && n < rest.size() && n < 2 + houses.size() * 0.55; n++) houses.set(order.get(n), houses.get(order.get(n)).as(rest.get(n)));
    }

    @Override boolean open(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (near(cx, cz) < 3.2 || in(cx, cz) < 4 || Math.hypot(cx - x, cz - z) < 13 || Math.hypot(cx - tower[0], cz - tower[1]) < 11) return false;
        for (Cottage h : houses) if (h.outside(cx, cz) < 0.6) return false;
        return true;
    }

    private double near(double px, double pz) { return Math.min(way(px, pz), lane(px, pz)); }

    /** The ground within, smoother than the hill was. */
    private double eased(double px, double pz) {
        double sum = 0;
        for (int i = 0; i < 9; i++) sum += land.applyAsDouble(px + 9 * (i % 3 - 1), pz + 9 * (i / 3 - 1));
        double t = Math.clamp((Math.hypot(px - x, pz - z) - 12) / 14, 0, 1);
        return base * (1 - t) + sum / 9 * t;
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz);
        if (in < -16) return natural;
        double t = Math.clamp((in + 16) / 14, 0, 1), h = natural * (1 - t) + eased(cx, cz) * t;
        return Math.round(Cottage.level(houses, cx, cz, h));
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz), mix = 0.6 * noise.even(px, pz, 5, 701) + 0.4 * noise.hash(px, pz, 702), d = Math.hypot(cx - x, cz - z);
        if (in < -14) return null;
        for (Cottage h : houses) { double off = h.outside(cx, cz); if (off < 0) return mix < 0.75 - 0.35 * decay.green() * (1 - h.whole()) ? paving(px, pz) : null; }
        if (d < 12.5) return mix < 0.8 - 0.3 * decay.green() ? Math.floorMod((int) d, 4) == 0 ? stone.trim() : paving(px, pz) : null;
        double way = Math.min(way(cx, cz) - 2.6, in > 0 ? lane(cx, cz) - 1.5 : 9);
        if (way < 0 && lived) return mix < 0.62 ? paving(px, pz) : mix < 0.7 ? GRAVEL : PATH;
        if (way < 0) return mix < 0.4 ? paving(px, pz) : mix < 0.7 ? GRAVEL : mix < 0.82 ? PATH : null;
        return in > 0 && mix < 0.06 + 0.35 * gloom ? Blocks.COARSE_DIRT.defaultBlockState() : null;
    }

    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = in(cx, cz);
        if (in < 0) return Math.clamp((-in - 8) / 14, 0, 1) * Math.clamp((way(cx, cz) - 5) / 7, 0, 1);
        if (in < 8 || Math.hypot(cx - x, cz - z) < 22 || way(cx, cz) < 6 || lane(cx, cz) < 4) return 0;
        for (Cottage h : houses) if (h.outside(cx, cz) < (lived ? 9 : 4)) return 0;
        return lived ? 0.15 : 0.5 * (1 - gloom);
    }

    @Override boolean covers(int px, int pz) { return in(px + 0.5, pz + 0.5) > -5; }
    @Override int summit() { return base + 75; }
    @Override String plan() {
        return (lived ? "people live here, " : "") + "village gloom " + (int) (100 * gloom) + " size " + (int) size + " houses " + houses.stream().map(h -> h.trade().name().toLowerCase()).toList() + " gates " + (int) Math.toDegrees(gates[0]) + " " + (int) Math.toDegrees(gates[1]) + " tower " + (int) tower[0] + " " + (int) tower[1] + " high " + (int) tower[3];
    }
    @Override protected boolean black(int px, int y, int pz) { return gloom > 0.6 && noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 15, 704) > 1.5 - 0.85 * gloom; }

    /** Rubbish heaps behind a few of the houses where a trade was followed: what each threw out. */
    @Override protected List<Buried> buried() {
        if (lived) return List.of();
        RandomSource r = RandomSource.create(seed ^ 0x46494E44L);
        List<Cottage> of = new ArrayList<>();
        for (Cottage h : houses) if (h.trade() != Trade.HOME) of.add(h);
        List<Buried> all = new ArrayList<>();
        for (int want = 3 + r.nextInt(3); all.size() < want && !of.isEmpty(); ) {
            Cottage h = of.remove(r.nextInt(of.size()));
            for (int tries = 0; tries < 12; tries++) {
                int back = -h.door() * (h.half() + 3 + r.nextInt(3)), side = r.nextInt(2 * h.length() - 3) - h.length() + 2;
                int px = h.x() + (h.alongX() ? side : back), pz = h.z() + (h.alongX() ? back : side);
                if (!open(px, pz)) continue;
                all.add(new Buried(px, dug(px, pz), pz, "heap/" + h.trade().heap()));
                break;
            }
        }
        return all;
    }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x574C4CL);
        Masonry pile = new Masonry(base);
        wall(pile);
        for (int i = 0; i < 2; i++) gate(pile, r, gates[i]);
        for (Cottage h : houses) h.build(this, pile, r);
        belfry(pile);
        cross(pile);
        for (Cottage h : houses) Trades.dress(this, pile, r, h, h.trade() != Trade.HOME && r.nextInt(3) == 0);
        List<int[]> risen = new ArrayList<>();
        if (gloom > 0.35) for (int i = 0; i < 1 + (int) (3 * gloom); i++) {
            double[] p = street[10 + r.nextInt(44)];
            int qx = (int) p[0], qz = (int) p[1];
            // One waking must not wake the next.
            if (Math.hypot(qx - x, qz - z) < 8 || risen.stream().anyMatch(o -> Math.hypot(o[0] - qx, o[1] - qz) < 18)) continue;
            risen.add(new int[]{qx, qz});
            dead(pile, r, qx, dug(qx, qz) + 1, qz, "zombie");
        }
        if (lived) { stalls(pile, r); lamps(pile); }
        ivy(pile, r);
        flags(pile);
        if (lived) {
            // Where the kingdom lives on, two of its soldiers keep the gate.
            if (kingdom != null && kingdom.lives && Folk.soldiers()) for (int i = 0; i < 2; i++) { double[] p = street[11 + 42 * i]; pile.live((int) p[0], dug((int) p[0], (int) p[1]) + 1, (int) p[1], kingdom.standing(i == 0 ? "fighter" : "archer")); }
            for (int i = 0; i < 2; i++) { double[] p = street[20 + 24 * i]; pile.live((int) p[0], dug((int) p[0], (int) p[1]) + 1, (int) p[1], being("iron_golem", r)); }
            for (int i = 0; i < 2 + r.nextInt(3); i++) { double[] p = street[14 + r.nextInt(36)]; pile.live((int) p[0], dug((int) p[0], (int) p[1]) + 1, (int) p[1], being("cat", r)); }
        }
        return pile.finish(this::dug);
    }

    private static final String[] CLOTH = {"red", "yellow", "orange", "brown", "green", "light_blue", "white"};

    /** Round stalls about the market, each a pole with a canopy of two colours over a counter, and something to sell. */
    private void stalls(Masonry pile, RandomSource r) {
        BlockState[] wares = {Blocks.HAY_BLOCK.defaultBlockState(), Blocks.MELON.defaultBlockState(), Blocks.PUMPKIN.defaultBlockState(), named("composter"), stone.carved(), named("honeycomb_block"), named("dried_kelp_block")};
        double from = r.nextDouble() * 2 * Math.PI;
        int most = 3 + r.nextInt(3), set = 0;
        for (int n = 0; n < 24 && set < most; n++) {
            double a = from + n * 2 * Math.PI / 24 * 5;
            int sx = (int) Math.floor(x + 10.5 * Math.cos(a)), sz = (int) Math.floor(z + 10.5 * Math.sin(a));
            boolean fits = way(sx, sz) > 5.4 && Math.hypot(sx - tower[0], sz - tower[1]) > tower[2] + 4;
            for (Cottage h : houses) fits &= h.outside(sx, sz) > 4.5;
            for (int k = 0; k < 9 && fits; k++) { BlockState there = pile.get(sx + 2 * (k % 3 - 1), dug(sx, sz) + 4, sz + 2 * (k / 3 - 1)); fits = there == null; }
            if (!fits) continue;
            set++;
            int foot = dug(sx, sz);
            BlockState one = named(CLOTH[r.nextInt(CLOTH.length)] + "_wool"), two = named(CLOTH[r.nextInt(CLOTH.length)] + "_wool"), ware = wares[r.nextInt(wares.length)];
            for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
                double d = Math.hypot(i, j), open = Math.atan2(z - sz, x - sx), b = Math.atan2(j, i);
                int px = sx + i, pz = sz + j;
                if (d < 3.3) {
                    int up = foot + (d < 1.1 ? 5 : 4);
                    pile.put(px, up, pz, Math.floorMod((int) Math.floor((b + Math.PI) / (Math.PI / 4)), 2) == 0 ? one : two);
                    for (int y = Math.min(foot, dug(px, pz)); y <= foot; y++) pile.put(px, y, pz, paving(px, pz));
                }
                if (d > 1.5 && d < 2.3 && Math.cos(b - open) > -0.3) {
                    pile.put(px, foot + 1, pz, Blocks.BARREL.defaultBlockState().setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.UP));
                    if (noise.hash(px, pz, 718) < 0.45) pile.put(px, foot + 2, pz, ware);
                }
            }
            for (int k = 1; k <= 4; k++) pile.put(sx, foot + k, sz, k == 3 ? Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState() : Blocks.SPRUCE_FENCE.defaultBlockState());
        }
    }

    /** Lanterns on posts along the ways, on the wall and in the towers: nobody here goes out in the dark. */
    private void lamps(Masonry pile) {
        double[] last = null;
        int side = 1;
        for (double[] p : street) if (last == null || Math.hypot(p[0] - last[0], p[1] - last[1]) > 11) {
            double a = last == null ? gates[0] + Math.PI : Math.atan2(p[1] - last[1], p[0] - last[0]);
            if (in(p[0], p[1]) > 5) post(pile, p[0] - 3.4 * side * Math.sin(a), p[1] + 3.4 * side * Math.cos(a));
            last = p; side = -side;
        }
        int n = (int) (2 * Math.PI * size * 0.58 / 12);
        for (int i = 0; i < n; i++) { double a = turn + i * 2 * Math.PI / n, d = rim(a) - 0.42 * size - 2.4; post(pile, x + d * Math.cos(a), z + d * Math.sin(a)); }
        n = (int) (2 * Math.PI * size / 9);
        for (int i = 0; i < n; i++) {
            double a = turn + (i + 0.5) * 2 * Math.PI / n;
            for (double d = rim(a) - 3; d < rim(a) + 3; d += 0.5) {
                int px = (int) Math.floor(x + d * Math.cos(a)), pz = (int) Math.floor(z + d * Math.sin(a)), top = (int) Math.round(eased(px, pz)) + wallHigh;
                if (pile.solid(px, top, pz) && !pile.solid(px, top + 1, pz)) { pile.put(px, top + 1, pz, Blocks.LANTERN.defaultBlockState()); break; }
            }
        }
        for (int i = 0; i < posts; i++) {
            double a = turn + i * 2 * Math.PI / posts, d = rim(a) + 1;
            int px = (int) Math.floor(x + d * Math.cos(a)), pz = (int) Math.floor(z + d * Math.sin(a)), foot = (int) Math.round(eased(px, pz));
            BlockState there = pile.get(px, foot + 1, pz);
            if (there != null && there.isAir() && pile.solid(px, foot, pz)) pile.put(px, foot + 1, pz, Blocks.LANTERN.defaultBlockState());
        }
        pile.put((int) Math.floor(tower[0]), (int) Math.round(eased(tower[0], tower[1])) + 1, (int) Math.floor(tower[1]), Blocks.LANTERN.defaultBlockState());
        new Glow(pile).fill();
    }

    /** How far the village's lights reach on its ground floor, to find the corners they leave dark and set a lantern there. */
    private final class Glow {
        private static final int HIGH = 66;
        final Masonry pile;
        final int half = (int) size + 12, wide = 2 * half + 1;
        final int[] foot = new int[wide * wide];
        final byte[] light;
        final int low;
        final it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue next = new it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue();

        Glow(Masonry pile) {
            this.pile = pile;
            int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE;
            for (int i = 0; i < foot.length; i++) { foot[i] = dug(x - half + i % wide, z - half + i / wide); if (in(x - half + i % wide, z - half + i / wide) > 0) { least = Math.min(least, foot[i]); most = Math.max(most, foot[i]); } }
            low = least - 1;
            light = new byte[wide * wide * (most - low + HIGH)];
            pile.each((px, y, pz, state) -> { if (state.getLightEmission() > 0) shine(px, y, pz, state.getLightEmission()); });
            spread();
        }

        private int at(int px, int y, int pz) {
            int i = px - x + half, j = pz - z + half, k = y - low;
            return i < 0 || j < 0 || k < 0 || i >= wide || j >= wide || k >= light.length / foot.length ? -1 : (k * wide + j) * wide + i;
        }

        private boolean open(int px, int y, int pz) {
            BlockState there = pile.get(px, y, pz);
            return there == null ? y > foot[(pz - z + half) * wide + px - x + half] : !there.isSolidRender();
        }

        private void shine(int px, int y, int pz, int much) { int i = at(px, y, pz); if (i >= 0 && light[i] < much) { light[i] = (byte) much; next.enqueue(i); } }

        private void spread() {
            while (!next.isEmpty()) {
                int i = next.dequeueInt(), much = light[i] - 1;
                if (much <= 0) continue;
                int px = x - half + i % wide, pz = z - half + i / wide % wide, y = low + i / (wide * wide);
                for (Direction d : Direction.values()) {
                    int qx = px + d.getStepX(), qy = y + d.getStepY(), qz = pz + d.getStepZ();
                    if (at(qx, qy, qz) >= 0 && open(qx, qy, qz)) shine(qx, qy, qz, much);
                }
            }
        }

        private boolean empty(int px, int y, int pz) { BlockState there = pile.get(px, y, pz); return there == null ? open(px, y, pz) : there.isAir(); }

        /** Whether one could stand here, on something a lantern could stand on too. */
        private boolean floor(int px, int y, int pz) {
            BlockState under = pile.get(px, y - 1, pz);
            return at(px, y, pz) >= 0 && empty(px, y, pz) && empty(px, y + 1, pz) && (under == null ? !open(px, y - 1, pz) : under.isSolidRender());
        }

        private int walls(int px, int y, int pz) {
            int n = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState by = pile.get(px + d.getStepX(), y, pz + d.getStepZ());
                if (by != null && by.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return -1;
                if (by != null && by.isSolidRender()) n++;
            }
            return n;
        }

        void fill() {
            for (int i = 0; i < foot.length; i++) {
                int k = (int) ((long) i * 7919 % foot.length), px = x - half + k % wide, pz = z - half + k / wide;
                if (in(px + 0.5, pz + 0.5) < 1) continue;
                for (int y = foot[k]; y <= foot[k] + 3; y++) if (floor(px, y, pz) && light[at(px, y, pz)] == 0) { set(px, y, pz); break; }
            }
            // Over their heads: nothing rises on a slab, so the roofs' steps are capped with them, and stone floors get a lantern.
            for (int i = 0; i < foot.length; i++) {
                int k = (int) ((long) i * 7919 % foot.length), px = x - half + k % wide, pz = z - half + k / wide;
                if (in(px + 0.5, pz + 0.5) < -6) continue;
                for (int y = foot[k] + 4; y < low + light.length / foot.length - 2; y++) if (floor(px, y, pz)) {
                    BlockState under = pile.get(px, y - 1, pz);
                    if (under == null) continue;
                    if (under.is(net.minecraft.tags.BlockTags.PLANKS) || under.is(net.minecraft.tags.BlockTags.LOGS))
                        pile.put(px, y, pz, (under.is(Blocks.SPRUCE_PLANKS) || under.is(Blocks.STRIPPED_SPRUCE_LOG) ? Blocks.SPRUCE_SLAB : Blocks.DARK_OAK_SLAB).defaultBlockState());
                    else if (light[at(px, y, pz)] == 0) { pile.put(px, y, pz, Blocks.LANTERN.defaultBlockState()); shine(px, y, pz, 15); spread(); }
                }
            }
        }

        /** A lantern by a wall near a dark place, or else a post. */
        private void set(int px, int y, int pz) {
            int most = 0, bx = 0, bz = 0;
            for (int i = -4; i <= 4; i++) for (int j = -4; j <= 4; j++) if (floor(px + i, y, pz + j) && light[at(px + i, y, pz + j)] <= 4 && reaches(px, y, pz, px + i, pz + j)) {
                int walls = walls(px + i, y, pz + j);
                if (walls > most) { most = walls; bx = px + i; bz = pz + j; }
            }
            if (most > 0) { pile.put(bx, y, bz, Blocks.LANTERN.defaultBlockState()); shine(bx, y, bz, 15); spread(); return; }
            for (int out = 0; out <= 4; out++) for (int i = -out; i <= out; i++) for (int j = -out; j <= out; j++) if (Math.max(Math.abs(i), Math.abs(j)) == out) {
                double qx = px + i + 0.5, qz = pz + j + 0.5;
                if (way(qx, qz) < 2.6 || lane(qx, qz) < 1.6 || !floor(px + i, y, pz + j)) continue;
                post(pile, qx, qz);
                int up = dug(px + i, pz + j) + 4;
                BlockState there = pile.get(px + i, up, pz + j);
                if (there != null && there.is(Blocks.LANTERN)) { shine(px + i, up, pz + j, 15); spread(); return; }
            }
        }

        /** Whether nothing stands between two places on one floor. */
        private boolean reaches(int px, int y, int pz, int qx, int qz) {
            int n = Math.max(Math.abs(qx - px), Math.abs(qz - pz));
            for (int k = 1; k < n; k++) if (!open(px + Math.round((qx - px) * k / (float) n), y, pz + Math.round((qz - pz) * k / (float) n))) return false;
            return true;
        }
    }

    private void post(Masonry pile, double cx, double cz) {
        int px = (int) Math.floor(cx), pz = (int) Math.floor(cz), foot = dug(px, pz);
        for (Cottage h : houses) if (h.outside(cx, cz) < 1.3) return;
        for (int k = 1; k <= 4; k++) { BlockState there = pile.get(px, foot + k, pz); if (there != null && !there.isAir()) return; }
        for (int k = 1; k <= 3; k++) pile.put(px, foot + k, pz, Blocks.SPRUCE_FENCE.defaultBlockState());
        pile.put(px, foot + 4, pz, Blocks.LANTERN.defaultBlockState());
        pile.put(px, foot, pz, stone.trim());
    }

    @Override protected List<int[]> flagged() {
        List<int[]> all = new ArrayList<>();
        for (double a : gates) { double d = rim(a) + 9; all.addAll(beside(new double[]{x + d * Math.cos(a), z + d * Math.sin(a)}, new double[]{x, z}, 0, 6)); }
        return all;
    }
    @Override int[] approach() { return new int[]{(int) street[0][0], (int) street[0][1]}; }
    /** The same before the other gate. */
    int[] beyond() { return new int[]{(int) street[64][0], (int) street[64][1]}; }
    @Override java.util.Map<String, int[]> landmarks() {
        var marks = new java.util.LinkedHashMap<String, int[]>();
        int fx = (int) street[64][0], fz = (int) street[64][1], tx = (int) Math.floor(tower[0]), tz = (int) Math.floor(tower[1]);
        marks.put("market", new int[]{x + 9, dug(x + 9, z) + 1, z});
        marks.put("far gate", new int[]{fx, dug(fx, fz) + 1, fz});
        marks.put("tower", new int[]{tx, (int) Math.round(eased(tower[0], tower[1])) + 1, tz});
        if (noise.hash(7, 0, 715) >= 0.4) marks.put("belfry", new int[]{tx, (int) Math.round(eased(tower[0], tower[1])) + (int) tower[3] - 8, tz});
        for (int i = 0; i < 3 && i < houses.size(); i++) marks.put("house " + i, new int[]{houses.get(i).x(), houses.get(i).floor() + 1, houses.get(i).z()});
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
            double stands = lived ? 99 : wallHigh * (0.45 + 1.5 * noise.even(px, pz, 24, 706)) + 2 * noise.at(px, pz, 3, 707), tall = lived ? 99 : up * (0.35 + 1.1 * noise.hash(number, 1, 706)) + 2 * noise.at(px, pz, 3, 708);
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
        double stands = gateHigh + (r.nextInt(3) == 0 && !lived ? -4 : 20);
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
        if (lived) {
            shut(pile, gx, gz, foot, Math.abs(c) >= Math.abs(s));
            // The room over the passage.
            for (int k = 9; k < 13; k++) { int px = (int) Math.floor(gx), pz = (int) Math.floor(gz); if (pile.solid(px, foot + k, pz) && !pile.solid(px, foot + k + 1, pz)) { pile.put(px, foot + k + 1, pz, Blocks.LANTERN.defaultBlockState()); break; } }
        }
    }

    /** Timber across the passage of a gate, with a pair of doors in it: people pass, the dead do not. */
    private void shut(Masonry pile, double gx, double gz, int foot, boolean across) {
        int mx = (int) Math.floor(gx), mz = (int) Math.floor(gz);
        for (int side = -1; side <= 1; side += 2) for (int n = side < 0 ? 0 : 1; n < 9; n++) {
            int px = across ? mx : mx + side * n, pz = across ? mz + side * n : mz;
            BlockState low = pile.get(px, foot + 1, pz);
            if (low == null || !low.isAir()) break;
            boolean door = n == (side < 0 ? 0 : 1);
            for (int k = 1; k < gateHigh; k++) {
                BlockState there = pile.get(px, foot + k, pz);
                if (there == null || !there.isAir()) break;
                pile.put(px, foot + k, pz, n % 3 == 2 || k == 3 ? Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, k == 3 && n % 3 != 2 ? across ? Direction.Axis.Z : Direction.Axis.X : Direction.Axis.Y) : Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
            pile.put(px, foot, pz, stone.trim());
            if (door) for (int k = 1; k <= 2; k++) pile.put(px, foot + k, pz, Blocks.SPRUCE_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.FACING, across ? Direction.EAST : Direction.SOUTH)
                .setValue(net.minecraft.world.level.block.DoorBlock.HINGE, side < 0 == across ? net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT : net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT)
                .setValue(net.minecraft.world.level.block.DoorBlock.HALF, k == 1 ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        }
    }

    /** The bell tower on the market: round, banded, open arches at the top and a cone, the bell still hanging in some. */
    private void belfry(Masonry pile) {
        double radius = tower[2];
        int high = (int) tower[3], foot = (int) Math.round(eased(tower[0], tower[1])), n = (int) radius + 4;
        double lost = !lived && noise.hash(7, 0, 715) < 0.4 ? high * (0.5 + 0.35 * noise.hash(8, 0, 715)) : 1e9;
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
                if (dx == 0 && dz == 0 && k > 2) state = k == 3 && !lived ? Blocks.GILDED_BLACKSTONE.defaultBlockState() : stone.trim();
                if (state != null) pile.put(x + dx, foot + k, z + dz, state);
            }
        }
    }
}
