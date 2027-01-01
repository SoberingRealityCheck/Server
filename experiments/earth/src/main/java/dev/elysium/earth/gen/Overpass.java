package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The bridge that took one old highway over another, and what the after age made of it: whoever held it held both roads.
 * The decks lie on girders and rows of columns, and spans of them have come down on the road below. On a held one the
 * columns are walled up between with a great arch over each lower road, and the rooms beside them were stables and stores;
 * on the deck runs a street between two gatehouses, past a toll house, an inn and whoever lived off the travellers; and a
 * round tower stands at its side with a stair from the lower road to the upper one and on to a look-out.
 * Along the upper road (s) and across it (n), from the middle of the crossing.
 */
final class Overpass extends Perched {
    /** A deck: its middle and half its breadth across, where it starts and ends, and how high it lies at either end. */
    record Deck(double n, double half, double s0, double s1, double y0, double y1) {
        double y(double s) { return y0 + (y1 - y0) * Math.clamp((s - s0) / (s1 - s0), 0, 1); }
    }
    /** A road below: where it passes the middle, and half its breadth measured along the bridge. */
    record Under(double q, double half) {}

    private static final double WAY = 4.4;

    private final double cos, sin, skew;
    private final List<Deck> decks;
    private final List<Under> unders;
    /** Where columns stand under each deck, from bank to bank, and which of the spans between them fell. */
    private final double[][] stands;
    private final int[] fallen;
    final boolean held;
    // What was held: the decks from n0 to n1 as one, its street, and the houses to either side of that.
    private final double n0, n1, from, to;
    private Deck main;
    private final int hand;
    private final List<House> left = new ArrayList<>(), right = new ArrayList<>();
    // The tower.
    private double ts, tn, turret, doorTurn, wayDown;
    private int storey, foot, top;
    private boolean mirrored, roofed;
    private double loss;

    static Overpass over(int x, int z, double turn, double skew, List<Deck> decks, List<Under> unders, boolean held, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        double wide = 0;
        for (Deck d : decks) for (double s : new double[]{d.s0, d.s1}) wide = Math.max(wide, Math.hypot(s, Math.abs(d.n) + d.half));
        return new Overpass(x, z, (int) wide + (held ? 34 : 8), turn, skew, decks, unders, held, seed, gloom, noise, decay, land);
    }

    private Overpass(int x, int z, int wide, double turn, double skew, List<Deck> decks, List<Under> unders, boolean held, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, wide, seed, gloom, noise, decay, land);
        this.decks = decks; this.unders = unders; this.held = held; this.skew = skew;
        cos = Math.cos(turn); sin = Math.sin(turn);
        RandomSource r = RandomSource.create(seed ^ 0x4F564552L);
        r.nextInt(3);
        hand = r.nextBoolean() ? 1 : -1;
        stands = new double[decks.size()][]; fallen = new int[decks.size()];
        for (int i = 0; i < stands.length; i++) {
            stands[i] = columns(decks.get(i));
            fallen[i] = r.nextDouble() < 0.7 ? r.nextInt(stands[i].length - 1) : -1;
            // Mostly a long span over a road.
            if (fallen[i] >= 0 && r.nextInt(4) > 0) { double q = unders.get(r.nextInt(unders.size())).q; for (int k = 0; k + 1 < stands[i].length; k++) if (q > stands[i][k] && q < stands[i][k + 1]) fallen[i] = k; }
        }
        // The broadest run of decks that lie side by side is the one that was worth holding.
        int best = 0, count = 0;
        double most = 0;
        for (int i = 0; i < decks.size(); i++) {
            int j = i;
            while (j + 1 < decks.size() && beside(decks.get(j), decks.get(j + 1))) j++;
            double broad = decks.get(j).n + decks.get(j).half - decks.get(i).n + decks.get(i).half;
            if (broad > most && broad < 40) { most = broad; best = i; count = j - i + 1; }
        }
        if (!held || count == 0) { n0 = n1 = from = to = 0; return; }
        double s0 = 1e9, s1 = -1e9, y0 = 0, y1 = 0;
        for (Deck d : decks.subList(best, best + count)) { s0 = Math.min(s0, d.s0); s1 = Math.max(s1, d.s1); y0 += d.y0 / count; y1 += d.y1 / count; }
        n0 = decks.get(best).n - decks.get(best).half; n1 = decks.get(best + count - 1).n + decks.get(best + count - 1).half;
        main = new Deck((n0 + n1) / 2, (n1 - n0) / 2, s0, s1, y0, y1);
        gateRadius = 3.8 + 1.2 * r.nextDouble(); gateTop = 11 + r.nextInt(5);
        for (int i = 0; i < 4; i++) { gateRoofed[i] = r.nextInt(5) < 2; gateLoss[i] = r.nextInt(3) == 0 ? 3 + 8 * r.nextDouble() : 0; }
        double ends = 2 * gateRadius + 3 + 6 * r.nextDouble();
        from = s0 - ends; to = s1 + ends; gates = new double[]{from + gateRadius + 1, to - gateRadius - 1};
        boolean both = n1 - n0 > 19;
        road = both ? main.n + (r.nextDouble() - 0.5) * 3 : hand < 0 ? n0 + 1 + WAY / 2 : n1 - 1 - WAY / 2;

        // The tower by the first of the roads below, or the last, on the street's side, its foot on the ground there.
        boolean first = r.nextBoolean();
        Under by = first ? unders.getFirst() : unders.getLast();
        double edge = hand < 0 ? n0 : n1;
        foot = 0;
        for (int pass = 0; pass < 3; pass++) {
            turret = (pass == 0 ? 6 : storey) / Math.PI + 4.4;
            tn = edge + hand * (turret - 1.4);
            ts = by.q + tn * skew + (first ? -1 : 1) * (by.half + turret + 0.6);
            double[] out = point(ts + (first ? 1 : -1) * (turret + 1), tn);
            int up = (int) Math.round(main.y(ts)), low = Math.min(up - 5, (int) Math.floor(land.applyAsDouble(out[0], out[1])));
            int flights = Math.max(1, (up - low) / 6);
            storey = (up - low) / flights;
            foot = up - storey * flights;
        }
        top = (int) Math.round(main.y(ts)) + storey * (2 + r.nextInt(2)) + (storey < 6 ? storey : 0);
        roofed = r.nextDouble() < 0.6;
        loss = r.nextInt(3) == 0 ? 4 + 9 * r.nextDouble() : 0;
        double turned = Math.atan2(sin, cos);
        doorTurn = turned - hand * Math.PI / 2; wayDown = first ? turned : turned + Math.PI;
        mirrored = turned(wayDown - doorTurn) < Math.PI;

        // The toll house stands by the tower, then the inn, then the rest.
        List<Craft> crafts = new ArrayList<>(List.of(Craft.SADDLER, Craft.SMITH, Craft.STORE, Craft.HOME, Craft.GUARD, Craft.HOME, Craft.BREWER, Craft.WEAVER));
        java.util.Collections.shuffle(crafts, new java.util.Random(seed));
        crafts.add(0, Craft.INN); crafts.add(0, Craft.TOLL);
        int next = 0;
        double room0 = gates[0] + gateRadius + 1.5, room1 = gates[1] - gateRadius - 1.5;
        for (int side = both ? -1 : -hand; side <= (both ? 1 : -hand); side += 2) {
            double at = room0 + 3 * r.nextDouble();
            while (at < room1 - 7) {
                Craft craft = crafts.get(next % crafts.size());
                double w = Math.min((craft == Craft.INN ? 12 : craft == Craft.TOLL ? 9 : 7) + 4 * r.nextDouble(), room1 - at);
                boolean blocked = side == hand && at < ts + turret + 1 && at + w > ts - turret - 1;
                if (blocked) { at = ts + turret + 1.2; continue; }
                if (next < 2 || r.nextDouble() < 0.78) {
                    double deep = (side < 0 ? road - WAY / 2 - n0 : n1 - road - WAY / 2) + (side == hand ? 0 : 1.5 + 2 * r.nextDouble());
                    (side < 0 ? left : right).add(new House(at, w, Math.clamp(deep, 5, 13), craft == Craft.INN ? 3 : 1 + r.nextInt(3), Math.clamp(0.15 + 0.95 * r.nextDouble() - 0.25 * gloom, 0, 1), w * (0.3 + 0.4 * r.nextDouble()), craft));
                    next++;
                }
                at += w;
                if (r.nextInt(3) == 0) at += 3 + 5 * r.nextDouble();
            }
        }
    }

    /** Below the houses, on the ground beside the bridge: what was thrown over the rail. */
    @Override protected List<Buried> buried() {
        if (!held || main == null) return List.of();
        RandomSource r = RandomSource.create(seed ^ 0x46494E44L);
        List<Buried> all = new ArrayList<>();
        for (int want = 2 + r.nextInt(2), tries = 0; all.size() < want && tries < 60; tries++) {
            // On the side away from the tower's.
            double s = main.s0 + (main.s1 - main.s0) * r.nextDouble(), n = hand < 0 ? n1 + 3 + 4 * r.nextDouble() : n0 - 3 - 4 * r.nextDouble();
            boolean road = false;
            for (Under u : unders) road |= Math.abs(s - u.q - n * skew) < u.half + 2;
            double[] p = point(s, n);
            Buried b = find(p[0], p[1], "heap/kitchen");
            if (!road && b.y() < main.y(s) - 4 && all.stream().noneMatch(o -> Math.abs(o.x() - b.x()) + Math.abs(o.z() - b.z()) < 3)) all.add(b);
        }
        return all;
    }

    static boolean beside(Deck a, Deck b) { return b.n - b.half - a.n - a.half < 4 && Math.abs(a.y0 - b.y0) < 1.6 && Math.abs(a.y1 - b.y1) < 1.6; }

    /** Rows of columns stand along the roads below: on their far shoulders, where the bank is not close by, and in between. */
    private double[] columns(Deck d) {
        double lean = d.n * skew, a = d.s0 - lean, b = d.s1 - lean;
        List<Double> at = new ArrayList<>(List.of(a));
        double before = a;
        for (int i = 0; i <= unders.size(); i++) {
            double left = i == unders.size() ? b : unders.get(i).q - unders.get(i).half;
            if (i > 0 && i < unders.size()) { if (left - before > 2.2) at.add((left + before) / 2); }
            else if (i == 0) { if (left - a > 8) at.add(left - 1.5); }
            else if (b - before > 8) at.add(before + 1.5);
            if (i < unders.size()) before = Math.max(before, unders.get(i).q + unders.get(i).half);
        }
        at.add(b);
        // No slab reaches much further than thirty metres.
        for (int i = at.size() - 1; i > 0; i--) {
            double p = at.get(i - 1), q = at.get(i);
            int parts = (int) Math.ceil((q - p) / 31);
            for (int k = parts - 1; k > 0; k--) {
                double c = p + (q - p) * k / parts;
                boolean clear = true;
                for (Under u : unders) clear &= Math.abs(c - u.q) > u.half;
                if (clear) at.add(i, c);
            }
        }
        return at.stream().mapToDouble(v -> v).toArray();
    }

    @Override double ground(int px, int pz, double natural) { return Math.round(natural); }
    @Override BlockState cover(int px, int pz) { return null; }
    @Override double trees(int px, int pz) { return 0; }
    private double s(double px, double pz) { return (px - x) * cos + (pz - z) * sin; }
    private double n(double px, double pz) { return (pz - z) * cos - (px - x) * sin; }
    @Override protected double[] point(double s, double n) { return new double[]{x + s * cos - n * sin, z + s * sin + n * cos}; }
    @Override boolean covers(int px, int pz) {
        double s = s(px + 0.5, pz + 0.5), n = n(px + 0.5, pz + 0.5);
        for (Deck d : decks) if (Math.abs(n - d.n) < d.half + 1 && s > d.s0 - 2 && s < d.s1 + 2) return true;
        return main != null && (s > from - 1 && s < to + 1 && n > n0 - 4 && n < n1 + 4 || Math.hypot(s - ts, n - tn) < turret + 3);
    }
    @Override int summit() { double high = 0; for (Deck d : decks) high = Math.max(high, Math.max(d.y0, d.y1)); return main == null ? (int) high + 3 : Math.max(top + 6 + (int) (turret * 2.4), (int) high + 36); }
    @Override String plan() {
        StringBuilder gone = new StringBuilder();
        for (int i = 0; i < fallen.length; i++) gone.append(fallen[i] < 0 ? " whole" : " fallen " + fallen[i] + " of " + (stands[i].length - 1));
        String on = main == null ? "" : ", held, gloom " + (int) (100 * gloom) + " street " + (int) (to - from) + " broad " + (int) (n1 - n0) + " tower " + (top - foot) + " storey " + storey + " foot " + foot + " deck " + (int) Math.round(main.y(ts)) + (roofed ? " roofed" : "") + (loss > 0 ? " broken" : "") + " houses " + left.size() + "+" + right.size() + " at " + where(ts, tn);
        return "overpass, " + decks.size() + " decks" + gone + " over " + unders.size() + " roads" + on;
    }
    private String where(double s, double n) { double[] p = point(s, n); return (int) Math.floor(p[0]) + " " + (int) Math.floor(p[1]); }
    private int[] spot(double s, double n, int y) { double[] p = point(s, n); return new int[]{(int) Math.floor(p[0]) - x, y, (int) Math.floor(p[1]) - z}; }
    /** A spot on the ground below, between two rows of columns that still carry their span, with the most room and at least so much; or null. */
    int[] shelter(double least) {
        int[] best = null;
        for (int i = 0; i < decks.size(); i++) for (int k = 0; k + 1 < stands[i].length; k++) {
            Deck d = decks.get(i);
            if (k == fallen[i] || stands[i][k + 1] - stands[i][k] < 10) continue;
            double[] p = point((stands[i][k] + stands[i][k + 1]) / 2 + d.n * skew, d.n);
            double ground = land.applyAsDouble(p[0], p[1]), room = d.y((stands[i][k] + stands[i][k + 1]) / 2 + d.n * skew) - ground;
            if (room < least) continue;
            least = room;
            best = new int[]{(int) Math.floor(p[0]), (int) Math.floor(ground), (int) Math.floor(p[1])};
        }
        return best;
    }
    @Override int[] approach() { int[] p = main == null ? spot(decks.getFirst().s0 - 6, decks.getFirst().n, 0) : spot(from - 3, road, 0); return new int[]{p[0], p[2]}; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> found = new LinkedHashMap<>();
        if (main == null) return found;
        found.put("other end", spot(to - 1, road, (int) Math.round(main.y(to)) + 1));
        found.put("lower road", spot(ts + (Math.cos(wayDown) * cos + Math.sin(wayDown) * sin) * (turret + 3), tn, foot + 1));
        if (loss == 0) found.put("look-out", spot(ts, tn, top + 1));
        return found;
    }

    @Override protected boolean black(int px, int y, int pz) {
        if (main == null) return false;
        double[] p = point(ts, tn);
        double d = Math.hypot(px - p[0], pz - p[1]) - turret;
        return noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 13, 405) > 1.4 * (1 - gloom) * (1 - gloom) - 0.12 + Math.max(0, d - 5) / (20 + 90 * gloom) + 0.12 * noise.hash(px * 7 + y, pz, 406);
    }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4B454550L);
        Masonry pile = new Masonry(base);
        for (int pz = z - wide; pz <= z + wide; pz++) for (int px = x - wide; px <= x + wide; px++) {
            double s = s(px + 0.5, pz + 0.5), n = n(px + 0.5, pz + 0.5);
            int ground = (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5));
            for (int i = 0; i < decks.size(); i++) deck(pile, i, px, pz, s, n, ground);
            if (main == null) continue;
            if (s > from - 1 && s < to + 1) {
                int deck = (int) Math.round(main.y(s));
                below(pile, px, pz, s, n, deck, ground);
                street(pile, px, pz, s, n, deck, ground);
                for (int g = 0; g < 2; g++) if (Math.abs(s - gates[g]) < gateRadius + 5) gate(pile, g, px, pz, s, n, deck, ground);
            }
            if (Math.hypot(s - ts, n - tn) < turret + 4) tower(pile, px, pz, ground);
        }
        if (main != null) { furnish(pile, r); ivy(pile, r); }
        return pile.finish(this::dug);
    }

    private boolean holds(Deck d) { return main != null && d.n > n0 && d.n < n1; }

    /** The old bridge itself: slab, girders, the rail at its edges, the rows of columns, and what came down. */
    private void deck(Masonry pile, int i, int px, int pz, double s, double n, int ground) {
        Deck d = decks.get(i);
        double off = n - d.n, q = s - n * skew, end = Math.max(s - d.s1, d.s0 - s);
        if (Math.abs(off) > d.half || end > 3) return;
        double green = decay.green();
        int y = (int) Math.round(d.y(s));
        double[] at = stands[i];
        int span = 0;
        while (span + 2 < at.length && q > at[span + 1]) span++;
        boolean kept = holds(d);
        double bite = 2.2 * noise.at(px, pz, 5, 450) + noise.at(px, pz, 2, 451);
        boolean gone = !kept && (span == fallen[i] && q > at[span] + 2.2 + bite && q < at[span + 1] - 2.2 - bite || d.half - Math.abs(off) < 3 * (noise.even(s, off > 0 ? 40 : 0, 7, 452) - 0.72) * 4);
        if (end <= 0) for (int k = 0; k < at.length; k++) {
            boolean bank = k == 0 || k == at.length - 1;
            if (Math.abs(q - at[k]) > (bank ? 1.4 : 1.1)) continue;
            // A bank's wall, or a beam across round columns.
            double c = off - 4 * Math.rint(off / 4);
            for (int h = Math.min(ground, y - 2); h <= y - 2; h++) if (h > ground - 3 && (bank || h > y - 5 || Math.hypot(c, q - at[k]) < 1.15)) pile.put(px, h, pz, EarthDams.concrete(noise, s + n, n, h, green));
        }
        if (!gone) {
            if (y < ground) return;
            boolean rail = d.half - Math.abs(off) < 1;
            for (int h = Math.max(ground, y - 1); h <= y; h++) pile.put(px, h, pz, h == y ? tarmac(px, pz, off, s) : EarthDams.concrete(noise, s, n, h, green));
            if (end <= 0 && Math.floorMod((int) Math.floor(off + 60), 3) == 0) for (int h = Math.max(ground, y - 3); h < y - 1; h++) pile.put(px, h, pz, noise.even(s, n, 5, 453) < 0.3 ? Blocks.TUFF.defaultBlockState() : GIRDER);
            if (rail && !kept && noise.even(s, off > 0 ? 90 : 0, 8, 454) > 0.3) pile.put(px, y + 1, pz, EarthDams.concrete(noise, s, n, y + 1, green));
        } else if (span == fallen[i]) {
            // One end of it still leans on the columns, the other broke up on the road.
            boolean flip = (seed >> i & 1) == 0;
            double t = (q - at[span]) / (at[span + 1] - at[span]);
            if (flip) t = 1 - t;
            int lies = (int) Math.round(y - 3 - (y - 3 - ground) * Math.min(1, t * 1.25));
            if (noise.even(px, pz, 4, 455) < 0.24 + 0.4 * t || t > 0.86) { if (noise.hash(px, pz, 456) < 0.35) pile.put(px, ground + 1, pz, Blocks.COBBLESTONE.defaultBlockState()); return; }
            for (int h = Math.max(ground, lies - 1); h <= Math.max(ground + 1, lies); h++) pile.put(px, h, pz, h == Math.max(ground + 1, lies) ? tarmac(px, pz, off, s) : EarthDams.concrete(noise, s, n, h, green));
        }
    }
    private static final BlockState GIRDER = named("gray_concrete");

    private BlockState tarmac(int px, int pz, double off, double s) {
        double soil = noise.even(px, pz, 6, 457), speck = noise.hash(px, pz, 458);
        if (soil < 0.2 + 0.3 * decay.green() && speck < 0.8) return decay.dust() > 0.45 ? Blocks.COARSE_DIRT.defaultBlockState() : speck < 0.5 ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
        if (soil > 0.8 && speck < 0.6) return Blocks.GRAVEL.defaultBlockState();
        return speck < 0.4 ? GIRDER : speck < 0.7 ? Blocks.TUFF.defaultBlockState() : Blocks.ANDESITE.defaultBlockState();
    }

    /** The walls of the after age between the columns, with an arch over each road and a door from room to room. */
    private void below(Masonry pile, int px, int pz, double s, double n, int deck, int ground) {
        if (n < n0 || n > n1 || s < main.s0 || s > main.s1) return;
        double[] at = columns(main);
        double q = s - n * skew, in = Math.min(n - n0, n1 - n);
        int span = 0;
        while (span + 2 < at.length && q > at[span + 1]) span++;
        double nearest = Math.min(q - at[span], at[span + 1] - q);
        boolean across = in < 1.5, along = nearest < 1.1;
        if (!across && !along) return;
        double middle = (at[span] + at[span + 1]) / 2, half = (at[span + 1] - at[span]) / 2 - 1.6;
        boolean passed = false;
        for (Under u : unders) passed |= u.q > at[span] && u.q < at[span + 1];
        for (int y = ground; y < deck - 1; y++) {
            boolean open;
            if (across && passed) {
                double t = Math.abs(q - middle) / half;
                open = t < 1 && y < deck - 3 - (1 - pointed(t)) * Math.min(6, 0.6 * (deck - ground));
                // What closed it: a grating, let down no further than half way.
                if (open && in < 1 && in >= 0.3 && y > deck - 6 && noise.even(px + pz, y, 4, 459) < 0.7) { pile.put(px, y, pz, BARS); continue; }
            } else if (across) open = Math.abs(q - 5 * Math.rint(q / 5)) < 0.6 && Math.abs(q - middle) < half && y > ground + 2 && y > deck - 6 && y < deck - 3;
            else open = Math.abs(n - main.n) < 1.2 && y <= ground + 3 && y > ground;
            if (!open) pile.put(px, y, pz, wall(px, y, pz, 6));
        }
    }

    private House house(double s, double n) {
        for (House h : n < road ? left : right) if (s >= h.from() && s < h.from() + h.wide()) return h;
        return null;
    }

    private void street(Masonry pile, int px, int pz, double s, double n, int deck, int ground) {
        int side = n < road ? -1 : 1;
        double edge = side < 0 ? road - n0 : n1 - road, out = Math.abs(n - road), wayEnd = WAY / 2;
        House house = house(s, n);
        double reach = house == null ? edge : Math.max(edge, wayEnd + house.deep());
        if (out > reach) return;
        boolean bank = s < main.s0 || s > main.s1;
        // On the banks it stands on footings, beyond the deck's edge on corbels.
        int low = out > edge ? Math.max(ground, (int) (deck - 1 - (reach - out) * (Math.floorMod((int) Math.floor(s), 4) == 0 ? 1.6 : 0.9))) : bank ? Math.min(ground, deck) : deck;
        for (int y = low; y <= deck; y++) if (y < deck || out < wayEnd || out > edge || bank || house != null || pile.get(px, y, pz) == null) pile.put(px, y, pz, y == deck ? out < wayEnd ? tarmac(px, pz, out, s) : paving(px, pz) : wall(px, y, pz, 0));
        if (!bank && out <= edge && pile.get(px, deck - 1, pz) == null) pile.put(px, deck - 1, pz, trim(px, deck - 1, pz));
        for (int y = deck + 1; y <= Math.max(deck + 4, ground + 2); y++) pile.put(px, y, pz, AIR);
        if (house == null && out > edge - 1) {
            boolean lost = noise.even(s, side * 50, 9, 431) < 0.25 + 0.15 * gloom;
            int high = lost ? noise.hash(px, pz, 432) < 0.4 ? 1 : 0 : Math.floorMod((int) Math.floor(s), 5) < 3 ? 3 : 1;
            for (int k = 1; k <= high; k++) pile.put(px, deck + k, pz, k == 3 ? trim(px, deck + k, pz) : wall(px, deck + k, pz, 1));
        }
        if (house != null && out > wayEnd) house(pile, house, px, pz, s - house.from(), out - wayEnd, reach - wayEnd, deck);
    }

    private void tower(Masonry pile, int px, int pz, int ground) {
        double[] t = point(ts, tn);
        double tx = px + 0.5 - t[0], tz = pz + 0.5 - t[1], d = Math.hypot(tx, tz), turn = turned(Math.atan2(tz, tx) - doorTurn), inner = turret - 1.7;
        if (mirrored) turn = 2 * Math.PI - turn;
        int head = top + 5, cone = (int) (turret * 2.2), deck = (int) Math.round(main.y(ts));
        double lean = (tx * Math.cos(seed % 7) + tz * Math.sin(seed % 7)) / turret, cut = loss == 0 ? 1e9 : top + 3 - loss * (1 + 0.8 * lean) + 2 * noise.at(px, pz, 3, 412);
        boolean disc = d < inner - 2;
        if (d < turret + 1.8) for (int y = Math.min(ground, foot - 1); y <= head + cone && y <= cut; y++) {
            int h = y - foot, k = Math.floorMod(h, storey);
            BlockState state = null;
            if (h <= 0) { if (d < turret + 0.6) state = h == 0 ? paving(px, pz) : wall(px, y, pz, 2); }
            else if (y <= top) {
                double face = turret + (y > top - 4 ? 1.1 : Math.clamp((3 - h) * 0.25, 0, 0.6));
                if (d < face && d >= inner) {
                    state = k == 0 || y == top - 3 ? trim(px, y, pz) : wall(px, y, pz, 2);
                    if (y > top - 4 && y < top - 1 && d > turret && Math.floorMod((int) Math.floor(turn * turret), 3) == 0) state = null;
                    double slot = Math.abs(turn - Math.PI * (h / storey % 2 == 0 ? 0.75 : 1.15)) * d;
                    if (h > 3 && k > 2 && k < storey - 0 && y < top - 4 && slot < 0.8) state = AIR;
                } else if (d < inner) {
                    BlockState step = winding(px, y, pz, d, turn, inner, storey, h);
                    state = step != null && h <= top - foot ? step : y == top && disc ? trim(px, y, pz) : AIR;
                }
            } else if (roofed) {
                // A look-out under the roof, open all round between posts.
                if (y <= head) {
                    if (d < turret + 1.1 && d >= turret - 0.3) state = y == top + 1 || y == head || Math.floorMod((int) Math.floor(turn * turret), 5) == 0 ? y == head ? LOG : wall(px, y, pz, 1) : AIR;
                    else if (d < turret) state = AIR;
                } else {
                    double skin = (turret + 2) * (1 - (y - head - 1.0) / cone);
                    if (d <= skin && d > skin - 1.7 && noise.even(px, pz, 6, 437) > 0.12 + 0.25 * gloom) state = noise.hash(px * 5 + y, pz, 414) < 0.2 ? TILE_WORN : TILE;
                }
            } else if (y <= top + 3 && d < turret + 1.1) state = d >= turret - 0.3 && (y == top + 1 || Math.floorMod((int) Math.floor(turn * turret), 5) < 3) ? y == top + 3 ? trim(px, y, pz) : wall(px, y, pz, 1) : AIR;
            if (state != null) pile.put(px, y, pz, state);
        }
        door(pile, px, pz, tx, tz, doorTurn, inner, deck, 3);
        door(pile, px, pz, tx, tz, wayDown, inner, foot, 1.8);
    }
    private void door(Masonry pile, int px, int pz, double tx, double tz, double way, double inner, int floor, double out) {
        double ahead = tx * Math.cos(way) + tz * Math.sin(way), side = Math.abs(tz * Math.cos(way) - tx * Math.sin(way));
        if (ahead < inner - 1.3 || ahead > turret + out || side > 1.05) return;
        for (int k = 1; k <= 3; k++) pile.put(px, floor + k, pz, AIR);
        pile.put(px, floor, pz, trim(px, floor, pz));
    }

    // What is left in it -------------------------------------------------------------------------

    private void furnish(Masonry pile, RandomSource r) {
        boolean paid = false;
        for (int side = -1; side <= 1; side += 2) for (House h : side < 0 ? left : right) {
            BlockState[] goods = goods(h.craft());
            double edge = side < 0 ? road - n0 : n1 - road, deep = Math.max(edge, WAY / 2 + h.deep()) - WAY / 2;
            for (int i = 0; i < goods.length + 2; i++) {
                double s = h.from() + (r.nextBoolean() ? 1.7 : h.wide() - 1.7), n = road + side * (WAY / 2 + 2 + Math.max(0, deep - 4) * r.nextDouble());
                int y = (int) Math.round(main.y(s)) + 1;
                if (h.craft() == Craft.TOLL && !paid) {
                    double[] p = point(s, n);
                    int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
                    if (pile.get(px, y, pz) != null && pile.get(px, y, pz).isAir() && pile.solid(px, y - 1, pz)) { chest(pile, r, px, y, pz, "store"); paid = true; continue; }
                }
                set(pile, s, n, y, goods[i % goods.length]);
            }
        }
        // Hay and barrels in the rooms below.
        double[] at = columns(main);
        for (int i = 0; i + 1 < at.length; i++) {
            boolean passed = false;
            for (Under u : unders) passed |= u.q > at[i] && u.q < at[i + 1];
            if (passed || at[i + 1] - at[i] < 5) continue;
            for (int k = 0; k < 9; k++) {
                double n = n0 + 2.2 + (n1 - n0 - 4.4) * r.nextDouble(), s = at[i] + 1.8 + (at[i + 1] - at[i] - 3.6) * r.nextDouble() + n * skew;
                double[] p = point(s, n);
                int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), y = (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5)) + 1;
                if (y < main.y(s) - 4 && pile.get(px, y, pz) == null) pile.put(px, y, pz, r.nextInt(3) == 0 ? Blocks.BARREL.defaultBlockState() : Blocks.HAY_BLOCK.defaultBlockState());
            }
        }
        double[] t = point(ts, tn);
        int px = (int) Math.floor(t[0]), pz = (int) Math.floor(t[1]);
        if (loss == 0) chest(pile, r, px, top + 1, pz, hoard(gloom > 0.45));
        if (gloom > 0.45) dead(pile, r, px, foot + 1, pz, r.nextBoolean() ? "skeleton" : "zombie");
    }
}
