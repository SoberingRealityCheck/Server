package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A house by itself outside the walls, its door to the lane, with the yard its trade needs. A farm also has a barn and a
 * well, and a miller a windmill: a round tower that narrows upwards, with what is left of its sails.
 */
final class Homestead extends Ruin {
    static final int WIDE = 44;
    private static final BlockState SPAR = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), LATH = Blocks.SPRUCE_FENCE.defaultBlockState();

    final Trade trade;
    private final List<Cottage> houses = new ArrayList<>();
    /** Direction of the lane. */
    private final double toward;
    private final double[] mill;
    private final int[] well;

    /** @param toward the direction of the lane it stands by, in radians */
    Homestead(int x, int z, double toward, Trade trade, long seed, double gloom, boolean lived, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, gloom, lived, noise, decay, land);
        this.trade = trade; this.toward = toward;
        RandomSource r = RandomSource.create(seed ^ 0x484F4D45L);
        boolean alongX = Math.abs(Math.cos(toward)) < 0.707;
        int door = (alongX ? Math.sin(toward) : Math.cos(toward)) > 0 ? 1 : -1, half = 4 + r.nextInt(2);
        houses.add(house(r, x, z, half + 3 + r.nextInt(4), half, alongX, door, 3 + r.nextInt(2), trade));
        double side = r.nextBoolean() ? 1 : -1, c = Math.cos(toward), s = Math.sin(toward);
        if (trade == Trade.FARM) {
            // The barn stands across the yard's end, longer and taller than the house.
            int bx = (int) (x - s * side * 21 + c * 4), bz = (int) (z + c * side * 21 + s * 4);
            houses.add(house(r, bx, bz, 11 + r.nextInt(3), 6, !alongX, (alongX ? -Math.signum(-s * side) : -Math.signum(c * side)) > 0 ? 1 : -1, 5 + r.nextInt(2), null));
        }
        mill = trade == Trade.MILLER ? new double[]{Math.floor(x - s * side * 20 - c * 3) + 0.5, Math.floor(z + c * side * 20 - s * 3) + 0.5, 5.6 + r.nextDouble(), 17 + r.nextInt(6), r.nextDouble() * 2 * Math.PI, r.nextDouble()} : null;
        well = trade == Trade.FARM || r.nextInt(3) == 0 ? new int[]{(int) (x + s * side * 14 + c * 7), (int) (z - c * side * 14 + s * 7)} : null;
    }

    private Cottage house(RandomSource r, int hx, int hz, int length, int half, boolean alongX, int door, int eaves, Trade of) {
        return new Cottage(hx, hz, (int) Math.round(eased(hx, hz)), length, half, alongX, r.nextBoolean() ? 1 : -1, eaves, whole(r), door, of);
    }

    private double whole(RandomSource r) { double roll = r.nextDouble(); return lived ? 1 : Math.clamp(0.1 + 0.95 * roll - 0.25 * gloom, 0, 1); }

    private double eased(double px, double pz) {
        double sum = 0;
        for (int i = 0; i < 9; i++) sum += land.applyAsDouble(px + 7 * (i % 3 - 1), pz + 7 * (i / 3 - 1));
        return sum / 9;
    }

    /** Blocks from the nearest thing built, at least. */
    private double near(double px, double pz) {
        double off = 1e9;
        for (Cottage h : houses) off = Math.min(off, Math.max(-9, h.outside(px, pz)));
        if (mill != null) off = Math.min(off, Math.hypot(px - mill[0], pz - mill[1]) - mill[2] - 1);
        if (well != null) off = Math.min(off, Math.hypot(px - well[0] - 0.5, pz - well[1] - 0.5) - 2);
        return off;
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, d = Math.hypot(px - x, pz - z);
        if (d > WIDE) return natural;
        double off = near(cx, cz);
        if (off > 20) return natural;
        double t = Math.clamp((20 - off) / 5, 0, 1) * Math.clamp((WIDE - d) / 5, 0, 1), h = natural * (1 - t) + eased(cx, cz) * t;
        h = Cottage.level(houses, cx, cz, h);
        if (mill != null) { double k = Math.clamp((Math.hypot(cx - mill[0], cz - mill[1]) - mill[2] - 2) / 5, 0, 1); h = Math.round(eased(mill[0], mill[1])) * (1 - k) + h * k; }
        return Math.round(h);
    }

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, mix = 0.6 * noise.even(px, pz, 5, 741) + 0.4 * noise.hash(px, pz, 742);
        for (Cottage h : houses) if (h.outside(cx, cz) < 0) return mix < 0.7 - 0.35 * decay.green() * (1 - h.whole()) ? h.trade() == null ? Blocks.COARSE_DIRT.defaultBlockState() : paving(px, pz) : null;
        if (mill != null && Math.hypot(cx - mill[0], cz - mill[1]) < mill[2]) return paving(px, pz);
        // The yard is trodden before the door, and a path leads out to the lane.
        double dx = cx - x - 0.5, dz = cz - z - 0.5, u = dx * Math.cos(toward) + dz * Math.sin(toward), w = Math.abs(-dx * Math.sin(toward) + dz * Math.cos(toward));
        double off = near(cx, cz), bare = u > 0 && w < 1.7 + noise.at(px, pz, 6, 743) && u < 30 ? 0.8 : off < 7 && u > 0 ? 0.55 - 0.05 * off : 0.12;
        return off < 18 && mix < bare * (1 - 0.4 * decay.green()) ? mix < bare * 0.35 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState() : null;
    }

    @Override double trees(int px, int pz) { return Math.clamp((near(px + 0.5, pz + 0.5) - 8) / 14, 0, 1); }
    @Override boolean covers(int px, int pz) { return near(px + 0.5, pz + 0.5) < 2; }
    @Override int summit() { return base + 60; }
    @Override String plan() { return trade.name().toLowerCase() + " at " + x + " " + base + " " + z; }
    @Override protected boolean black(int px, int y, int pz) { return gloom > 0.7 && noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 15, 744) > 1.6 - 0.85 * gloom; }

    @Override boolean open(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, dx = cx - x - 0.5, dz = cz - z - 0.5, u = dx * Math.cos(toward) + dz * Math.sin(toward), w = Math.abs(-dx * Math.sin(toward) + dz * Math.cos(toward));
        return near(cx, cz) > 0.6 && near(cx, cz) < 14 && Math.hypot(dx, dz) < WIDE - 7 && (u < 0 || w > 2.2);
    }

    /** One small flag by the way in, at some of them. */
    @Override protected List<int[]> flagged() { return noise.hash(x, z, 773) < 0.45 ? beside(new double[]{x + 19 * Math.cos(toward), z + 19 * Math.sin(toward)}, new double[]{x, z}, 0, 4).subList(0, 1) : List.of(); }
    @Override int[] approach() { return new int[]{(int) (x + 26 * Math.cos(toward)), (int) (z + 26 * Math.sin(toward))}; }
    @Override java.util.Map<String, int[]> landmarks() {
        var marks = new java.util.LinkedHashMap<String, int[]>();
        marks.put("house", new int[]{x, houses.get(0).floor() + 1, z});
        if (houses.size() > 1) marks.put("barn", new int[]{houses.get(1).x(), houses.get(1).floor() + 1, houses.get(1).z()});
        if (mill != null) marks.put("mill", new int[]{(int) Math.floor(mill[0]), (int) Math.round(eased(mill[0], mill[1])) + 1, (int) Math.floor(mill[1])});
        return marks;
    }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x59415244L);
        Masonry pile = new Masonry(base);
        for (Cottage h : houses) if (h.trade() != null) h.build(this, pile, r); else { h.build(this, pile, r); barn(pile, r, h); }
        if (mill != null) mill(pile, r);
        if (well != null) well(pile);
        Trades.dress(this, pile, r, houses.get(0), r.nextInt(3) == 0);
        ivy(pile, r);
        flags(pile);
        return pile.finish(this::dug);
    }

    /** Hay up to the eaves at one end, less every year, and doors wide enough for a cart. */
    private void barn(Masonry pile, RandomSource r, Cottage h) {
        for (int i = -2; i <= 2; i++) for (int j = -1; j <= 1; j += 2) for (int k = 1; k <= 4; k++) {
            int px = h.alongX() ? h.x() + i : h.x() + j * h.half(), pz = h.alongX() ? h.z() + j * h.half() : h.z() + i;
            for (int in = 0; in < 2; in++) { int qx = h.alongX() ? px : px - j * in, qz = h.alongX() ? pz - j * in : pz; if (pile.get(qx, h.floor() + k, qz) != null) pile.put(qx, h.floor() + k, qz, AIR); }
        }
        for (int t = 2 - h.length(); t < -2; t++) for (int b = 2 - h.half(); b <= h.half() - 2; b++) {
            int px = h.alongX() ? h.x() + t * h.round() : h.x() + b, pz = h.alongX() ? h.z() + b : h.z() + t * h.round();
            double high = 4.5 * (1 - (t + h.length()) / (h.length() - 1.0)) + 2.2 * noise.at(px, pz, 4, 745) - 1.5 * gloom;
            for (int k = 1; k <= high; k++) { BlockState there = pile.get(px, h.floor() + k, pz); if (there == null || there.isAir()) pile.put(px, h.floor() + k, pz, Blocks.HAY_BLOCK.defaultBlockState()); }
        }
    }

    /** A ring of stone about water, under what is left of a small roof. */
    private void well(Masonry pile) {
        int foot = dug(well[0], well[1]);
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
            double d = Math.hypot(i, j);
            int px = well[0] + i, pz = well[1] + j;
            if (d > 2.3) continue;
            for (int k = -5; k <= 1; k++) {
                BlockState state = d > 1.2 ? k == 1 ? trim(px, foot + k, pz) : wall(px, foot + k, pz, 8) : k < -3 ? wall(px, foot + k, pz, 8) : k < -1 ? Blocks.WATER.defaultBlockState() : AIR;
                pile.put(px, foot + k, pz, state);
            }
        }
        if (!lived && noise.hash(well[0], well[1], 746) > 0.6) return;
        for (int side = -1; side <= 1; side += 2) for (int k = 2; k <= 3; k++) pile.put(well[0] + 2 * side, foot + k, well[1], LATH);
        for (int i = -2; i <= 2; i++) pile.put(well[0] + i, foot + 4, well[1], SPAR.setValue(RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X));
    }

    /** The windmill: walls that lean in, a cap, and four sails of lath on spars, not all of them whole. */
    private void mill(Masonry pile, RandomSource r) {
        double radius = mill[2], high = mill[3], face = mill[4], lost = mill[5] < 0.3 && !lived ? high * (0.55 + mill[5]) : 1e9;
        int foot = (int) Math.round(eased(mill[0], mill[1])), n = (int) radius + 4;
        double door = Math.atan2(z - mill[1], x - mill[0]);
        for (int px = (int) mill[0] - n; px <= mill[0] + n; px++) for (int pz = (int) mill[1] - n; pz <= mill[1] + n; pz++) {
            double dx = px + 0.5 - mill[0], dz = pz + 0.5 - mill[1], d = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            for (int k = Math.min(dug(px, pz) - foot, 0) - 2; k <= high + 7; k++) {
                int y = foot + k;
                if (k > lost + dx + 2 * noise.at(px, pz, 3, 747)) break;
                double here = radius - 2.2 * Math.clamp(k / high, 0, 1) + Math.clamp((3 - k) * 0.35, 0, 1), front = Math.abs(Math.atan2(Math.sin(a - door), Math.cos(a - door))) * d;
                boolean band = k == high || k > 0 && k % 8 == 0;
                BlockState state = null;
                if (k <= high && d < here + (band ? 0.7 : 0)) {
                    state = band ? trim(px, y, pz) : wall(px, y, pz, 9);
                    if (d < here - 1.4 && k > 0) state = k == 8 && Math.abs(dz) < 0.6 ? SPAR.setValue(RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X) : AIR;
                    if (d > here - 2 && front < 1.2 && k > 0 && k < 5 - front) state = AIR;
                    if (d > here - 2 && k > 10 && k < 13 && Math.abs(Math.sin(2 * (a - door))) * d < 0.8) state = AIR;
                    // The millstone lies where it always did.
                    if (k == 1 && d < 1.6) state = d < 0.6 ? Blocks.GRINDSTONE.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR) : trim(px, y, pz);
                } else if (k > high && d < (radius - 1.4) * Math.sqrt(Math.max(0, 1 - (k - high) / 5.5))) state = Blocks.DARK_OAK_PLANKS.defaultBlockState();
                if (state != null) pile.put(px, y, pz, state);
            }
        }
        if (lost < high) return;
        // The sails turn in the plane across the axle.
        double c = Math.cos(face), s = Math.sin(face), hub = foot + high + 1.5, turned = r.nextDouble() * Math.PI / 2;
        for (double u = 0; u <= radius + 1.6; u += 0.2) for (int k = 0; k < 2; k++) pile.put((int) Math.floor(mill[0] + u * c), (int) hub + k - 1, (int) Math.floor(mill[1] + u * s), SPAR);
        for (int arm = 0; arm < 4; arm++) {
            double a = turned + arm * Math.PI / 2, whole = r.nextInt(3) == 0 && !lived ? 0.25 + 0.4 * r.nextDouble() : 1, long_ = 11 + 0.15 * high;
            for (double q = 0; q <= long_ * whole; q += 0.12) for (double lath = 0; lath <= (q < 2.5 ? 0 : 2.6); lath += 0.4) {
                double across = q * Math.cos(a) - lath * Math.sin(a), up = q * Math.sin(a) + lath * Math.cos(a);
                int px = (int) Math.floor(mill[0] + (radius + 1.4) * c - across * s), pz = (int) Math.floor(mill[1] + (radius + 1.4) * s + across * c), y = (int) Math.floor(hub + up);
                if (lath > 0.7 && !lived && noise.even(px + pz, y, 3, 748) < 0.3 + 0.3 * (1 - whole)) continue;
                BlockState there = pile.get(px, y, pz);
                if (there == null || there.isAir() || there.is(LATH.getBlock())) pile.put(px, y, pz, lath < 0.5 ? SPAR : LATH);
            }
        }
    }
}
