package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a siege broke, long ago. Across the way to the castle lies a ditch with a bank behind it, breached in a place or
 * two; stakes still lean outward along its top. On the far side stand the engines that came against it, facing the bank,
 * and the pits their stones made lie thickest about the breaches. Each side's banners stand on its own ground, so one can
 * read who came, from where, and how far they got.
 */
final class Battlefield extends Ruin {
    static final int WIDE = 92;
    private static final BlockState SOIL = Blocks.COARSE_DIRT.defaultBlockState();
    private static final String[] CLOTH = {"red", "white", "yellow", "blue", "black", "green", "orange", "purple"};
    /** The way to the castle. */
    private final double c, s;
    private final double bend, high;
    /** Breaches in the bank: place along it and half width. */
    private final double[][] breaches;
    /** Pits: place, radius and depth. */
    private final double[][] pits;
    private final double[][] mounds;

    /** @param toward the direction of the castle, in radians */
    Battlefield(int x, int z, double toward, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        c = Math.cos(toward); s = Math.sin(toward);
        RandomSource r = RandomSource.create(seed ^ 0x42415454L);
        bend = 0.002 + 0.004 * r.nextDouble(); high = 2.6 + 1.8 * r.nextDouble();
        breaches = new double[1 + r.nextInt(2)][];
        for (int i = 0; i < breaches.length; i++) breaches[i] = new double[]{(i == 0 ? -1 : 1) * (6 + 28 * r.nextDouble()), 4 + 4 * r.nextDouble()};
        pits = new double[12 + r.nextInt(12)][];
        for (int i = 0; i < pits.length; i++) {
            double[] at = breaches[r.nextInt(breaches.length)];
            pits[i] = new double[]{at[0] + 16 * r.nextGaussian(), 4 + 13 * r.nextGaussian(), 2.5 + 3 * r.nextDouble(), 1.2 + 1.6 * r.nextDouble()};
        }
        mounds = new double[1 + r.nextInt(4)][];
        for (int i = 0; i < mounds.length; i++) mounds[i] = new double[]{(i - (mounds.length - 1) / 2.0) * 19 + 5 * r.nextDouble(), 42 + 14 * r.nextDouble(), 5 + 3 * r.nextDouble()};
    }

    // The field's own measures: v towards the castle, u along the bank.
    private double u(double px, double pz) { return -(px - x) * s + (pz - z) * c; }
    private double v(double px, double pz) { return (px - x) * c + (pz - z) * s + bend * u(px, pz) * u(px, pz); }
    private int px(double u, double v) { return (int) Math.floor(x + (v - bend * u * u) * c - u * s); }
    private int pz(double u, double v) { return (int) Math.floor(z + (v - bend * u * u) * s + u * c); }

    /** Height of the old bank and ditch, of pits and of the mounds, above the natural ground. */
    private double works(double u, double v) {
        double end = Math.clamp((66 - Math.abs(u)) / 10, 0, 1), gap = 1;
        for (double[] b : breaches) gap = Math.min(gap, Math.clamp((Math.abs(u - b[0]) - b[1]) / 4, 0, 1));
        double bank = high * Math.exp(-(v - 11) * (v - 11) / 13) * (0.25 + 0.75 * gap), ditch = 3.2 * Math.exp(-(v - 3) * (v - 3) / 9) * (0.3 + 0.7 * gap);
        double h = end * (bank - ditch);
        for (double[] p : pits) {
            double q = Math.hypot(u - p[0], v - p[1]) / p[2];
            if (q < 1.5) h += q < 1 ? -p[3] * (1 - q * q) + 0.6 * q * q : 0.6 * (1.5 - q) * 2;
        }
        for (double[] m : mounds) { double q = Math.hypot(u - m[0], (v - m[1]) * 1.3) / m[2]; if (q < 1) h += 3.4 * (1 - q * q); }
        return h;
    }

    @Override double ground(int px, int pz, double natural) { return Math.round(natural + works(u(px + 0.5, pz + 0.5), v(px + 0.5, pz + 0.5))); }

    @Override BlockState cover(int px, int pz) {
        double u = u(px + 0.5, pz + 0.5), v = v(px + 0.5, pz + 0.5), mix = 0.6 * noise.even(px, pz, 5, 601) + 0.4 * noise.hash(px, pz, 602);
        for (double[] p : pits) if (Math.hypot(u - p[0], v - p[1]) < p[2] * 0.8) return mix < 0.35 + 0.4 * gloom ? SOIL : mix > 0.86 ? Blocks.GRAVEL.defaultBlockState() : null;
        double trod = Math.exp(-(v - 2) * (v - 2) / 900 - u * u / 2400);
        return mix < trod * (0.12 + 0.35 * gloom) ? SOIL : null;
    }

    @Override double trees(int px, int pz) {
        double d = Math.hypot(px - x, pz - z);
        return Math.clamp((d - 58) / 26, 0.07 * (1 - gloom), 1);
    }

    @Override boolean covers(int px, int pz) { return Math.abs(works(u(px + 0.5, pz + 0.5), v(px + 0.5, pz + 0.5))) > 0.5; }
    @Override int summit() { return base + 60; }
    @Override String plan() { return "battlefield gloom " + (int) (100 * gloom) + " breaches " + breaches.length + " pits " + pits.length + " mounds " + mounds.length + " toward " + (int) Math.toDegrees(Math.atan2(s, c)); }
    @Override protected boolean black(int px, int y, int pz) { return false; }

    /** In the pits about the breaches, where most fell, and at the foot of a mound. */
    @Override protected java.util.List<Buried> buried() {
        RandomSource r = RandomSource.create(seed ^ 0x46494E44L);
        java.util.List<Buried> all = new java.util.ArrayList<>();
        // Clear of the stone that may lie in a pit's middle.
        for (int i = 0, want = 3 + r.nextInt(3), first = r.nextInt(pits.length); i < pits.length && all.size() < want; i++) {
            double[] p = pits[(first + i) % pits.length];
            double a = r.nextDouble() * 2 * Math.PI, d = Math.max(3, p[2] * (0.5 + 0.35 * r.nextDouble()));
            find(all, p[0] + d * Math.cos(a), p[1] + d * Math.sin(a), "battlefield/" + (p[1] < 7 ? "ditch" : "bank"));
        }
        double[] m = mounds[r.nextInt(mounds.length)];
        double a = r.nextDouble() * 2 * Math.PI;
        find(all, m[0] + (m[2] + 0.2) * Math.cos(a), m[1] + (m[2] + 0.2) / 1.3 * Math.sin(a), "grave");
        return all;
    }

    private void find(java.util.List<Buried> all, double u, double v, String table) {
        int bx = px(u, v), bz = pz(u, v);
        if (all.stream().allMatch(b -> Math.hypot(b.x() - bx, b.z() - bz) > 3)) all.add(new Buried(bx, dug(bx, bz), bz, table));
    }

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x53494547L);
        Masonry pile = new Masonry(base);
        BlockState[] woods = decay.cold() > 0.4 ? new BlockState[]{Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), Blocks.SPRUCE_LOG.defaultBlockState()} : new BlockState[]{Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(), Blocks.DARK_OAK_LOG.defaultBlockState()};
        BlockState old = woods[0], bark = woods[1];
        // Stakes along the bank, leaning out over the ditch, most of them broken.
        for (double u = -62; u < 62; u += 1.7 + 1.2 * r.nextDouble()) {
            boolean open = false;
            for (double[] b : breaches) open |= Math.abs(u - b[0]) < b[1] + 1;
            if (open || r.nextInt(5) < 2) continue;
            double size = r.nextInt(3) == 0 ? 5 : 2 + r.nextInt(3), v = 9.4;
            int foot = dug(px(u, v), pz(u, v));
            beam(pile, new double[]{px(u, v) + 0.5, foot, pz(u, v) + 0.5}, new double[]{px(u, v) + 0.5 - c * size * 0.7, foot + size, pz(u, v) + 0.5 - s * size * 0.7}, 0.3, bark);
        }
        // The stones they threw lie where they fell, half sunk.
        for (double[] p : pits) if (r.nextInt(3) > 0) {
            int bx = px(p[0], p[1]), bz = pz(p[0], p[1]), by = dug(bx, bz);
            double size = 1.1 + r.nextDouble();
            for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++)
                if (Math.sqrt(dx * dx + dy * dy + dz * dz) < size) pile.put(bx + dx, by + dy, bz + dz, noise.hash(bx + dx, bz + dz + 31L * dy, 603) < 0.6 ? stone.worn() : stone.rubble());
        }
        int engines = 2 + r.nextInt(3);
        for (int i = 0; i < engines; i++) trebuchet(pile, r, (i - (engines - 1) / 2.0) * 30 + 8 * r.nextDouble() - 4, -34 - 16 * r.nextDouble(), old, bark);
        tower(pile, r, breaches[0][0] + (r.nextBoolean() ? 1 : -1) * (breaches[0][1] + 6), -6 - 6 * r.nextDouble(), old, bark);
        // Hides on frames that archers walked behind.
        for (int i = 0; i < 4 + r.nextInt(5); i++) {
            double u = -48 + 96 * r.nextDouble(), v = -12 - 16 * r.nextDouble();
            int wide = 1 + r.nextInt(2);
            for (int k = -wide; k <= wide; k++) for (int h = 1; h <= (r.nextInt(4) == 0 ? 1 : 3); h++) { int qx = px(u + k, v), qz = pz(u + k, v); pile.put(qx, dug(qx, qz) + h, qz, Math.abs(k) == wide ? old : Blocks.SPRUCE_PLANKS.defaultBlockState()); }
        }
        // Banners: one side's before the bank, the other's behind it. A few of the first got through.
        int ours = r.nextInt(CLOTH.length), theirs = (ours + 1 + r.nextInt(CLOTH.length - 1)) % CLOTH.length;
        for (int i = 0; i < 10 + r.nextInt(8); i++) {
            boolean attack = i % 5 < 3;
            double u = -50 + 100 * r.nextDouble(), v = attack ? -8 - 40 * r.nextDouble() * r.nextDouble() : 14 + 18 * r.nextDouble();
            if (attack && r.nextInt(4) == 0) { double[] b = breaches[r.nextInt(breaches.length)]; u = b[0] + 3 * r.nextGaussian(); v = 6 + 22 * r.nextDouble(); }
            banner(pile, r, px(u, v), pz(u, v), CLOTH[attack ? theirs : ours], attack ? rival : kingdom);
        }
        // Rings of stones about the mounds of the dead.
        for (double[] m : mounds) for (int i = 0; i < 18; i++) {
            double a = i * Math.PI / 9;
            if (r.nextInt(4) == 0) continue;
            int bx = px(m[0] + (m[2] + 1.6) * Math.cos(a), m[1] + (m[2] + 1.6) / 1.3 * Math.sin(a)), bz = pz(m[0] + (m[2] + 1.6) * Math.cos(a), m[1] + (m[2] + 1.6) / 1.3 * Math.sin(a)), by = dug(bx, bz);
            for (int k = 0; k <= 1 + (i % 9 == 0 ? 2 + r.nextInt(2) : r.nextInt(2)); k++) pile.put(bx, by + k, bz, k > 1 ? stone.trim() : stone.worn());
        }
        int bx = px(6, -30), bz = pz(6, -30);
        chest(pile, r, bx, dug(bx, bz) + 1, bz, "store");
        if (gloom > 0.35) for (int i = 0; i < (gloom > 0.7 ? 2 : 1); i++) { double u = breaches[i % breaches.length][0], v = i == 0 ? 20 : -14; int qx = px(u, v), qz = pz(u, v); dead(pile, r, qx, dug(qx, qz) + 1, qz, i == 0 ? "zombie" : "skeleton"); }
        ivy(pile, r);
        return pile.finish(this::dug);
    }

    private void banner(Masonry pile, RandomSource r, int bx, int bz, String colour, Kingdom whose) {
        if (whose != null) colour = whose.colors.banner();
        Block block = named(colour + "_banner").getBlock();
        int foot = dug(bx, bz), high = r.nextInt(3);
        for (int k = 1; k <= high; k++) pile.put(bx, foot + k, bz, Blocks.DARK_OAK_FENCE.defaultBlockState());
        pile.put(bx, foot + high + 1, bz, block.defaultBlockState().setValue(BannerBlock.ROTATION, r.nextInt(16)));
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:banner");
        if (whose != null) tag.put("patterns", Guards.signs(whose.colors));
        pile.tag(bx, foot + high + 1, bz, tag);
    }

    /** A timber between two points. */
    private void beam(Masonry pile, double[] a, double[] b, double thick, BlockState wood) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], n = Math.ceil(Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) * 2);
        Direction.Axis axis = Math.abs(dy) > Math.max(Math.abs(dx), Math.abs(dz)) ? Direction.Axis.Y : Math.abs(dx) > Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z;
        BlockState laid = wood.setValue(RotatedPillarBlock.AXIS, axis);
        int lx = Integer.MIN_VALUE, ly = 0, lz = 0;
        for (int i = 0; i <= n; i++) {
            int bx = (int) Math.floor(a[0] + dx * i / n), by = (int) Math.floor(a[1] + dy * i / n), bz = (int) Math.floor(a[2] + dz * i / n);
            if (lx != Integer.MIN_VALUE) while (lx != bx || ly != by || lz != bz) {
                // From one face to the next.
                if (ly != by) ly += Integer.signum(by - ly); else if (lx != bx) lx += Integer.signum(bx - lx); else lz += Integer.signum(bz - lz);
                pile.put(lx, ly, lz, laid);
            }
            lx = bx; ly = by; lz = bz;
            pile.put(bx, by, bz, laid);
            if (thick > 0.9) { pile.put(bx + (axis == Direction.Axis.X ? 0 : 1), by, bz + (axis == Direction.Axis.X ? 1 : 0), laid); }
        }
    }

    /** A point of an engine that faces the castle: a ahead, b aside, h up. */
    private double[] at(double ex, double ez, double foot, double a, double b, double h) { return new double[]{ex + a * c - b * s, foot + h, ez + a * s + b * c}; }

    /** A great thrower: two frames, an axle, and the long arm, up, fallen or snapped. */
    private void trebuchet(Masonry pile, RandomSource r, double u, double v, BlockState old, BlockState bark) {
        double ex = px(u, v) + 0.5, ez = pz(u, v) + 0.5, foot = dug((int) Math.floor(ex), (int) Math.floor(ez)) + 0.5;
        int high = 11 + r.nextInt(5), fate = r.nextInt(4);
        for (int side = -1; side <= 1; side += 2) {
            double b = side * 3.5;
            if (fate == 3 && side == 1) { beam(pile, at(ex, ez, foot, -6, b, 1), at(ex, ez, foot, high - 5, b + 3, 1), 0, old); continue; }
            beam(pile, at(ex, ez, foot, -6, b, 0), at(ex, ez, foot, 6, b, 0), 0, bark);
            beam(pile, at(ex, ez, foot, -5, b, 0), at(ex, ez, foot, 0, b * 0.7, high), 0, old);
            beam(pile, at(ex, ez, foot, 5, b, 0), at(ex, ez, foot, 0, b * 0.7, high), 0, old);
            beam(pile, at(ex, ez, foot, -2.5, b, high * 0.5), at(ex, ez, foot, 2.5, b, high * 0.5), 0, bark);
        }
        beam(pile, at(ex, ez, foot, -6, -3.5, 0), at(ex, ez, foot, -6, 3.5, 0), 0, bark);
        beam(pile, at(ex, ez, foot, 6, -3.5, 0), at(ex, ez, foot, 6, 3.5, 0), 0, bark);
        if (fate == 3) { beam(pile, at(ex, ez, foot, -9, 1, 1), at(ex, ez, foot, 9, -1, 1), 0, old); return; }
        beam(pile, at(ex, ez, foot, 0, -3, high), at(ex, ez, foot, 0, 3, high), 0, bark);
        double tilt = fate == 0 ? 1.15 : fate == 1 ? 0.75 : 0.5, arm = fate == 2 ? 6 : 13 + r.nextInt(4);
        beam(pile, at(ex, ez, foot, 0, 0, high), at(ex, ez, foot, -arm * Math.cos(tilt) * (fate == 0 ? -1 : 1), 0, high + arm * Math.sin(tilt) * (fate == 1 ? -0.8 : 1)), 0, old);
        // The weight box hangs from the short end.
        double[] w = at(ex, ez, foot, fate == 0 ? -1.5 : 2, 0, high - 3);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) < 3) pile.put((int) Math.floor(w[0]) + dx, (int) w[1] + dy, (int) Math.floor(w[2]) + dz, dy == 0 ? stone.rubble() : old);
        beam(pile, w, at(ex, ez, foot, 0, 0, high), 0, old);
    }

    /** A siege tower that never reached the wall: leaning frames, floors half gone, its bridge hanging. */
    private void tower(Masonry pile, RandomSource r, double u, double v, BlockState old, BlockState bark) {
        double ex = px(u, v) + 0.5, ez = pz(u, v) + 0.5, foot = dug((int) Math.floor(ex), (int) Math.floor(ez)) + 0.5, lean = 1.5 + 3 * r.nextDouble();
        int storeys = 3 + r.nextInt(2);
        double burnt = 4 + 5.5 * storeys * (0.5 + 0.6 * r.nextDouble());
        for (int i = 0; i < storeys; i++) {
            double h = i * 5.5, wide = 4.6 - 0.55 * i, next = 4.6 - 0.55 * (i + 1), l = lean * h / 16, m = lean * (h + 5.5) / 16;
            for (int a = -1; a <= 1; a += 2) {
                for (int b = -1; b <= 1; b += 2) {
                    if (h + 5.5 > burnt && r.nextInt(3) == 0) continue;
                    beam(pile, at(ex, ez, foot, a * wide, b * wide + l, h), at(ex, ez, foot, a * next, b * next + m, h + 5.5), 0, bark);
                }
                if (h < burnt) {
                    beam(pile, at(ex, ez, foot, a * wide, -wide + l, h), at(ex, ez, foot, a * wide, wide + l, h), 0, old);
                    beam(pile, at(ex, ez, foot, -wide, a * wide + l, h), at(ex, ez, foot, wide, a * wide + l, h), 0, old);
                    beam(pile, at(ex, ez, foot, -wide, a * wide + l, h), at(ex, ez, foot, next, a * next + m, h + 5.5), 0, old);
                }
            }
            if (h > 0 && h < burnt) for (double a = -wide; a <= wide; a += 0.7) for (double b = -wide; b <= wide; b += 0.7) {
                double[] p = at(ex, ez, foot, a, b + l, h);
                int qx = (int) Math.floor(p[0]), qz = (int) Math.floor(p[2]);
                if (noise.even(qx, qz + 9L * i, 4, 604) < 0.6 && pile.get(qx, (int) p[1], qz) == null) pile.put(qx, (int) p[1], qz, Blocks.DARK_OAK_PLANKS.defaultBlockState());
            }
        }
    }
}
