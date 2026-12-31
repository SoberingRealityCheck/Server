package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;


import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * The capital of the lamp keepers: one wall that climbs round an old radio mast hung with bowls of fire, and whose crown is
 * the stair to the lamp. It grows out of a crag; a fin of living rock climbs round behind it. Its spire has come down the
 * slope, the mast has folded over, and the keepers' cells cling to its side like swallows' nests, some of them only a shelf.
 * Where the stair broke, those who still tended the lamp laid gangways across.
 *
 * <p>The seed draws which way it winds, how wide, steep and thick it is, how far the stair still goes, where it is breached,
 * the cells, how the mast fell and what lies in the scree. The land decides where the path comes up.
 */
final class Almenar extends Ruin {
    static final int WIDE = 130;
    private static final int PATH = 104, STEPS = 720;
    private static final BlockState AIR = Masonry.AIR, GRAVEL = Blocks.GRAVEL.defaultBlockState(), PLANK = named("spruce_planks"), BEAM = named("spruce_log"),
            RAIL = named("spruce_fence"), BARS = named("iron_bars"), RUSTED_BARS = named("waxed_exposed_copper_bars");
    /** Waxed, so that it stays as it is. */
    private static final BlockState[] METAL = {named("waxed_weathered_copper"), named("waxed_exposed_copper"), named("terracotta"), named("brown_terracotta"), named("brown_terracotta")},
            BOWL = {named("waxed_weathered_cut_copper"), named("waxed_oxidized_cut_copper"), named("waxed_exposed_cut_copper")},
            WHITE = {named("calcite"), named("calcite"), named("polished_diorite"), named("diorite")}, ROCK = {named("stone"), named("andesite"), named("stone"), named("tuff")},
            SCREE = {named("cobblestone"), GRAVEL, named("andesite"), named("stone"), named("cobblestone")};
    private static final BooleanProperty[] SIDES = {BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST};
    private static final Direction[] WAYS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** Which way it winds, and the angle at which the wall begins and the path arrives. */
    private final int hand;
    private final double way;
    /** The floor of the court, a crag's height over the summit it stands on. */
    private final int top;
    private final double inner, shrink, thick, thin, lean, leanX, leanZ, flutes, bend;
    /** The share of a full turn the wall takes, and of that, how far the stair still goes. */
    private final double span, end;
    /** Height of the crown over the court, round the turn. */
    private final double[] crown = new double[STEPS + 1];
    private final double[] road = new double[PATH];
    /** A breach through the crown, bridged since: where along the wall, half its width, and how deep. */
    private record Gap(double at, double half, double deep) {}
    /** A hole through the wall that spared the crown: where, how high its middle, half width, half height. */
    private record Hole(double at, double y, double half, double high) {}
    private record Cell(double at, double size, int floor, boolean whole, double cx, double cz) {}
    /** Where a splinter of the spire still stands, and how high over the end of the stair. */
    private final double splinter, spike;
    private final List<Gap> gaps = new ArrayList<>();
    private final List<Hole> holes = new ArrayList<>();
    private final List<Cell> cells = new ArrayList<>();
    /** The mast: how high it still stands, which way it fell and how far. */
    private final double mast, fell, far;
    private final int lamp, cold;
    private final int[] courses;
    private final double wellAt;

    /** The keepers' camp beside the path: the middle of its pen, the floor there, its radius, and the way to the path. */
    private double penX, penZ, penWay, pen;
    private int penY;
    /** The wild animals about it that can carry a keeper, by weight. */
    private final Map<String, Integer> mounts;

    Almenar(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) { this(x, z, seed, gloom, noise, decay, land, Map.of()); }
    Almenar(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, Map<String, Integer> mounts) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.mounts = mounts;
        land = this.land;
        stone = GateHall.Stone.of("stone_bricks stone_bricks andesite stone_bricks stone_bricks", "cracked_stone_bricks", "cobblestone", "smooth_stone", "chiseled_stone_bricks", "spruce_log");
        RandomSource r = RandomSource.create(seed ^ 0x414C4D454E4152L);
        hand = r.nextBoolean() ? 1 : -1;
        // The path comes up where the ridge holds its height longest.
        double kindest = -1e9, from = 0;
        for (int k = 0; k < 24; k++) {
            double a = k * Math.PI / 12, h = 2.5 * r.nextDouble(), last = land.applyAsDouble(x, z);
            for (int s = 24; s <= 96; s += 12) {
                double there = land.applyAsDouble(x + s * Math.cos(a), z + s * Math.sin(a));
                h += Math.min(there - base, 4) / 7 - 0.4 * Math.max(0, Math.abs(there - last) - 7);
                last = there;
            }
            if (h > kindest) { kindest = h; from = a; }
        }
        way = from;
        top = base + 7 + r.nextInt(9);
        inner = 12.5 + 3.5 * r.nextDouble();
        shrink = 3 + 3 * r.nextDouble();
        thick = 4.8 + 1.4 * r.nextDouble();
        thin = 1.2 + 0.8 * r.nextDouble();
        lean = 3 + 5 * r.nextDouble();
        double to = r.nextDouble() * 2 * Math.PI;
        leanX = Math.cos(to); leanZ = Math.sin(to);
        flutes = 9 + r.nextInt(7);
        span = 0.84 + 0.07 * r.nextDouble();
        end = 0.60 + 0.16 * r.nextDouble();
        double slope = 0.68 + 0.16 * r.nextDouble(), y = 1;
        for (int k = 0; k <= STEPS; k++) {
            double v = (double) k / STEPS / span;
            crown[k] = y;
            // Level where the bridge to the lamp leaves it.
            boolean landing = Math.abs(v - end) < 0.035;
            if (!landing) y += slope * (inner(y) + 0.5 * thickness(y)) * 2 * Math.PI / STEPS;
        }
        lamp = top + (int) crown(end * span);
        splinter = end + 0.09 + (0.84 - end) * r.nextDouble();
        spike = 14 + 14 * r.nextDouble();
        int many = 1 + r.nextInt(2);
        double first = 0.2 + 0.12 * r.nextDouble();
        for (int k = 0; k < many; k++) gaps.add(new Gap(many == 1 ? 0.3 + (end - 0.42) * r.nextDouble() : k == 0 ? first : first + 0.14 + (end - 0.26 - first) * r.nextDouble(), 3.5 + 3 * r.nextDouble(), 7 + 15 * r.nextDouble()));
        for (int k = 3 + r.nextInt(3); k > 0; k--) {
            double at = 0.3 + 0.65 * r.nextDouble(), under = crown(at * span), high = 2.5 + 4 * r.nextDouble();
            double middle = 3 + high + (under - 8 - 2 * high) * r.nextDouble();
            if (middle > high) holes.add(new Hole(at, middle, 1.5 + 2.5 * r.nextDouble(), high));
        }
        int wanted = 5 + r.nextInt(4), whole = 0;
        for (int n = 0; n < 80 && cells.size() < wanted; n++) {
            double at = 0.12 + (0.94 - 0.12) * r.nextDouble(), size = 3.4 + 1.1 * r.nextDouble();
            boolean clear = at < end - 0.07 || at > end + 0.08;
            for (Gap g : gaps) clear &= Math.abs(g.at - at) * length() > g.half + size + 1.5;
            for (Cell c : cells) clear &= Math.abs(c.at - at) * length() > c.size + size + 1.5;
            if (!clear) continue;
            boolean stands = at < end && (whole < 2 || r.nextInt(3) == 0);
            // Beyond the end of the stair a cell hangs lower, where there is still wall.
            int floor = top + (int) (at < end ? crown(at * span) : Math.min(crown(end * span) - 8, crown(at * span)) * (0.35 + 0.4 * r.nextDouble()));
            double a = angle(at * span), d = inner(floor - top) + thickness(floor - top) + 0.62 * size;
            cells.add(new Cell(at, size, floor, stands, x + 0.5 + shift(floor - top) * leanX + d * Math.cos(a), z + 0.5 + shift(floor - top) * leanZ + d * Math.sin(a)));
            if (stands) whole++;
        }
        mast = lamp - top + 5 + 9 * r.nextDouble();
        // Over the end of the wall, where least of it stands.
        fell = angle(span * (0.9 + 0.09 * r.nextDouble()));
        far = 38 + 24 * r.nextDouble();
        cold = top + 9 + r.nextInt(5);
        courses = new int[]{7 + r.nextInt(3), 0, 0, 0};
        for (int k = 1; k < 4; k++) courses[k] = courses[k - 1] + 12 + r.nextInt(6);
        bend = (6 + 9 * r.nextDouble()) * (r.nextBoolean() ? 1 : -1);
        wellAt = angle(0.25 + 0.4 * r.nextDouble());

        double h = top;
        for (int s = 0; s < PATH; s++) {
            double[] p = path(s);
            road[s] = h = s < rim() + 1 ? top : Math.clamp(land.applyAsDouble(p[0], p[1]), h - 0.62, h + 0.62);
        }
        // On the flatter side of the path, some way below the crag.
        double least = 1e9, wide = 5 + 1.2 * r.nextDouble();
        for (int s = 72; s <= 88; s += 4) for (int side = -1; side <= 1; side += 2) {
            double[] p = path(s), q = path(s + 1);
            double along = Math.atan2(q[1] - p[1], q[0] - p[0]), out = along + side * Math.PI / 2, d = wide + 4, uneven = 0;
            for (int k = 0; k < 8; k++) uneven += Math.abs(land.applyAsDouble(p[0] + d * Math.cos(out) + wide * Math.cos(k * Math.PI / 4), p[1] + d * Math.sin(out) + wide * Math.sin(k * Math.PI / 4)) - road[s]);
            if (uneven >= least) continue;
            least = uneven; penX = p[0] + d * Math.cos(out); penZ = p[1] + d * Math.sin(out); penWay = out + Math.PI; penY = (int) Math.round(road[s]);
        }
        pen = wide;
    }

    // Shape --------------------------------------------------------------------------------------

    private double inner(double up) { return inner - shrink * Math.clamp(up / 90, 0, 1); }
    private double thickness(double up) { return thick - thin * Math.clamp(up / 90, 0, 1); }
    /** How far it leans, at a height over the court. */
    private double shift(double up) { double t = Math.max(0, up) / 85; return lean * t * t; }
    private double rim() { return inner + thick + 2; }
    /** Blocks along the whole of the wall. */
    private double length() { return span * 2 * Math.PI * (inner + thick / 2); }
    private double angle(double turn) { return way + hand * 2 * Math.PI * turn; }
    /** How much of a turn a place lies along the wall's way, from 0 to 1. */
    private double turn(double dx, double dz) {
        double t = hand * (Math.atan2(dz, dx) - way) / (2 * Math.PI);
        return t - Math.floor(t);
    }
    private double crown(double turn) {
        double k = Math.clamp(turn, 0, 1) * STEPS;
        int i = Math.min(STEPS - 1, (int) k);
        return crown[i] + (crown[i + 1] - crown[i]) * (k - i);
    }
    /** Value noise in the round, 0..1. */
    private double rough(double px, double y, double pz, double size, int salt) {
        double k = y / size;
        int i = (int) Math.floor(k);
        double t = k - i;
        t = t * t * (3 - 2 * t);
        return 0.5 + 0.5 * (noise.at(px, pz, size, salt + 13 * (i & 63)) * (1 - t) + noise.at(px, pz, size, salt + 13 * (i + 1 & 63)) * t);
    }

    /** The middle of the path, so far out from the middle of the court. */
    private double[] path(double s) {
        double off = bend * Math.sin(Math.clamp((s - 24) / (PATH - 24), 0, 1) * Math.PI * 1.4);
        // It arrives beside the beginning of the wall, in the open mouth.
        double a = way - hand * Math.PI * (1 - span) * Math.clamp(1.4 - s / 60, 0, 1);
        return new double[]{x + 0.5 + s * Math.cos(a) - off * Math.sin(way), z + 0.5 + s * Math.sin(a) + off * Math.cos(way)};
    }
    /** Blocks aside from the path, or a large number off its ends. */
    private double aside(double cx, double cz) {
        double s = Math.hypot(cx - x - 0.5, cz - z - 0.5);
        if (s >= PATH - 1) return 1e9;
        double[] p = path(s);
        return Math.hypot(cx - p[0], cz - p[1]);
    }

    private double fin(double cx, double cz, double d, double u) {
        // A fin of the crag itself climbs round behind the wall, which is only its last stretch.
        double v = u / span;
        if (v < 0.08 || v > 0.9) return 0;
        double out = (d - rim() - 2 - 2.5 * noise.at(cx, cz, 9, 611)) / (4.6 + 2.4 * noise.at(cx, cz, 13, 612));
        double high = Math.min((4 + 21 * Math.pow(Math.clamp(v / 0.72, 0, 1), 1.3)) * (0.4 + 0.75 * noise.even(cx, cz, 8, 613)), 0.55 * crown(u));
        return Math.max(0, high) * Math.exp(-out * out) * Math.clamp((v - 0.08) / 0.12, 0, 1) * Math.clamp((0.9 - v) / 0.14, 0, 1) * Math.clamp((d - rim() + 1.5) / 3, 0, 1);
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, dx = cx - x - 0.5, dz = cz - z - 0.5, d = Math.hypot(dx, dz);
        if (d > WIDE) return natural;
        double rim = rim(), h = natural, u = turn(dx, dz);
        if (d < rim) h = top;
        else if (d < 80) {
            // The crag: buttresses and gullies, falling to the hill it stands on, or cut back into higher ground.
            double steep = 1.15 + 0.75 * noise.at(cx, cz, 17, 610), drop = (d - rim) * Math.max(0.55, steep) + 2.2 * noise.at(cx, cz, 5, 614) * Math.clamp((d - rim) / 4, 0, 1);
            h = natural > top ? Math.min(natural, top + (d - rim) * 1.1) : Math.max(natural, top - Math.max(0, drop));
            h = Math.max(h, Math.min(top, h + 40) + fin(cx, cz, d, u) * Math.clamp((58 - d) / 20, 0, 1) - (h < top ? (top - h) * (1 - Math.clamp(fin(cx, cz, d, u) / 6, 0, 1)) : 0));
        }
        double aside = aside(cx, cz);
        if (d > rim - 1 && aside < 40) {
            double over = road[(int) d] - h, bank = Math.max(0, aside - 2.6);
            h += Math.signum(over) * Math.max(0, Math.abs(over) - bank * (over > 0 ? 1.1 : 1.8));
        }
        // The camp stands on a shelf of its own.
        double off = Math.hypot(cx - penX, cz - penZ) - pen - 3.4;
        if (pen > 0 && off < 12) h = off <= 0 ? penY : h + Math.signum(penY - h) * Math.max(0, Math.abs(penY - h) - off * 0.9);
        return Math.round(h);
    }

    private double steep(int px, int pz) {
        double most = 0, here = dug(px, pz);
        for (Direction to : WAYS) most = Math.max(most, Math.abs(here - dug(px + to.getStepX(), pz + to.getStepZ())));
        return most;
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(cx - x - 0.5, cz - z - 0.5), mix = 0.5 * noise.even(px, pz, 6, 602) + 0.5 * noise.hash(px, pz, 603);
        if (d > WIDE - 2) return null;
        if (d < rim()) return mix < 0.5 ? paving(px, pz) : mix < 0.68 ? GRAVEL : null;
        double aside = aside(cx, cz);
        // Trodden deep near the gate, and lost in the grass farther down.
        if (aside < 2.2 && mix < 0.85 - 0.55 * d / PATH) return mix < 0.28 ? GRAVEL : paving(px, pz);
        if (d < 62 && steep(px, pz) >= 2) return mix < 0.12 ? SCREE[0] : ROCK[(int) (noise.even(px, pz, 7, 604) * 3.99)];
        // Scree under what fell.
        double fall = Math.abs(Math.IEEEremainder(Math.atan2(cz - z, cx - x) - fell, 2 * Math.PI));
        return d < 74 && mix < 0.62 - 0.55 * fall - 0.004 * d ? SCREE[(int) (noise.hash(px, pz, 605) * SCREE.length)] : null;
    }

    @Override double trees(int px, int pz) {
        double d = Math.hypot(px - x, pz - z);
        return Math.clamp((d - rim() - 9) / 26, 0, 1) * Math.clamp((aside(px + 0.5, pz + 0.5) - 3) / 6, 0, 1) * Math.clamp((Math.hypot(px + 0.5 - penX, pz + 0.5 - penZ) - pen - 2) / 5, 0, 1);
    }
    @Override boolean covers(int px, int pz) { return Math.hypot(px - x, pz - z) < rim() + 6 || Math.hypot(px + 0.5 - penX, pz + 0.5 - penZ) < pen + 2; }
    @Override int summit() { return top + (int) (crown(end * span) + spike) + 24; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1));
        if (Math.hypot(dx, dz) < far + 14) return summit();
        double cx = Math.max(0, Math.max(x0 - penX, penX - x1)), cz = Math.max(0, Math.max(z0 - penZ, penZ - z1));
        return Math.hypot(cx, cz) < pen + 5 ? penY + 9 : NOTHING;
    }
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    @Override protected boolean black(int px, int y, int pz) { return false; }
    /** Dead as the place is, its animals live. */
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }

    @Override int[] approach() { double[] p = path(PATH - 14); return new int[]{(int) Math.floor(p[0]), (int) Math.floor(p[1])}; }

    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        double w = inner - 4;
        all.put("court", new int[]{(int) (x + w * Math.cos(way)), top + 1, (int) (z + w * Math.sin(way))});
        double a = angle(end * span), d = inner(lamp - top) + 1.5, s = shift(lamp - top);
        all.put("landing", new int[]{(int) Math.floor(x + 0.5 + s * leanX + d * Math.cos(a)), lamp + 1, (int) Math.floor(z + 0.5 + s * leanZ + d * Math.sin(a))});
        all.put("lamp", new int[]{(int) Math.floor(x + 0.5 + sway(lamp) * Math.cos(fell) + 4 * Math.cos(a)), lamp + 1, (int) Math.floor(z + 0.5 + sway(lamp) * Math.sin(fell) + 4 * Math.sin(a))});
        all.put("camp", new int[]{(int) Math.floor(penX + (pen + 2) * Math.cos(penWay)), penY + 1, (int) Math.floor(penZ + (pen + 2) * Math.sin(penWay))});
        int n = 0;
        for (Cell c : cells) if (c.whole) all.put("cell " + ++n, new int[]{(int) Math.floor(c.cx), c.floor + 1, (int) Math.floor(c.cz)});
        return all;
    }

    /** The choked well and the foot of the old mast, then the scree under what fell, and the heap below the camp. */
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        double[] at = {inner - 4, 5.5, rim() + 16, rim() + 24}, to = {wellAt, wellAt + Math.PI, fell + 0.2, fell - 0.15};
        String[] table = {from + "well", "old_world", from + "hall", from + "hall"};
        for (int k = 0; k < at.length; k++) all.add(find(x + 0.5 + at[k] * Math.cos(to[k]), z + 0.5 + at[k] * Math.sin(to[k]), table[k]));
        // Thrown out behind the pen, away from the path.
        for (int k = -1; k <= 1; k += 2) all.add(find(penX + (pen + 2.5) * Math.cos(penWay + Math.PI + 0.4 * k), penZ + (pen + 2.5) * Math.sin(penWay + Math.PI + 0.4 * k), from + "pit"));
        return all;
    }

    @Override String plan() {
        return "almenar court " + top + " over " + base + " lamp " + lamp + " winds " + hand + " from " + (int) Math.toDegrees(way) + " wide " + (int) rim() + " stair to " + (int) (100 * end) + " gaps " + gaps.size()
                + " cells " + cells.stream().filter(Cell::whole).count() + " of " + cells.size() + " mast fell " + (int) Math.toDegrees(fell) + " by " + (int) far + " camp " + (int) penX + " " + penY + " " + (int) penZ;
    }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4C414D50L);
        Masonry pile = new Masonry(base);
        fallen(pile, r);
        wall(pile);
        for (Cell c : cells) cell(pile, r, c);
        mast(pile, r);
        lamps(pile, r);
        gangways(pile);
        bridge(pile, r);
        court(pile, r);
        camp(pile, r);
        guards(pile, r);
        moss(pile);
        // Too cold and dry for creepers in most of the realm.
        if (decay.climbers() > 0.45) ivy(pile, r);
        pile.finish(this::dug);
        join(pile);
        return pile.sorted();
    }

    private int step(double u) { return top + (int) Math.floor(crown(u)); }
    /** Which way is uphill along the stair. */
    private Direction uphill(double dx, double dz) { return Direction.getApproximateNearest(-dz * hand, 0, dx * hand); }

    /** Whether a gap in the crown takes a place, by blocks along the wall and height under the crown. */
    private Gap gap(double u, double under, double n) {
        for (Gap g : gaps) {
            double off = Math.abs(u / span - g.at) * length() / g.half;
            if (off < 1.02 && under < g.deep * Math.sqrt(Math.max(0, 1 - off * off)) + 5 * (n - 0.35)) return g;
        }
        return null;
    }
    private boolean bridged(double u) { for (Gap g : gaps) if (Math.abs(u / span - g.at) * length() < g.half + 1.2) return true; return false; }

    /** How high what is left of the wall stands past the end of the stair. */
    private double left(double u, double px, double pz) {
        double v = u / span, e = crown(end * span), past = Math.clamp((v - end - 0.03) / 0.05, 0, 1);
        double q = (v - splinter) / 0.05, h = e + 3 - 20 * past * (0.35 + 0.65 * noise.even(px, pz, 6, 620)) + (spike + 12) * Math.exp(-q * q) + 5 * noise.at(px, pz, 3, 621) * past;
        // The mast came down across it.
        double f = Math.abs(Math.IEEEremainder(angle(u) - fell, 2 * Math.PI));
        if (f < 0.42) h = Math.min(h, mast * (1 - (inner + thick + 2) / far) - 4 + 22 * f);
        return Math.min(h, crown(u) + 0.7 * spike * Math.exp(-q * q));
    }

    private void wall(Masonry pile) {
        int w = (int) (inner + thick + lean + 7), high = summit() - top;
        for (int px = x - w; px <= x + w; px++) for (int pz = z - w; pz <= z + w; pz++) {
            int foot = dug(px, pz);
            for (int y = Math.min(foot, top) - 3; y <= top + high; y++) {
                double up = y - top, s = shift(up), dx = px - x - s * leanX, dz = pz - z - s * leanZ, d = Math.hypot(dx, dz), in = inner(up), t = thickness(up);
                if (d < in - 0.5 || d > in + t + 6) continue;
                double u = turn(dx, dz);
                if (u > span) continue;
                double v = u / span, c = v > end + 0.03 ? left(u, px, pz) : Math.floor(crown(u));
                if (up > c + 2) continue;
                double n = rough(px, y, pz, 7, 700), fine = rough(px, y, pz, 3.2, 1600);
                boolean stair = v <= end + 0.03, deep = up < c - 3;
                double flute = deep ? 0.9 * Math.abs(Math.cos(Math.PI * u * flutes * 2)) : 0, out = in + t + flute + 3.6 * Math.exp(-Math.max(0, up + 2) / 8);
                if (up > c) {
                    // A parapet, where it has not fallen.
                    if (stair && d > in + t - 1.1 && d <= in + t + 0.9 && Math.floorMod((int) Math.floor(u * length() / span), 4) != 0 && n > (up > c + 1 ? 0.55 : 0.4) && gap(u, 0, n) == null) pile.put(px, y, pz, wall(px, y, pz, 0));
                    continue;
                }
                if (d > out || y <= foot && y < foot - 2) continue;
                if (stair ? gap(u, c - up, n) != null : false) continue;
                boolean hole = false;
                for (Hole o : holes) { double a = (v - o.at) * length() / o.half, b = (up - o.y) / o.high; hole |= up < c - 6 && a * a + b * b + 1.6 * (n - 0.5) < 1; }
                if (hole) continue;
                // Bites out of it, worse the higher it stands; the stair itself is spared as far as it still goes.
                if ((deep || !stair) && 0.65 * n + 0.35 * fine < 0.27 + 0.10 * Math.clamp(up / 60, 0, 1) && d > in + (stair ? t * 0.55 : 0)) continue;
                pile.put(px, y, pz, masonry(px, y, pz, up, c, foot, d > out - 1.6, n, fine));
            }
        }
        stairs(pile, w);
    }

    /** Grey stone with white courses that climb as the crown does, and near the ground more and more plain rock. */
    private BlockState masonry(int px, int y, int pz, double up, double c, int foot, boolean face, double n, double fine) {
        double k = noise.hash(px * 7L + y, pz * 3L - y, 622);
        if (0.6 * fine + 0.4 * n > 0.46 + 0.5 * Math.clamp((y - foot - 1) / 11.0, 0, 1)) return ROCK[(int) (k * ROCK.length)];
        if (face && fine > 0.2) for (int o : courses) if (Math.abs(up - (c - o)) < 1.1) return WHITE[(int) (k * WHITE.length)];
        return wall(px, y, pz, 0);
    }

    /** The crown is the stair. */
    private void stairs(Masonry pile, int w) {
        for (int px = x - w; px <= x + w; px++) for (int pz = z - w; pz <= z + w; pz++) {
            double dx = px - x, dz = pz - z, u = turn(dx, dz);
            int y = 0;
            // The lean moves the middle with the height, so settle on both.
            for (int k = 0; k < 4; k++) { y = step(u); double s = shift(y - top); dx = px - x - s * leanX; dz = pz - z - s * leanZ; u = turn(dx, dz); }
            if (u / span > end + 0.03 || !pile.solid(px, y, pz) || pile.solid(px, y + 1, pz)) continue;
            Direction up = uphill(dx, dz);
            double s = shift(y - top);
            int below = step(turn(px - up.getStepX() - x - s * leanX, pz - up.getStepZ() - z - s * leanZ));
            double k = noise.hash(px, pz, 623);
            if (below == y - 1 && k > 0.08) pile.put(px, y, pz, named(k < 0.3 ? "cobblestone_stairs" : k < 0.42 ? "andesite_stairs" : "stone_brick_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, up));
            else pile.put(px, y, pz, k < 0.5 ? stone.trim() : stone.rubble());
        }
    }

    /** Planks where the stair broke: beams from stone to stone, treads on them, and a rail on the side of the drop. */
    private void gangways(Masonry pile) {
        int w = (int) (inner + thick + lean + 4);
        for (int px = x - w; px <= x + w; px++) for (int pz = z - w; pz <= z + w; pz++) {
            double dx = px - x, dz = pz - z, u = turn(dx, dz);
            int y = 0;
            for (int k = 0; k < 4; k++) { y = step(u); double s = shift(y - top); dx = px - x - s * leanX; dz = pz - z - s * leanZ; u = turn(dx, dz); }
            if (u / span > end || !bridged(u)) continue;
            double d = Math.hypot(dx, dz), off = d - inner(y - top) - 0.45 * thickness(y - top);
            if (Math.abs(off) > 1.75 || pile.solid(px, y, pz)) continue;
            Direction up = uphill(dx, dz);
            double k = noise.hash(px, pz, 624);
            // Some of the outer treads have rotted through.
            if (off > 0.8 && k < 0.22) continue;
            double s = shift(y - top);
            int below = step(turn(px - up.getStepX() - x - s * leanX, pz - up.getStepZ() - z - s * leanZ));
            pile.put(px, y, pz, below == y - 1 ? named("spruce_stairs").setValue(BlockStateProperties.HORIZONTAL_FACING, up) : PLANK);
            for (int h = 1; h <= 3; h++) if (pile.get(px, y + h, pz) != null) pile.put(px, y + h, pz, AIR);
            pile.put(px, y - 1, pz, Math.abs(off) < 0.9 ? BEAM.setValue(BlockStateProperties.AXIS, up.getAxis()) : PLANK);
            if (off > 0.9 && k > 0.5) { pile.put(px, y + 1, pz, RAIL); }
        }
    }

    /** A keeper's cell on the outside of the wall: corbelled out, round, with a cone of boards for a roof. */
    private void cell(Masonry pile, RandomSource r, Cell c) {
        int s = (int) Math.ceil(c.size) + 2, up = 4;
        double door = Math.atan2(z + 0.5 + shift(c.floor - top) * leanZ - c.cz, x + 0.5 + shift(c.floor - top) * leanX - c.cx);
        for (int px = (int) c.cx - s; px <= c.cx + s; px++) for (int pz = (int) c.cz - s; pz <= c.cz + s; pz++) {
            double dx = px + 0.5 - c.cx, dz = pz + 0.5 - c.cz, q = Math.hypot(dx, dz), k = noise.hash(px, pz, 630), n = noise.even(px, pz, 3, 631);
            double toward = dx * Math.cos(door) + dz * Math.sin(door), side = Math.abs(dx * Math.sin(door) - dz * Math.cos(door));
            for (int h = (int) (-1.7 * c.size); h <= 0; h++) {
                if (q > c.size * Math.sqrt(Math.clamp(1 + h / (c.size * 1.75), 0, 1)) || pile.solid(px, c.floor + h, pz)) continue;
                if (!c.whole && h > -2 && toward < -c.size * (0.1 + 0.9 * n)) continue;
                pile.put(px, c.floor + h, pz, h == 0 && q < c.size - 1 ? k < 0.55 ? PLANK : stone.rubble() : k < 0.3 ? named("mossy_cobblestone") : k < 0.5 ? stone.wall()[2] : stone.rubble());
            }
            if (q > c.size + 1.2) continue;
            boolean ring = q > c.size - 1.05 && q <= c.size, open = toward > 0 && side < 1.1;
            for (int h = 1; h <= up; h++) {
                if (open && h <= 3 && toward < c.size + 1.2 || q <= c.size - 1.05) { if (c.whole || pile.get(px, c.floor + h, pz) == null || h <= 3) pile.put(px, c.floor + h, pz, AIR); continue; }
                if (!ring || pile.solid(px, c.floor + h, pz)) continue;
                boolean window = h == 2 && toward < 0 && side < 1;
                if (window) { pile.put(px, c.floor + h, pz, AIR); continue; }
                if (c.whole || h < 4 * n - (toward < 0 ? 1.5 : 0)) pile.put(px, c.floor + h, pz, k < 0.3 ? stone.wall()[0] : k < 0.5 ? stone.wall()[2] : stone.rubble());
            }
            if (!c.whole) continue;
            for (int h = up + 1; h <= up + 1 + c.size * 1.2; h++) {
                double at = (c.size + 1.2) * (1 - (h - up - 1) / (c.size * 1.25));
                if (q <= at && q > at - 1.9 && !pile.solid(px, c.floor + h, pz) && (k > 0.14 || h == up + 1)) pile.put(px, c.floor + h, pz, k < 0.6 ? PLANK : named(k < 0.85 ? "dark_oak_planks" : "moss_block"));
            }
        }
        if (!c.whole) return;
        // What a keeper had: straw to sleep on, a barrel, and something to read the fire by.
        double[] turn = {door + 1.9, door - 1.9, door + Math.PI};
        BlockState[] kept = {named("hay_block"), null, null};
        for (int k = 0; k < turn.length; k++) {
            double d = c.size - 1.7;
            int px = (int) Math.floor(c.cx + d * Math.cos(turn[k])), pz = (int) Math.floor(c.cz + d * Math.sin(turn[k]));
            if (!pile.solid(px, c.floor, pz)) continue;
            if (k == 1) store(pile, r, px, c.floor + 1, pz, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), "barrel", "elysium_atlas:chests/court/store");
            else if (kept[k] != null) pile.put(px, c.floor + 1, pz, kept[k]);
            else pile.put(px, c.floor + 1, pz, named(r.nextBoolean() ? "cartography_table" : "fletching_table"));
        }
    }

    // The mast -----------------------------------------------------------------------------------

    /** How far the mast has bent over at a height. */
    private double sway(double y) { double t = Math.clamp((y - top) / mast, 0, 1); return 5 * t * t; }

    private void metal(Masonry pile, double px, double y, double pz, boolean heavy) {
        int bx = (int) Math.floor(px), by = (int) Math.floor(y), bz = (int) Math.floor(pz);
        BlockState there = pile.get(bx, by, bz);
        if (there != null && !there.isAir() && !(heavy && (there.is(BARS.getBlock()) || there.is(RUSTED_BARS.getBlock())))) return;
        double k = noise.even(bx * 3 + bz * 5, by / 4.0, 3, 640);
        pile.put(bx, by, bz, heavy ? METAL[Math.min(METAL.length - 1, (int) ((0.8 * noise.even(bx + by * 0.4, bz + by * 0.7, 8, 644) + 0.2 * noise.hash(bx + 7L * by, bz, 641)) * METAL.length))] : k < 0.65 ? RUSTED_BARS : BARS);
    }

    /** A run whose blocks all share a face with the next. */
    private void run(Masonry pile, double[] a, double[] b, boolean heavy) {
        double len = Math.max(1, Math.sqrt((b[0] - a[0]) * (b[0] - a[0]) + (b[1] - a[1]) * (b[1] - a[1]) + (b[2] - a[2]) * (b[2] - a[2])));
        int[] was = null;
        for (double t = 0; t <= len; t += 0.25) {
            int[] c = new int[3];
            for (int i = 0; i < 3; i++) c[i] = (int) Math.floor(a[i] + (b[i] - a[i]) * t / len);
            if (was == null) metal(pile, c[0], c[1], c[2], heavy);
            else for (int axis : new int[]{0, 2, 1}) while (was[axis] != c[axis]) { was[axis] += Integer.signum(c[axis] - was[axis]); metal(pile, was[0], was[1], was[2], heavy); }
            was = c;
        }
    }

    private double[] leg(int n, double y) {
        double a = fell + 0.5 + 2 * Math.PI * n / 3, d = 3.4 - 1.1 * Math.clamp((y - top) / mast, 0, 1), s = sway(y);
        return new double[]{x + 0.5 + s * Math.cos(fell) + d * Math.cos(a), y, z + 0.5 + s * Math.sin(fell) + d * Math.sin(a)};
    }

    private void mast(Masonry pile, RandomSource r) {
        double head = top + mast;
        for (int n = 0; n < 3; n++) for (double y = top - 2; y < head; y += 3) run(pile, leg(n, y), leg(n, Math.min(head, y + 3)), true);
        int k = 0;
        for (double y = top + 4; y < head; y += 5, k++) for (int n = 0; n < 3; n++) {
            run(pile, leg(n, y), leg(n + 1, y), k % 3 == 0);
            if (r.nextDouble() < 0.8 && y + 5 < head) run(pile, leg(n, y), leg(n + 1, y + 5), false);
        }
        // Folded over: three legs drawn together, down to the slope.
        double ex = x + 0.5 + far * Math.cos(fell), ez = z + 0.5 + far * Math.sin(fell), ey = dug((int) Math.floor(ex), (int) Math.floor(ez)) + 1;
        double[][] a = new double[3][], b = new double[3][];
        for (int n = 0; n < 3; n++) {
            a[n] = leg(n, head);
            double t = fell + Math.PI / 2, w = n - 1;
            b[n] = new double[]{ex + 1.4 * w * Math.cos(t), ey + (n == 1 ? 1.6 : 0), ez + 1.4 * w * Math.sin(t)};
            run(pile, a[n], b[n], true);
        }
        double length = Math.hypot(far, head - ey);
        for (double t = 4; t < length; t += 4 + r.nextInt(3)) {
            double f = t / length, g = Math.min(1, (t + 4) / length);
            for (int n = 0; n < 3; n++) {
                int m = (n + 1) % 3;
                double[] p = new double[3], q = new double[3], o = new double[3];
                for (int i = 0; i < 3; i++) { p[i] = a[n][i] + (b[n][i] - a[n][i]) * f; q[i] = a[m][i] + (b[m][i] - a[m][i]) * f; o[i] = a[m][i] + (b[m][i] - a[m][i]) * g; }
                run(pile, p, q, false);
                if (r.nextDouble() < 0.6) run(pile, p, o, false);
            }
        }
    }

    private void lamps(Masonry pile, RandomSource r) {
        bowl(pile, cold, 3.6, false, (r.nextDouble() - 0.5) * 0.5);
        bowl(pile, lamp, 3.9, true, 0);
    }

    /** A bowl of beaten copper round the mast. One still burns, and its smoke can be seen from far off. */
    private void bowl(Masonry pile, int y, double wide, boolean lit, double tilt) {
        double mx = x + 0.5 + sway(y) * Math.cos(fell), mz = z + 0.5 + sway(y) * Math.sin(fell);
        for (int px = (int) (mx - wide - 2); px <= mx + wide + 2; px++) for (int pz = (int) (mz - wide - 2); pz <= mz + wide + 2; pz++) {
            double dx = px + 0.5 - mx, dz = pz + 0.5 - mz, d = Math.hypot(dx, dz), k = noise.hash(px + y, pz, 642);
            if (d > wide + 0.9) continue;
            int at = y + (int) Math.round(tilt * dx);
            BlockState copper = BOWL[(int) (k * BOWL.length)];
            if (d > wide - 0.4) { pile.put(px, at, pz, copper); if (!lit && k > 0.35) pile.put(px, at + 1, pz, copper); continue; }
            pile.put(px, at - 1, pz, copper);
            if (d > wide - 1.4 && pile.get(px, at, pz) == null) pile.put(px, at, pz, copper);
            if (!lit) { if (d <= wide - 1.4) pile.put(px, at, pz, k < 0.6 ? GRAVEL : named("coarse_dirt")); continue; }
            if (d > wide - 1.4) continue;
            pile.put(px, at - 1, pz, d < 1.3 ? named("hay_block") : copper);
            pile.put(px, at, pz, d < 1.3 ? named("campfire").setValue(BlockStateProperties.SIGNAL_FIRE, true) : named(k < 0.6 ? "ochre_froglight" : "shroomlight"));
        }
    }

    /** From the landing at the end of the stair out to the lamp. */
    private void bridge(Masonry pile, RandomSource r) {
        double a = angle(end * span), s = shift(lamp - top), d = inner(lamp - top) + 2.5;
        double ax = x + 0.5 + s * leanX + d * Math.cos(a), az = z + 0.5 + s * leanZ + d * Math.sin(a), mx = x + 0.5 + sway(lamp) * Math.cos(fell), mz = z + 0.5 + sway(lamp) * Math.sin(fell);
        double length = Math.hypot(mx - ax, mz - az), ux = (mx - ax) / length, uz = (mz - az) / length;
        for (int px = (int) Math.min(ax, mx) - 3; px <= Math.max(ax, mx) + 3; px++) for (int pz = (int) Math.min(az, mz) - 3; pz <= Math.max(az, mz) + 3; pz++) {
            double t = (px + 0.5 - ax) * ux + (pz + 0.5 - az) * uz, off = (px + 0.5 - ax) * uz - (pz + 0.5 - az) * ux, k = noise.hash(px, pz, 643);
            if (t < 0 || t > length - 3.4 || Math.abs(off) > 1.5) continue;
            for (int h = 1; h <= 3; h++) { BlockState there = pile.get(px, lamp + h, pz); if (there != null && !there.isAir()) pile.put(px, lamp + h, pz, AIR); }
            if (pile.solid(px, lamp, pz) || Math.abs(off) > 0.8 && k < 0.15) continue;
            pile.put(px, lamp, pz, PLANK);
            if (Math.abs(off) < 0.8) pile.put(px, lamp - 1, pz, BEAM.setValue(BlockStateProperties.AXIS, Math.abs(ux) > Math.abs(uz) ? Direction.Axis.X : Direction.Axis.Z));
            if (Math.abs(off) > 0.9 && k > 0.45 && t > 2) pile.put(px, lamp + 1, pz, RAIL);
        }
    }

    // What fell, and what is left inside --------------------------------------------------------

    /** Lengths of the spire, each a piece of a round wall, half sunk where they came to rest. */
    private void fallen(Masonry pile, RandomSource r) {
        int many = 3 + r.nextInt(3);
        double out = rim() + 11;
        for (int n = 0; n < many; n++) {
            double size = 6 + 3 * r.nextDouble(), length = 10 + 13 * r.nextDouble(), a = fell + (n % 2 == 0 ? 1 : -1) * (0.22 + 0.5 * r.nextDouble()), turned = a + (r.nextDouble() - 0.5) * 1.3;
            double cx = x + out * Math.cos(a), cz = z + out * Math.sin(a);
            out += 6 + 8 * r.nextDouble();
            if (aside(cx, cz) < 5 + length / 2 || out > WIDE - 50) continue;
            double ax = Math.cos(turned), az = Math.sin(turned), y = dug((int) cx, (int) cz);
            double sl = Math.clamp((dug((int) (cx + 7 * ax), (int) (cz + 7 * az)) - dug((int) (cx - 7 * ax), (int) (cz - 7 * az))) / 14.0, -0.8, 0.8), m = Math.sqrt(1 + sl * sl), arc = 0.7 + 0.45 * r.nextDouble();
            // Curved side up, and tipped a little.
            double tip = (r.nextDouble() - 0.5) * 0.9, sx = -az, sz = ax, reach = length / 2 + size + 2;
            int course = r.nextInt(5) - 2, w = (int) reach + 1;
            for (int px = (int) cx - w; px <= cx + w; px++) for (int pz = (int) cz - w; pz <= cz + w; pz++) for (int py = (int) (y - size - 6); py <= y + size + 8; py++) {
                double dx = px + 0.5 - cx, dy = py - (y - size * 0.62), dz = pz + 0.5 - cz, t = (dx * ax + dz * az + dy * sl) / m, up = (dy - (dx * ax + dz * az) * sl) / m, side = dx * sx + dz * sz;
                double d = Math.hypot(up, side), turn = Math.abs(Math.atan2(side, up) - tip), k = rough(px, py, pz, 5, 3000 + 900 * n);
                if (Math.abs(d - size) > 1.6 || turn > arc * (0.7 + 0.6 * k) || Math.abs(t) > length / 2 * (0.7 + 0.6 * k) || py < dug(px, pz) - 3) continue;
                boolean white = Math.abs(t - course * 2.5 + 3 * Math.atan2(side, up)) < 1.2;
                double one = noise.hash(px * 5L + py, pz, 650);
                pile.put(px, py, pz, white ? WHITE[(int) (one * WHITE.length)] : wall(px, py, pz, 0));
            }
        }
        // Lumps of it all about, most of them under where it stood.
        for (int n = 60 + r.nextInt(50); n > 0; n--) {
            double a = r.nextInt(3) > 0 ? fell + r.nextGaussian() * 0.6 : r.nextDouble() * 2 * Math.PI, d = rim() + 2 + Math.abs(r.nextGaussian()) * 24, size = 0.7 + 2 * r.nextDouble() * r.nextDouble();
            double cx = x + d * Math.cos(a), cz = z + d * Math.sin(a);
            if (d > WIDE - 25 || aside(cx, cz) < 4 + size) continue;
            int y = dug((int) Math.floor(cx), (int) Math.floor(cz)), w = (int) Math.ceil(size);
            for (int i = -w; i <= w; i++) for (int j = -w; j <= w; j++) for (int h = -w; h <= w; h++) if (i * i + j * j + 1.6 * h * h <= size * size + 0.3)
                pile.put((int) Math.floor(cx) + i, y + h + 1, (int) Math.floor(cz) + j, SCREE[(int) (noise.hash(n * 9 + i, j * 5 + h, 651) * SCREE.length)] == GRAVEL ? stone.rubble() : noise.hash(n, i + j + h, 652) < 0.3 ? stone.wall()[0] : stone.rubble());
        }
    }

    private void court(Masonry pile, RandomSource r) {
        // A well, choked long ago.
        double d = inner - 4;
        int wx = (int) Math.floor(x + 0.5 + d * Math.cos(wellAt)), wz = (int) Math.floor(z + 0.5 + d * Math.sin(wellAt));
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
            double q = Math.hypot(i, j);
            if (q > 2.3) continue;
            for (int h = -3; h <= 0; h++) pile.put(wx + i, top + h, wz + j, q < 1.2 ? GRAVEL : stone.wall()[0]);
            if (q >= 1.2 && noise.hash(wx + i, wz + j, 660) > 0.25) pile.put(wx + i, top + 1, wz + j, stone.rubble());
        }
        // Stores for the fires, along the wall.
        for (int n = 4 + r.nextInt(4), k = 0; n > 0 && k < 40; k++) {
            double a = angle(0.12 + 0.6 * r.nextDouble());
            int px = (int) Math.floor(x + 0.5 + (inner - 1.7) * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + (inner - 1.7) * Math.sin(a));
            if (Math.hypot(px - wx, pz - wz) < 4 || pile.solid(px, top + 1, pz)) continue;
            if (n == 1) store(pile, r, px, top + 1, pz, Blocks.CHEST.defaultBlockState(), "chest", "elysium_atlas:chests/court/hoard");
            else if (n == 2) store(pile, r, px, top + 1, pz, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP), "barrel", "elysium_atlas:chests/court/store");
            else for (int h = 1 + r.nextInt(2); h > 0; h--) pile.put(px, top + h, pz, BEAM.setValue(BlockStateProperties.AXIS, r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z));
            n--;
        }
    }

    // The camp ----------------------------------------------------------------------------------

    private static final Identifier MAILBOX = Identifier.fromNamespaceAndPath("envelope", "mailbox"), PIGEONHOLE = Identifier.fromNamespaceAndPath("envelope", "spruce_pigeonhole"),
            GLIDER = Identifier.fromNamespaceAndPath("reliable_gliders", "glider");

    /** Things that show what a traveler can do too: animals penned with the hay that tames them, and a loft with a letter to send. */
    private void camp(Masonry pile, RandomSource r) {
        if (!mounts.isEmpty()) penned(pile, r);
        if (BuiltInRegistries.BLOCK.containsKey(MAILBOX)) loft(pile, r);
    }

    private double fence(double a) { return pen - 0.7 + 1.1 * noise.even(penX + 5 * Math.cos(a), penZ + 5 * Math.sin(a), 4, 640); }

    private void penned(Masonry pile, RandomSource r) {
        int w = (int) pen + 2, mx = (int) Math.floor(penX), mz = (int) Math.floor(penZ);
        Direction out = Direction.getApproximateNearest(Math.cos(penWay), 0, Math.sin(penWay));
        int[] gate = null;
        for (int px = mx - w; px <= mx + w; px++) for (int pz = mz - w; pz <= mz + w; pz++) {
            double dx = px + 0.5 - penX, dz = pz + 0.5 - penZ, d = Math.hypot(dx, dz), a = Math.atan2(dz, dx), f = fence(a);
            if (d > f) continue;
            // The outermost cells inside the line, corners too, so that each rail has the next one beside it.
            boolean edge = false;
            for (int k = 0; k < 9; k++) { double ex = dx + k % 3 - 1, ez = dz + k / 3 - 1; edge |= Math.hypot(ex, ez) > fence(Math.atan2(ez, ex)); }
            int y = dug(px, pz) + 1;
            if (edge) {
                // Higher where the hay lies: an elk would climb it and step over.
                boolean post = noise.hash(px, pz, 641) < 0.16 || Math.abs(Math.IEEEremainder(a - penWay - Math.PI, 2 * Math.PI)) < 1.25;
                pile.put(px, y, pz, RAIL);
                if (post) pile.put(px, y + 1, pz, RAIL);
                // In a straight stretch only, so that it closes.
                Direction side = out.getClockWise();
                boolean straight = Math.abs(Math.IEEEremainder(a - penWay, 2 * Math.PI)) < 0.7;
                if (straight && (gate == null || Math.abs(dx * side.getStepX() + dz * side.getStepZ()) < Math.abs((gate[0] + 0.5 - penX) * side.getStepX() + (gate[2] + 0.5 - penZ) * side.getStepZ()))
                        && dx * out.getStepX() + dz * out.getStepZ() > 0) gate = new int[]{px, y, pz};
            }
        }
        if (gate != null) { pile.put(gate[0], gate[1], gate[2], named("spruce_fence_gate").setValue(BlockStateProperties.HORIZONTAL_FACING, out)); pile.put(gate[0], gate[1] + 1, gate[2], AIR); }
        // Hay heaped against the far side, under a bit of roof, and water.
        double back = penWay + Math.PI;
        for (int k = -2; k <= 2; k++) {
            double a = back + k * 0.36;
            int px = (int) Math.floor(penX + (pen - 2.3) * Math.cos(a)), pz = (int) Math.floor(penZ + (pen - 2.3) * Math.sin(a)), y = dug(px, pz) + 1;
            if (k == 2) { pile.put(px, y, pz, Blocks.WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON, 3)); continue; }
            pile.put(px, y, pz, named("hay_block").setValue(BlockStateProperties.AXIS, r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z));
            if (r.nextInt(3) == 0) pile.put(px, y + 1, pz, named("hay_block"));
        }
        // Whichever of them is most at home here.
        String kind = mounts.entrySet().stream().max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).orElseThrow().getKey();
        for (int n = 2 + r.nextInt(2); n > 0; n--) {
            CompoundTag one = being("horse", r);
            one.putString("id", kind);
            one.putBoolean("PersistenceRequired", true);
            double a = r.nextDouble() * 2 * Math.PI, d = 1.5 * r.nextDouble();
            int px = (int) Math.floor(penX + d * Math.cos(a)), pz = (int) Math.floor(penZ + d * Math.sin(a));
            pile.live(px, dug(px, pz) + 1, pz, one);
        }
    }

    /** Pigeonholes on posts by the path, a mailbox under them with a letter in it for the one by the lamp, and a barrel of seeds: a bird flies as soon as it is given some. */
    private void loft(Masonry pile, RandomSource r) {
        double a = penWay + 0.95 * (r.nextBoolean() ? 1 : -1), d = pen + 1.2;
        int px = (int) Math.floor(penX + d * Math.cos(a)), pz = (int) Math.floor(penZ + d * Math.sin(a)), y = dug(px, pz) + 1;
        Direction out = Direction.getApproximateNearest(Math.cos(penWay), 0, Math.sin(penWay));
        // Two holes side by side on posts, under a bit of roof; the second stands away from the pen.
        Direction side = out.getClockWise();
        if ((px + 0.5 - penX) * side.getStepX() + (pz + 0.5 - penZ) * side.getStepZ() < 0) side = side.getOpposite();
        int bx = px + side.getStepX(), bz = pz + side.getStepZ();
        pile.put(px, y, pz, RAIL); pile.put(px, y + 1, pz, RAIL); pile.put(bx, y + 1, bz, RAIL);
        BlockState hole = BuiltInRegistries.BLOCK.getValue(PIGEONHOLE).defaultBlockState();
        for (int k = 0; k < 2; k++) {
            int hx = k == 0 ? px : bx, hz = k == 0 ? pz : bz;
            pile.put(hx, y + 2, hz, hole.setValue(BlockStateProperties.HORIZONTAL_FACING, out));
            pile.put(hx, y + 3, hz, named("spruce_slab"));
            CompoundTag tag = new CompoundTag(), bird = new CompoundTag(), who = new CompoundTag();
            tag.putString("id", "envelope:pigeonhole");
            who.putString("id", "envelope:pigeon");
            bird.put("entity_data", who); bird.putInt("slot", 0); bird.putInt("min_ticks_inside", 200 + r.nextInt(400)); bird.putInt("ticks_inside", 0);
            net.minecraft.nbt.ListTag birds = new net.minecraft.nbt.ListTag();
            birds.add(bird);
            tag.put("pigeons", birds);
            pile.tag(hx, y + 2, hz, tag);
        }
        CompoundTag letter = new CompoundTag(), more = new CompoundTag(), to = new CompoundTag(), seeds = item("wheat_seeds"), barrel = new CompoundTag();
        letter.putString("id", "envelope:sealed_letter"); letter.putInt("count", 1);
        to.putString("type", "block"); to.putString("id", "Lamp");
        more.put("envelope:mail_address_tag", to);
        letter.put("components", more);
        mailbox(pile, px + out.getStepX(), y, pz + out.getStepZ(), out, "Camp", letter);
        pile.put(bx, y, bz, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        seeds.putInt("count", 6 + r.nextInt(8)); seeds.putByte("Slot", (byte) r.nextInt(27));
        net.minecraft.nbt.ListTag kept = new net.minecraft.nbt.ListTag();
        kept.add(seeds);
        barrel.putString("id", "minecraft:barrel"); barrel.put("Items", kept);
        pile.tag(bx, y, bz, barrel);
        cells.stream().filter(Cell::whole).max(java.util.Comparator.comparingInt(Cell::floor)).ifPresent(c -> {
            // Beside its door, clear of what else is kept there.
            double door = Math.atan2(z + 0.5 + shift(c.floor - top) * leanZ - c.cz, x + 0.5 + shift(c.floor - top) * leanX - c.cx), far = door + 2.6;
            mailbox(pile, (int) Math.floor(c.cx + (c.size - 1.7) * Math.cos(far)), c.floor + 1, (int) Math.floor(c.cz + (c.size - 1.7) * Math.sin(far)), Direction.getApproximateNearest(Math.cos(door), 0, Math.sin(door)), "Lamp");
        });
    }

    private static void mailbox(Masonry pile, int px, int y, int pz, Direction facing, String name, CompoundTag... kept) {
        pile.put(px, y, pz, BuiltInRegistries.BLOCK.getValue(MAILBOX).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing));
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "envelope:mailbox");
        tag.putString("address", name);
        net.minecraft.nbt.ListTag items = new net.minecraft.nbt.ListTag();
        for (int k = 0; k < kept.length; k++) { kept[k].putByte("Slot", (byte) k); items.add(kept[k]); }
        tag.put("Items", items);
        pile.tag(px, y, pz, tag);
    }

    // Those who still keep it -------------------------------------------------------------------

    private static final int BLUE = 0x2F5BE0;
    private static final String[][] PARTS = {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}};

    private enum Keeper { LAMPLIGHTER, ARCHER, WATCHER, CAPTAIN, GIANT }
    /** One sort that a spawner may send. */
    private record Post(Keeper who, int weight) {}

    /**
     * Its keepers froze at their posts, all of them strays in blue. Lamplighters and archers hold the court, with one giant of
     * them; watchers with gliders the highest whole cell; the captain the lamp. On the path up, where the ground is open, one or two
     * ride what lives about the place.
     */
    private void guards(Masonry pile, RandomSource r) {
        double a = wellAt + Math.PI, g = wellAt + Math.PI * (0.5 + 0.2 * r.nextDouble());
        keepers(pile, about(a, inner - 5, 0), top + 1, 3 + r.nextInt(2), 2, List.of(new Post(Keeper.LAMPLIGHTER, 2), new Post(Keeper.ARCHER, 3)));
        keepers(pile, about(g, inner - 5, 0), top + 1, 1, 1, List.of(new Post(Keeper.GIANT, 1)));
        cells.stream().filter(Cell::whole).max(java.util.Comparator.comparingInt(Cell::floor)).ifPresent(c ->
                keepers(pile, new int[]{(int) Math.floor(c.cx), (int) Math.floor(c.cz)}, c.floor + 1, 2, 1, List.of(new Post(Keeper.WATCHER, 1))));
        double e = angle((end + 0.02) * span), d = inner(lamp - top) + thickness(lamp - top) - 0.9;
        keepers(pile, about(e, d, shift(lamp - top)), lamp + 1, 1, 1, List.of(new Post(Keeper.CAPTAIN, 1)));
        double[] on = path(PATH * (0.35 + 0.2 * r.nextDouble()));
        int[] at = {(int) Math.floor(on[0]), (int) Math.floor(on[1])};
        keepers(pile, at, dug(at[0], at[1]) + 1, 2 + r.nextInt(2), 1, List.of(new Post(Keeper.ARCHER, 2), new Post(Keeper.LAMPLIGHTER, 1)));
        // Riders are there from the start and come but once: a trial spawner would wait for the animal's death too, before it paid.
        if (mounts.isEmpty()) return;
        List<String> animals = new ArrayList<>();
        mounts.forEach((animal, weight) -> { for (int k = 0; k < weight; k++) animals.add(animal); });
        for (int n = 1 + r.nextInt(2); n > 0; n--) {
            CompoundTag rider = keeper(Keeper.ARCHER);
            rider.putBoolean("PersistenceRequired", true);
            CompoundTag mount = Mounts.under(animals.get(r.nextInt(animals.size())), rider, r);
            mount.putBoolean("PersistenceRequired", true);
            double[] p = path(rim() + 10 + n * 16 + 6 * r.nextDouble());
            int px = (int) Math.floor(p[0]), pz = (int) Math.floor(p[1]);
            pile.live(px, dug(px, pz) + 1, pz, mount);
        }
    }
    private int[] about(double angle, double d, double s) { return new int[]{(int) Math.floor(x + 0.5 + s * leanX + d * Math.cos(angle)), (int) Math.floor(z + 0.5 + s * leanZ + d * Math.sin(angle))}; }

    private static void keepers(Masonry pile, int[] at, int y, int all, int atOnce, List<Post> posts) {
        CompoundTag tag = dev.elysium.atlas.site.StationSpawners.tag("stray", all, atOnce, "elysium_atlas:spawners/gate");
        tag.putString("id", "minecraft:trial_spawner");
        net.minecraft.nbt.ListTag choices = new net.minecraft.nbt.ListTag();
        for (Post p : posts) {
            CompoundTag choice = new CompoundTag(), data = new CompoundTag(), who = keeper(p.who);
            data.put("entity", who);
            choice.putInt("weight", p.weight);
            choice.put("data", data);
            choices.add(choice);
        }
        for (String config : new String[]{"normal_config", "ominous_config"}) tag.getCompoundOrEmpty(config).put("spawn_potentials", choices.copy());
        pile.put(at[0], y, at[1], Blocks.TRIAL_SPAWNER.defaultBlockState());
        pile.tag(at[0], y, at[1], tag);
    }

    /** A stray dressed for its post. All have something on their heads, or the day would burn them. None of it is dropped. */
    private static CompoundTag keeper(Keeper who) {
        CompoundTag one = new CompoundTag(), worn = new CompoundTag(), none = new CompoundTag();
        one.putString("id", "minecraft:stray");
        for (String[] part : PARTS) {
            boolean head = part[0].equals("head");
            switch (who) {
                case LAMPLIGHTER -> { if (head || part[0].equals("legs")) worn.put(part[0], armor(head ? "chainmail" : "leather", part, null)); }
                case ARCHER, WATCHER -> worn.put(part[0], armor("chainmail", part, null));
                case CAPTAIN -> worn.put(part[0], head ? banner() : armor("iron", part, "matcha:steel"));
                case GIANT -> worn.put(part[0], armor(head ? "diamond" : "iron", part, head || part[0].equals("chest") ? null : "matcha:steel"));
            }
        }
        worn.put("mainhand", item(switch (who) { case LAMPLIGHTER -> "torch"; case ARCHER, WATCHER -> "bow"; case CAPTAIN -> "iron_sword"; case GIANT -> "iron_axe"; }));
        if (who == Keeper.CAPTAIN) worn.put("offhand", item("lantern"));
        for (String slot : worn.keySet()) none.putFloat(slot, 0);
        if (who == Keeper.WATCHER && BuiltInRegistries.ITEM.containsKey(GLIDER)) {
            // Knocked off the ledge, it sails down. Now and then the glider can be had.
            CompoundTag glider = item("glider"), dye = new CompoundTag(), sail = new CompoundTag();
            glider.putString("id", GLIDER.toString());
            dye.putInt("minecraft:dyed_color", BLUE);
            glider.put("components", dye);
            worn.put("offhand", glider);
            none.putFloat("offhand", 0.15f);
            sail.putString("id", "minecraft:slow_falling"); sail.putInt("duration", -1); sail.putBoolean("show_particles", false);
            net.minecraft.nbt.ListTag effects = new net.minecraft.nbt.ListTag();
            effects.add(sail);
            one.put("active_effects", effects);
        }
        one.put("equipment", worn);
        one.put("drop_chances", none);
        // The lamplighters go down in a blow or two. The giant is slow, and takes three times as many as a stray.
        if (who == Keeper.LAMPLIGHTER) strong(one, 10, null);
        if (who == Keeper.GIANT) strong(one, 60, new double[]{1.5, 0.6, 0.2});
        return one;
    }

    private static void strong(CompoundTag one, float health, double[] build) {
        net.minecraft.nbt.ListTag all = new net.minecraft.nbt.ListTag();
        all.add(attribute("max_health", health));
        if (build != null) { all.add(attribute("scale", build[0])); all.add(attribute("knockback_resistance", build[1])); all.add(attribute("movement_speed", build[2])); }
        one.put("attributes", all);
        one.putFloat("Health", health);
    }
    private static CompoundTag attribute(String of, double base) {
        CompoundTag a = new CompoundTag();
        a.putString("id", "minecraft:" + of);
        a.putDouble("base", base);
        return a;
    }

    private static CompoundTag item(String name) {
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:" + name);
        item.putInt("count", 1);
        return item;
    }

    /** A piece in the kingdom's blue, trimmed with gold. Matcha's own metals are vanilla's pieces that look different when worn. */
    private static CompoundTag armor(String of, String[] part, String look) {
        CompoundTag item = item(of + "_" + part[1]), more = new CompoundTag(), trim = new CompoundTag();
        more.putInt("minecraft:dyed_color", BLUE);
        trim.putString("material", "minecraft:gold"); trim.putString("pattern", "minecraft:rib");
        more.put("minecraft:trim", trim);
        if (look != null) { CompoundTag worn = new CompoundTag(); worn.putString("slot", part[0]); worn.putString("asset_id", look); more.put("minecraft:equippable", worn); }
        item.put("components", more);
        return item;
    }

    /** The lamp over the fires below it, gold on blue. */
    private static net.minecraft.nbt.ListTag signs() {
        net.minecraft.nbt.ListTag signs = new net.minecraft.nbt.ListTag();
        for (String of : new String[]{"circle", "triangles_bottom"}) { CompoundTag sign = new CompoundTag(); sign.putString("pattern", "minecraft:" + of); sign.putString("color", "yellow"); signs.add(sign); }
        return signs;
    }
    private static CompoundTag banner() {
        CompoundTag item = item("blue_banner"), more = new CompoundTag();
        more.put("minecraft:banner_patterns", signs());
        item.put("components", more);
        return item;
    }

    // Time --------------------------------------------------------------------------------------

    /** Moss on what lies open to the sky, off the ways. */
    private void moss(Masonry pile) {
        double share = Math.clamp(0.05 + 0.25 * decay.green() + 0.3 * decay.moss() - 0.3 * decay.dust(), 0.03, 0.45);
        List<int[]> open = new ArrayList<>();
        pile.each((px, y, pz, state) -> { if (state.isSolidRender() && y > dug(px, pz) && pile.get(px, y + 1, pz) == null && noise.even(px, pz + y * 0.3, 6, 670) < share && !(state.getBlock() == PLANK.getBlock()) && !state.is(BEAM.getBlock())) open.add(new int[]{px, y, pz}); });
        for (int[] p : open) pile.put(p[0], p[1] + 1, p[2], named("moss_carpet"));
    }

    /** Bars and rails reach for what stands beside them. */
    private static void join(Masonry pile) {
        Map<int[], BlockState> made = new LinkedHashMap<>();
        pile.each((px, y, pz, state) -> {
            boolean rail = state.is(RAIL.getBlock());
            if (!rail && !state.is(BARS.getBlock()) && !state.is(RUSTED_BARS.getBlock())) return;
            BlockState s = state;
            for (int n = 0; n < 4; n++) {
                BlockState o = pile.get(px + WAYS[n].getStepX(), y, pz + WAYS[n].getStepZ());
                s = s.setValue(SIDES[n], o != null && (o.isSolidRender() || (rail ? o.is(RAIL.getBlock()) : o.is(BARS.getBlock()) || o.is(RUSTED_BARS.getBlock()))));
            }
            made.put(new int[]{px, y, pz}, s);
        });
        made.forEach((p, s) -> pile.put(p[0], p[1], p[2], s));
    }
}
