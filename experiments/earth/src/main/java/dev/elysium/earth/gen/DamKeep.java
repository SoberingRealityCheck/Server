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
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * A town and keep of the after age strung along the crest of an old dam, which was the one dry way over the river and held
 * its water: whoever had it had both. A gatehouse stands at either end; between them the crest is a street, with houses
 * that hang out over the dam's face on corbels, and the great tower stands astride it, its own half carried over the drop
 * on ribs of stone, the street running through its foot. Everything is measured along the crest (s) and out from its
 * middle towards the drop (n), so it bends as the dam does.
 */
final class DamKeep extends Perched {
    /** A dam's crest: points in a row, how far along each lies, its height there, half its breadth, and the side of the drop. */
    record Line(double[] x, double[] z, double[] along, double[] deck, double half, int side) {
        double length() { return along[along.length - 1]; }
        /** Place along, place out towards the drop, and height of the crest; null beyond the ends or further off than reach. */
        double[] at(double px, double pz, double reach) {
            double best = reach * reach;
            double[] found = null;
            for (int i = 0; i + 1 < x.length; i++) {
                double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i], l = along[i + 1] - along[i], t = ((px - x[i]) * dx + (pz - z[i]) * dz) / (l * l);
                if (t < 0 && i == 0 || t > 1 && i + 2 == x.length) continue;
                t = Math.clamp(t, 0, 1);
                double ox = px - x[i] - t * dx, oz = pz - z[i] - t * dz, d = ox * ox + oz * oz;
                if (d < best) { best = d; found = new double[]{along[i] + t * l, side * Math.signum(ox * dz - oz * dx) * Math.sqrt(d), deck[i] + t * (deck[i + 1] - deck[i])}; }
            }
            return found;
        }
        double[] point(double s, double n) {
            int i = 0;
            while (i + 2 < x.length && along[i + 1] < s) i++;
            double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i], l = along[i + 1] - along[i], t = (s - along[i]) / l;
            return new double[]{x[i] + t * dx + side * n * dz / l, z[i] + t * dz - side * n * dx / l, deck[i] + Math.clamp(t, 0, 1) * (deck[i + 1] - deck[i])};
        }
    }

    private final Line line;
    private final double from, to, c, wayEnd;
    /** The great tower: its middle along the crest and out from it, half its length and depth, what hangs over the drop. */
    private final double ts, tn, a, b, over;
    private final int foot, storey, storeys, top;
    private final boolean roofed;
    private final double loss, lean, turretS, turretN, turret, doorTurn;
    private final List<House> houses = new ArrayList<>();

    static DamKeep on(Line line, double from, double to, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        double[] mid = line.point((from + to) / 2, 0);
        double wide = 0;
        for (double s = from; s <= to; s += 4) { double[] p = line.point(s, 0); wide = Math.max(wide, Math.hypot(p[0] - mid[0], p[1] - mid[1])); }
        return new DamKeep((int) Math.floor(mid[0]), (int) Math.floor(mid[1]), (int) wide + 46, line, from, to, seed, gloom, noise, decay, land);
    }

    private DamKeep(int x, int z, int wide, Line line, double from, double to, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, wide, seed, gloom, noise, decay, land);
        this.line = line; this.from = from; this.to = to; c = line.half;
        RandomSource r = RandomSource.create(seed ^ 0x44414D53L);
        r.nextInt(3);
        road = -c + 1 + WAY / 2; wayEnd = -c + 1 + WAY;
        double length = to - from;
        a = Math.min(11.5 + 5 * r.nextDouble(), length / 6);
        over = 15 + 8 * r.nextDouble();
        ts = from + length * (0.5 + 0.3 * (r.nextDouble() - 0.5)); tn = over / 2; b = c + over / 2;
        foot = (int) Math.round(line.point(ts, 0)[2]);
        storey = 8 + r.nextInt(3); storeys = 4 + r.nextInt(3); top = foot + storey * storeys;
        roofed = r.nextDouble() < 0.6;
        loss = r.nextInt(3) == 0 ? 8 + 16 * r.nextDouble() : 0; lean = r.nextDouble() * 2 * Math.PI;
        int hand = r.nextBoolean() ? 1 : -1;
        turret = storey / Math.PI + 2.7;
        turretS = ts + hand * (a - 1.5); turretN = tn + b - 3.5;
        double[] here = line.point(turretS, turretN), middle = line.point(ts, tn + 2);
        doorTurn = Math.atan2(middle[1] - here[1], middle[0] - here[0]);
        gateRadius = 4.4 + 1.6 * r.nextDouble();
        gates = new double[]{from + gateRadius + 1, to - gateRadius - 1};
        gateTop = 13 + r.nextInt(6);
        for (int i = 0; i < 4; i++) { gateRoofed[i] = r.nextInt(3) == 0; gateLoss[i] = r.nextInt(3) == 0 ? 3 + 9 * r.nextDouble() : 0; }
        // Houses side by side, close by the tower and thinning towards the gates.
        for (int side = -1; side <= 1; side += 2) {
            double room = Math.abs((side < 0 ? gates[0] : gates[1]) - ts) - gateRadius - a - 5, at = 2 + 3 * r.nextDouble();
            while (at < room - 7) {
                double w = Math.min(7 + 5 * r.nextDouble(), room - at);
                if (r.nextDouble() < 0.92 - 0.45 * at / Math.max(room, 90)) {
                    double lot = ts + side * (a + 2.5 + at + (side < 0 ? w : 0));
                    houses.add(new House(lot, w, 7 + 4 * r.nextDouble(), 1 + r.nextInt(3), Math.clamp(0.15 + 0.95 * r.nextDouble() - 0.25 * gloom, 0, 1), w * (0.3 + 0.4 * r.nextDouble()), Craft.values()[r.nextInt(7)]));
                }
                at += w;
                if (r.nextInt(4) == 0) at += 3 + 5 * r.nextDouble();
            }
        }
    }

    @Override double ground(int px, int pz, double natural) { return Math.round(natural); }
    @Override BlockState cover(int px, int pz) { return null; }
    @Override double trees(int px, int pz) { return 0; }
    @Override boolean covers(int px, int pz) { return false; }
    @Override int summit() { return top + (int) (a * 1.8) + 14; }
    @Override String plan() {
        return "keep on a dam, gloom " + (int) (100 * gloom) + " street " + (int) (to - from) + " crest " + (int) (2 * c) + " tower " + (int) (2 * a) + " by " + (int) (2 * b) + " storeys " + storeys + " of " + storey + (roofed ? " roofed" : "") + (loss > 0 ? " broken" : "")
                + " houses " + houses.size() + " at " + where(ts, tn) + " floor " + foot + " stone " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(stone.wall()[0].getBlock()).getPath();
    }
    private String where(double s, double n) { double[] p = line.point(s, n); return (int) Math.floor(p[0]) + " " + (int) Math.floor(p[1]); }
    private int[] spot(double s, double n, int y) { double[] p = line.point(s, n); return new int[]{(int) Math.floor(p[0]) - x, y, (int) Math.floor(p[1]) - z}; }

    @Override protected double[] point(double s, double n) { return line.point(s, n); }

    /** The ways to look at it: from the drop's side, along the crest, and so on. */
    double[] view(double s, double n) { return line.point(s, n); }
    double towerAt() { return ts; }

    @Override int[] approach() { int[] p = spot(from - 3, road, 0); return new int[]{p[0], p[2]}; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> found = new LinkedHashMap<>();
        found.put("other end", spot(to - 1, road, (int) Math.round(line.point(to - 1, 0)[2]) + 1));
        found.put("ground hall", spot(ts, tn + 3, foot + 1));
        found.put("great hall", spot(ts, tn + 3, foot + storey + 1));
        if (loss == 0) found.put("battlement", spot(ts, tn + b - 1.6, top + 1));
        return found;
    }

    @Override protected boolean black(int px, int y, int pz) {
        double[] p = line.point(ts, tn);
        double d = Math.hypot(px - p[0], pz - p[1]) - a;
        return noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 13, 405) > 1.4 * (1 - gloom) * (1 - gloom) - 0.12 + Math.max(0, d - 5) / (20 + 90 * gloom) + 0.12 * noise.hash(px * 7 + y, pz, 406);
    }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4B454550L);
        Masonry pile = new Masonry(base);
        for (int pz = z - wide; pz <= z + wide; pz++) for (int px = x - wide; px <= x + wide; px++) {
            double[] at = line.at(px + 0.5, pz + 0.5, 40);
            if (at == null || at[0] < from - 1 || at[0] > to + 1) continue;
            int ground = (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5)), deck = (int) Math.round(at[2]);
            // The tower's floor is level: the street comes up or down to it over some blocks.
            double near = Math.clamp((Math.abs(at[0] - ts) - a - 2) / 12, 0, 1);
            deck = (int) Math.round(foot + (at[2] - foot) * near);
            street(pile, px, pz, at[0], at[1], deck, ground);
            for (int g = 0; g < 2; g++) if (Math.abs(at[0] - gates[g]) < gateRadius + 5) gate(pile, g, px, pz, at[0], at[1], deck, ground);
            if (Math.abs(at[0] - ts) < a + turret + 3) tower(pile, px, pz, at[0], at[1], ground);
        }
        furnish(pile, r);
        ivy(pile, r);
        return pile.finish(this::dug);
    }

    /** Stone that stands out from the dam's face, deepest where it meets it: from here down to there. */
    private int corbel(int deck, int ground, double edge, double n, double steep) { return Math.max(ground, (int) (deck - 1 - (edge - n) * steep)); }

    private void street(Masonry pile, int px, int pz, double s, double n, int deck, int ground) {
        House house = null;
        for (House h : houses) if (s >= h.from() && s < h.from() + h.wide()) { house = h; break; }
        double edge = Math.max(c, wayEnd + 0.8), out = house == null ? edge : Math.max(edge, wayEnd + house.deep());
        if (n < -c - 0.5 || n > out) return;
        boolean rib = Math.floorMod((int) Math.floor(s), 4) == 0;
        int low = n <= c ? ground : corbel(deck, ground, out, n, rib ? 1.7 : 0.9);
        for (int y = low; y <= deck; y++) pile.put(px, y, pz, y == deck ? paving(px, pz) : wall(px, y, pz, 0));
        for (int y = deck + 1; y <= Math.max(deck + 4, ground + 2); y++) pile.put(px, y, pz, AIR);
        if (n < -c + 0.6 || house == null && n > edge - 1) {
            boolean lost = noise.even(s, n > 0 ? 50 : 0, 9, 431) < 0.25 + 0.15 * gloom;
            int high = lost ? noise.hash(px, pz, 432) < 0.4 ? 1 : 0 : Math.floorMod((int) Math.floor(s), 5) < 3 ? 3 : 1;
            for (int k = 1; k <= high; k++) pile.put(px, deck + k, pz, k == 3 ? trim(px, deck + k, pz) : wall(px, deck + k, pz, 1));
        }
        if (house != null && n > wayEnd) house(pile, house, px, pz, s - house.from(), n - wayEnd, out - wayEnd, deck);
    }

    /** Blocks in from the great tower's outer face; negative outside. Its corners are round. */
    private double in(double s, double n) {
        double u = Math.abs(s - ts) / a, v = Math.abs(n - tn) / b, q = Math.cbrt(u * u * u + v * v * v);
        return q < 1e-3 ? Math.min(a, b) : (1 - q) * Math.hypot(s - ts, n - tn) / q;
    }

    private void tower(Masonry pile, int px, int pz, double s, double n, int ground) {
        double in = in(s, n), ds = s - ts, dn = n - tn;
        boolean faceS = Math.abs(dn) / b > Math.abs(ds) / a;
        double run = faceS ? ds : dn, bay = run - 6 * Math.rint(run / 6), aside = Math.abs(bay);
        double[] t = line.point(turretS, turretN);
        double tx = px + 0.5 - t[0], tz = pz + 0.5 - t[1], d = Math.hypot(tx, tz), turn = turned(Math.atan2(tz, tx) - doorTurn);
        double cut = loss == 0 ? 1e9 : top + 3 - loss * (1 + 0.9 * (ds * Math.cos(lean) + dn * Math.sin(lean)) / a) + 3 * noise.at(px, pz, 4, 412);
        if (in > -1.5) {
            // Ribs carry what hangs over the drop, with arches from one to the next.
            double ribs = 2 * a / 4, w = Math.abs((ds + a) / ribs - Math.rint((ds + a) / ribs)) * ribs, open = Math.clamp(1 - (w - 1.3) / (ribs / 2 - 1.3), 0, 1);
            int low = n <= c ? ground : w < 1.3 ? corbel(foot - 4, ground, tn + b, n, 1.9) : Math.max(ground, foot - 4 - (int) (7 * (1 - pointed(1 - open)) + 0.3 * (tn + b - n)));
            for (int y = low; y <= top + 3 && y <= cut; y++) {
                int h = y - foot, floor = Math.floorDiv(h, storey), k = Math.floorMod(h, storey), up = y - top;
                BlockState state = null;
                if (up > 0) {
                    if (in < 0.5 && in > -1.4 && (up == 1 || up <= 3 && Math.floorMod((int) Math.floor(run), 5) < 3)) state = up == 3 ? trim(px, y, pz) : wall(px, y, pz, 1);
                } else if (in < 0) {
                    // Piers climb the face between the windows, some higher than others, each ending in a slope.
                    double pier = top - 6 - storey * (0.3 + 1.6 * noise.hash((long) Math.rint(run / 6 - 0.5), faceS ? 1 : 2, 439)) + 1.5 * in;
                    if (in > -1.15 && aside > 1.9 && y < pier && !(h > 0 && h < 8 && Math.abs(n - road) < WAY / 2 + 1)) state = y > pier - 2 ? trim(px, y, pz) : wall(px, y, pz, 0);
                    else if (up > -4 && in > -1.4 && (up >= -1 || Math.floorMod((int) Math.floor(run), 2) == 0)) state = trim(px, y, pz);
                } else if (h <= 0) state = h == 0 ? in > 2.6 ? paving(px, pz) : trim(px, y, pz) : wall(px, y, pz, 0);
                else if (in < 2.6) {
                    state = k == 0 ? trim(px, y, pz) : wall(px, y, pz, 0);
                    double half = 1.4 - (in < 1 ? 0 : 0.5), crown = storey - 1.5;
                    boolean blind = floor == 0 && n < wayEnd + 3 || up > -4;
                    // The great hall's windows run up past its gallery.
                    int sill = floor == 2 ? k + storey : k;
                    if (floor == 1 || floor == 2) crown = 2 * storey - 2.5;
                    if (!blind && floor > 0 && floor < 3 && aside < half + 0.4 && sill >= 3 && sill < crown - 1.6 + 1.6 * pointed(aside / (half + 0.4))) state = in > 1 && in < 2 ? aside < 0.5 || sill == storey ? trim(px, y, pz) : noise.even(px + pz, y * 0.8, 6, 425) < 0.5 ? AIR : PANE : AIR;
                    else if ((floor < 1 || floor > 2) && !blind && aside < half && k >= 3 && k < crown - 1.6 + 1.6 * pointed(aside / half)) state = in > 1 && in < 2 ? noise.even(px + pz, y * 0.8, 6, 425) < 0.6 ? AIR : PANE : AIR;
                } else if (k == 0 || up == 0) {
                    // The second floor is a gallery round the great hall below it.
                    boolean hole = up != 0 && floor == 2 && in > 5.4 || up != 0 && noise.even(px, pz, 6, 435) > 0.82 && d > turret + 3 && in > 4;
                    state = hole ? AIR : up == 0 ? paving(px, pz) : noise.even(px, pz, 5, 436) < 0.5 ? PLANKS : trim(px, y, pz);
                } else {
                    state = AIR;
                    if (k == storey - 1 && aside > 2.4 && faceBeam(ds) && !(floor == 1 && in > 5.4)) state = LOG;
                    if (floor == 0 && n > wayEnd + 0.4 && n < wayEnd + 1.6) state = wall(px, y, pz, 5);
                }
                // The street goes through its foot, and a door leads in from there.
                if (h > 0 && Math.abs(n - road) < WAY / 2 && h < 4 + 3.5 * Math.pow(1 - Math.abs(n - road) / (WAY / 2), 0.55)) state = AIR;
                if (h > 0 && h <= 3 && Math.abs(ds) < 1.3 && n > road && n < wayEnd + 2) state = AIR;
                if (state != null) pile.put(px, y, pz, state);
            }
            // A steep roof inside the battlement, its shell alone.
            if (roofed && in > 2.4) for (int k = 1; k <= (in - 2.4) * 1.7 + 1; k++) {
                double shell = (in - 2.4) * 1.7 + 1 - k;
                if (top + k > cut) break;
                pile.put(px, top + k, pz, shell < 1.9 && noise.even(px, pz, 7, 437) > 0.2 + 0.25 * gloom ? noise.hash(px * 5 + k, pz, 414) < 0.2 ? TILE_WORN : TILE : AIR);
            }
        }
        // The stair's own round tower, from a cone under the floor to a cap over the battlement.
        double inner = turret - 1.7;
        int head = top + 5, cone = (int) (turret * 2.1);
        if (d < turret + 1.4) for (int y = Math.max(ground, foot - 15); y <= head + cone; y++) {
            if (y > cut + 2) break;
            int h = y - foot;
            BlockState state = null;
            if (h < 0) { if (d < turret * (1 + h / 15.0)) state = wall(px, y, pz, 2); }
            else if (y <= head) {
                if (d < turret + (y > head - 2 ? 0.8 : 0)) state = y == head || Math.floorMod(h, storey) == 0 ? trim(px, y, pz) : wall(px, y, pz, 2);
                if (d < inner && h > 0 && y < head) {
                    BlockState step = winding(px, y, pz, d, turn, inner, storey, h - 1);
                    state = step != null && h - 1 <= top - foot ? step : AIR;
                } else if (d >= inner && d < turret && h > 4 && Math.floorMod(h + 3, storey) < 3 && Math.abs(Math.sin(turn / 2 - Math.PI / 2)) * d < 0.9 && turn > 2 && turn < 4.3) state = AIR;
            } else if (d <= (turret + 1.3) * (1 - (y - head - 1.0) / cone) && d > (turret + 1.3) * (1 - (y - head - 1.0) / cone) - 1.6) state = noise.hash(px * 5 + y, pz, 414) < 0.2 ? TILE_WORN : TILE;
            if (state != null) pile.put(px, y, pz, state);
        }
        // Doors from it at every floor.
        double ahead = tx * Math.cos(doorTurn) + tz * Math.sin(doorTurn), side = Math.abs(tz * Math.cos(doorTurn) - tx * Math.sin(doorTurn));
        if (ahead > inner - 1.3 && ahead < turret + 4 && side < 1.05) for (int f = 0; f <= storeys; f++) for (int k = 1; k <= 3; k++) {
            int y = foot + f * storey + k;
            if (y <= cut) pile.put(px, y, pz, AIR);
            if (k == 1 && y - 1 <= cut && ahead >= inner - 1.3) pile.put(px, y - 1, pz, trim(px, y - 1, pz));
        }
    }
    private static boolean faceBeam(double ds) { return Math.abs(ds - 5 * Math.rint(ds / 5)) < 0.55; }

    // What is left in it -------------------------------------------------------------------------

    private void furnish(Masonry pile, RandomSource r) {
        for (House h : houses) {
            BlockState[] goods = goods(h.craft());
            double deep = Math.max(c, wayEnd + h.deep()) - wayEnd;
            for (int i = 0; i < goods.length + 2; i++) {
                double s = h.from() + (r.nextBoolean() ? 1.7 : h.wide() - 1.7), n = wayEnd + 2.5 + (deep - 4.5) * r.nextDouble();
                set(pile, s, n, (int) Math.round(foot + (line.point(s, 0)[2] - foot) * Math.clamp((Math.abs(s - ts) - a - 2) / 12, 0, 1)) + 1, goods[i % goods.length]);
            }
        }
        // The great hall: a cold hearth, what is left of its tables, and what was worth keeping two floors up.
        int hall = foot + storey + 1;
        for (int i = 0; i < 4; i++) set(pile, ts - 1.0 + i % 2, tn - b + 4.5 + i / 2, hall, HEARTH);
        for (double w = -a * 0.6; w < a * 0.6; w += 1) for (int row = 0; row < 2; row++) if (noise.even(w, row * 30, 5, 438) > 0.45 && Math.hypot(ts + w - turretS, tn + 0.2 * b + row * 4.5 - turretN) > turret + 4) set(pile, ts + w, tn + 0.2 * b + row * 4.5, hall, BOARD);
        for (int i = 0; i < 6; i++) set(pile, ts + (r.nextDouble() - 0.5) * a, wayEnd + 3 + 3 * r.nextDouble(), foot + 1, r.nextBoolean() ? Blocks.BARREL.defaultBlockState() : Blocks.HAY_BLOCK.defaultBlockState());
        for (int n = 0, kept = 0; n < 60 && kept < 2; n++) {
            double[] p = line.point(ts + (r.nextDouble() - 0.5) * 1.3 * a, tn + (r.nextDouble() - 0.5) * 1.2 * b);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), y = foot + storey * (kept == 0 ? 3 : 1) + 1;
            if (pile.get(px, y, pz) != null && pile.get(px, y, pz).isAir() && pile.solid(px, y - 1, pz)) { chest(pile, r, px, y, pz, kept == 0 ? hoard(gloom > 0.45) : "store"); kept++; }
        }
        if (gloom > 0.45) for (int n = 0, kept = 0; n < 60 && kept < 1 + (int) (2 * gloom); n++) {
            double[] p = line.point(ts + (r.nextDouble() - 0.5) * a, tn + 1 + (r.nextDouble() - 0.3) * 0.6 * b);
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]), y = foot + storey * kept + 1;
            if (pile.get(px, y, pz) != null && pile.get(px, y, pz).isAir() && pile.solid(px, y - 1, pz)) { dead(pile, r, px, y, pz, kept == 1 ? "skeleton" : "zombie"); kept++; }
        }
    }
}
