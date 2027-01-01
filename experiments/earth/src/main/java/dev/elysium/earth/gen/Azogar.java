package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The capital of those who silvered everything: three rings of rose-colored galleries, one on the other, and over them the dish of an old
 * telescope, polished into a mirror for the light to see itself in. It has cracked and slid on its legs. The court wore masks of silver
 * and had itself set up in the halls as figures, in its own clothes, so that nobody ever knew who was there. Nobody knows now.
 *
 * <p>The seed draws which side has come down, how the mirror hangs, what is missing from it and where the shards lie.
 */
final class Azogar extends Ruin {
    static final int WIDE = 96;
    private static final int NOTHING = io.github.pirut.chunks3.gen.Built.NOTHING;
    private static final BlockState AIR = Masonry.AIR, TRIM = named("white_terracotta"), PALE = named("smooth_quartz"), TABLE = named("dark_oak_planks");
    private static final BlockState[] ROSE = {named("pink_terracotta"), named("pink_terracotta"), named("polished_granite"), named("pink_terracotta"), named("terracotta"), named("pink_terracotta")}, WORN = {named("granite"), named("terracotta"), named("coarse_dirt")},
            GLASS = {named("smooth_quartz"), named("light_gray_concrete"), named("smooth_quartz"), named("polished_diorite"), named("white_concrete")}, GREEN = {named("waxed_weathered_copper"), named("waxed_exposed_copper"), named("waxed_weathered_cut_copper")};
    static final Kingdom WHOSE = Kingdom.named("azogar");

    /** The way in. */
    final double up;
    final int floor;
    private final double fell, down;
    private static final double[] R = {36, 27, 18.5};
    private static final int[] FOOT = {0, 17, 31, 43}, BAYS = {12, 12, 8};
    private static final double TURN = 24;
    private final double[] n = new double[3], e1 = new double[3], e2 = new double[3], mid = new double[3];
    private final double size, gap, gap2;

    Azogar(int x, int z, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land, double up) {
        super(x, z, WIDE, seed, gloom, noise, decay, land);
        this.up = up;
        kingdom = WHOSE;
        stone = WHOSE.stones[0];
        RandomSource r = RandomSource.create(seed ^ 0x415A4F474152L);
        floor = base + 1;
        fell = up + 0.9 + 4.4 * r.nextDouble();
        down = 0.55 + 0.25 * r.nextDouble();
        size = 29 + 4 * r.nextDouble();
        double way = r.nextDouble() * 6.283, tilt = 0.55 + 0.3 * r.nextDouble();
        n[0] = Math.sin(tilt) * Math.cos(way); n[1] = Math.cos(tilt); n[2] = Math.sin(tilt) * Math.sin(way);
        e1[0] = -Math.sin(way); e1[2] = Math.cos(way);
        e2[0] = e1[1] * n[2] - e1[2] * n[1]; e2[1] = e1[2] * n[0] - e1[0] * n[2]; e2[2] = e1[0] * n[1] - e1[1] * n[0];
        mid[0] = x + 0.5 + 3 * Math.cos(way); mid[1] = floor + FOOT[3] + 21; mid[2] = z + 0.5 + 3 * Math.sin(way);
        gap = r.nextDouble() * 6.283;
        gap2 = gap + 2 + 2 * r.nextDouble();
    }

    // Shape --------------------------------------------------------------------------------------

    private int[] ring(double a, double q) { return new int[]{(int) Math.floor(x + 0.5 + q * Math.cos(a)), (int) Math.floor(z + 0.5 + q * Math.sin(a))}; }
    static BlockState masonry(Noise noise, int px, int y, int pz) { return ROSE[(int) (noise.hash(px * 7L + y, pz * 5L - y, 1320) * ROSE.length)]; }
    static BlockState mirror(Noise noise, int px, int y, int pz) { return GLASS[(int) (noise.hash(px * 3L + y, pz * 7L - y, 1321) * GLASS.length)]; }

    @Override double ground(int px, int pz, double natural) {
        double q = Math.hypot(px - x, pz - z);
        if (q > WIDE) return natural;
        double t = Math.clamp((q - 48) / 36, 0, 1);
        t = t * t * (3 - 2 * t);
        return Math.round(floor * (1 - t) + natural * t);
    }
    @Override BlockState cover(int px, int pz) {
        double q = Math.hypot(px - x, pz - z), mix = 0.45 * noise.hash(px, pz, 1322) + 0.55 * noise.even(px, pz, 7, 1323), out = 1.15 - Math.max(0, q - 38) / 40;
        return q > 82 ? null : mix < 0.4 * out ? named("polished_granite") : mix < 0.62 * out ? named("terracotta") : mix < 0.74 * out ? named("coarse_dirt") : null;
    }
    @Override double trees(int px, int pz) { return Math.clamp((Math.hypot(px - x, pz - z) - 82) / 10, 0, 1); }
    @Override boolean covers(int px, int pz) { return Math.hypot(px - x, pz - z) < 42; }
    @Override int summit() { return floor + 100; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1)), d = Math.hypot(dx, dz);
        return d < 44 ? summit() : d < WIDE ? floor + 26 : NOTHING;
    }
    @Override protected boolean black(int px, int y, int pz) { return false; }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) { blocks().beings(cx, cy, cz, entities); }
    @Override int[] approach() { return ring(up, 88); }
    /** The way out of the stair onto a floor. */
    private double door(int tier) { return up + 2 * Math.PI * FOOT[tier] / TURN; }
    @Override Map<String, int[]> landmarks() {
        Map<String, int[]> all = new LinkedHashMap<>();
        String[] name = {"hall", "gallery", "upper gallery", "under the mirror"};
        for (int i = 0; i < 4; i++) { int[] p = ring(door(i), 10.5); all.put(name[i], new int[]{p[0], floor + FOOT[i] + 1, p[1]}); }
        return all;
    }
    @Override protected List<Buried> buried() {
        List<Buried> all = new ArrayList<>();
        String from = "castle/" + fate() + "/";
        int[][] of = {ring(fell, 47), ring(fell + 0.5, 54), ring(up + 2.6, 43), ring(up - 0.5, 46)};
        String[] table = {from + "hall", from + "hall", from + "pit", "old_world"};
        for (int k = 0; k < 4; k++) all.add(find(of[k][0], of[k][1], table[k]));
        return all;
    }
    @Override String plan() { return "azogar floor " + floor + " up " + (int) Math.toDegrees(up) + " mirror " + (int) size + " fell " + (int) Math.toDegrees(fell); }

    // Building -----------------------------------------------------------------------------------

    @Override protected Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x4D49524F4CL);
        Masonry pile = new Masonry(base);
        for (int i = 0; i < 3; i++) gallery(pile, i);
        core(pile);
        dish(pile);
        shards(pile, r);
        rubble(pile, r);
        furnish(pile, r);
        guards(pile, r);
        return pile.finish(this::dug);
    }

    /** Whether time has had a place: the side that fell, and bites out of the rest. Near the stair the floors hold. */
    private boolean lost(double q, double a, int px, int y, int pz, int tier) {
        if (q < 14) return false;
        double off = Math.abs(Math.IEEEremainder(a - fell, 2 * Math.PI)), h = y - floor - FOOT[tier];
        return off < down - 0.12 * tier + 0.12 * noise.at(px, pz, 6, 1324) && h > 2 + 4 * noise.even(px, pz, 4, 1325) || 0.8 * noise.even(px + 0.4 * y, pz - 0.3 * y, 10, 1326 + tier) + 0.2 * noise.hash(px, pz + 3L * y, 1330) > 0.64 && h > 3;
    }
    private void gallery(Masonry pile, int i) {
        int y0 = floor + FOOT[i], high = FOOT[i + 1] - FOOT[i];
        double bay = 2 * Math.PI / BAYS[i];
        for (int px = x - 42; px <= x + 42; px++) for (int pz = z - 42; pz <= z + 42; pz++) {
            double dx = px - x, dz = pz - z, q = Math.hypot(dx, dz), a = Math.atan2(dz, dx), tip = R[i] + 2.4 * Math.abs(Math.cos((a - up) * BAYS[i] / 2)) - 1.4;
            if (q > tip + 1.6) continue;
            double u = Math.abs(Math.IEEEremainder(a - up, bay)) * R[i], wide = R[i] * bay * 0.24;
            if (i == 0) for (int y = Math.min(dug(px, pz), floor) - 2; y <= floor; y++) if (q < tip + 0.6) pile.put(px, y, pz, y == floor ? noise.even(px, pz, 4, 1331) > 0.72 ? WORN[(int) (noise.hash(px, pz, 1332) * 3)] : ((int) (q / 4) & 1) == 0 ? named("polished_granite") : TRIM : masonry(noise, px, y, pz));
            for (int h = 1; h <= high; h++) {
                int y = y0 + h;
                boolean gone = lost(q, a, px, y, pz, i), shell = q <= tip && q >= tip - 2.6, arch = h < high - 6 + Math.sqrt(Math.max(0, wide * wide - u * u)) && u < wide && h > (i > 0 ? 1 : 0);
                BlockState state = null;
                if (h >= high - 1 && q <= tip + (h == high - 1 ? 1.2 : 0) && (h == high || q > tip - 3)) {
                    // The floor above, or the roof; a pale lip runs round it.
                    if (!gone || q < tip - 4 && noise.even(px, pz, 5, 1333 + i) < 0.4) state = q > tip - 1 ? TRIM : h == high ? noise.hash(px, pz, 1336) < 0.7 ? named("polished_granite") : named("terracotta") : masonry(noise, px, y, pz);
                } else if (shell && !arch && !gone) state = Math.abs(u - wide - 0.7) < 0.7 && h > 1 && h < high - 3 && q > tip - 1.4 ? TRIM : masonry(noise, px, y, pz);
                // Pillars within.
                else if (Math.abs(q - 0.66 * R[i]) < 1.1 && Math.abs(Math.IEEEremainder(a - up - bay / 2, bay)) * q < 1.1 && i < 2 && !gone) state = h == 1 || h > high - 4 ? TRIM : PALE;
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }
    /** The stair in the middle: two turns, a door to every floor. */
    private void core(Masonry pile) {
        int top = FOOT[3];
        for (int px = x - 9; px <= x + 9; px++) for (int pz = z - 9; pz <= z + 9; pz++) {
            double q = Math.hypot(px - x, pz - z), a = Math.atan2(pz - z, px - x);
            if (q > 8.4) continue;
            double round = a - up;
            round -= 2 * Math.PI * Math.floor(round / (2 * Math.PI));
            for (int h = 1; h <= top + 4; h++) {
                int y = floor + h;
                BlockState state = AIR;
                if (q < 1.9) state = PALE;
                else if (q > 6.8) {
                    boolean open = false;
                    for (int i = 0; i < 4; i++) open |= Math.abs(Math.IEEEremainder(a - door(i), 2 * Math.PI)) * q < 1.7 && h > FOOT[i] && h <= FOOT[i] + 4;
                    if (h > top && !open && noise.even(px, pz, 4, 1337) > 0.6) continue;
                    if (!open) state = Math.floorMod(h, 12) == 0 ? TRIM : masonry(noise, px, y, pz);
                } else for (int k = 0; k < 2; k++) {
                    double step = Math.min(top, (round / (2 * Math.PI) + k) * TURN);
                    if (k == 0 && round > 5.9 && h == 1) break;
                    if (h <= step && h > step - 2) { state = masonry(noise, px, y, pz); break; }
                }
                pile.put(px, y, pz, state);
            }
        }
        // Landings: level for a step to either side of each door.
        for (int i = 1; i < 4; i++) for (int px = x - 8; px <= x + 8; px++) for (int pz = z - 8; pz <= z + 8; pz++) {
            double q = Math.hypot(px - x, pz - z), off = Math.abs(Math.IEEEremainder(Math.atan2(pz - z, px - x) - door(i), 2 * Math.PI)) * q;
            if (q > 5.2 && q < 8.6 && off < 1.1) { pile.put(px, floor + FOOT[i], pz, masonry(noise, px, FOOT[i], pz)); for (int h = 1; h <= 3; h++) pile.put(px, floor + FOOT[i] + h, pz, AIR); }
        }
    }
    private void dish(Masonry pile) {
        int far = (int) size + 6;
        for (int px = (int) mid[0] - far; px <= mid[0] + far; px++) for (int pz = (int) mid[2] - far; pz <= mid[2] + far; pz++) for (int y = (int) mid[1] - far; y <= mid[1] + far; y++) {
            double dx = px + 0.5 - mid[0], dy = y + 0.5 - mid[1], dz = pz + 0.5 - mid[2], p = dx * e1[0] + dy * e1[1] + dz * e1[2], g = dx * e2[0] + dy * e2[1] + dz * e2[2], t = dx * n[0] + dy * n[1] + dz * n[2], q = Math.hypot(p, g);
            if (q > size + 1 || t < -13 || t > 8) continue;
            double a = Math.atan2(g, p), sag = 9 * q * q / size / size - 6, off = t - sag;
            if (Math.abs(Math.IEEEremainder(a - gap, 2 * Math.PI)) < 0.38 + 0.25 * noise.at(px, pz, 7, 1338) && q > 7 || Math.abs(Math.IEEEremainder(a - gap2, 2 * Math.PI)) < 0.16 && q > 16 || q > 11 && noise.even(px + 0.7 * y, pz - 0.7 * y, 7, 1339) > 0.8 || y < floor + FOOT[3] + 2) continue;
            BlockState state = null;
            if (q > size - 1.4 && Math.abs(off) < 1.6) state = GREEN[(int) (noise.hash(px, pz + y, 1340) * 3)];
            else if (Math.abs(off) < 0.95 && q <= size) state = Math.abs(Math.IEEEremainder(q, 8)) < 0.5 || Math.abs(Math.IEEEremainder(a, Math.PI / 10)) * q < 0.45 && q > 5 ? GLASS[1] : mirror(noise, px, y, pz);
            else if (off < -0.9 && off > -3.4 + 2 * q / size && (Math.abs(Math.IEEEremainder(a, Math.PI / 6)) * q < 0.7 || Math.abs(Math.IEEEremainder(q, 11)) < 0.6)) state = GREEN[(int) (noise.hash(px, pz - y, 1341) * 3)];
            if (state != null) pile.put(px, y, pz, state);
        }
        // Its legs, and what looked into it from in front.
        for (int k = 0; k < 4; k++) {
            double b = up + 0.7 + k * 1.571, c = Math.cos(b), s = Math.sin(b);
            double[] foot = {x + 0.5 + 14 * c, floor + FOOT[3], z + 0.5 + 14 * s}, to = new double[3];
            double p = 11 * (c * e1[0] + s * e1[2]), g = 11 * (c * e2[0] + s * e2[2]);
            for (int i = 0; i < 3; i++) to[i] = mid[i] + p * e1[i] + g * e2[i] - 6.5 * n[i];
            Kigume.tube(pile, foot, to, 1.3, GREEN[k % 3], false);
        }
        double[] eye = {mid[0] + 23 * n[0], mid[1] + 23 * n[1], mid[2] + 23 * n[2]};
        for (int k = 0; k < 3; k++) {
            double b = gap + 1 + k * 2.09, p = 0.62 * size * Math.cos(b), g = 0.62 * size * Math.sin(b);
            if (Math.abs(Math.IEEEremainder(b - gap2, 2 * Math.PI)) < 0.25) continue;
            Kigume.tube(pile, new double[]{mid[0] + p * e1[0] + g * e2[0] - 2 * n[0], mid[1] + p * e1[1] + g * e2[1] - 2 * n[1], mid[2] + p * e1[2] + g * e2[2] - 2 * n[2]}, eye, 0.6, GREEN[k], false);
        }
        Kigume.tube(pile, eye, new double[]{eye[0] + 3 * n[0], eye[1] + 3 * n[1], eye[2] + 3 * n[2]}, 2, GREEN[2], false);
    }
    /** What fell out of the mirror stands in the yard on edge. */
    private void shards(Masonry pile, RandomSource r) {
        for (int k = 0; k < 4; k++) {
            double a = gap + 0.4 * r.nextGaussian() + (k > 1 ? gap2 - gap : 0), d = 50 + 20 * r.nextDouble(), wide = 6 + 6 * r.nextDouble(), tilt = 0.5 + 0.7 * r.nextDouble(), way = r.nextDouble() * 6.283;
            if (Math.abs(Math.IEEEremainder(a - up, 2 * Math.PI)) * d < wide + 6) continue;
            int[] m = ring(a, d);
            double nx = Math.sin(tilt) * Math.cos(way), ny = Math.cos(tilt), nz = Math.sin(tilt) * Math.sin(way);
            int g = dug(m[0], m[1]), n = (int) wide + 2;
            for (int px = m[0] - n; px <= m[0] + n; px++) for (int pz = m[1] - n; pz <= m[1] + n; pz++) for (int y = g - 3; y <= g + 2 * n; y++) {
                double dx = px - m[0], dy = y - g - 0.45 * wide * Math.sin(tilt), dz = pz - m[1], t = dx * nx + dy * ny + dz * nz, q = Math.sqrt(Math.max(0, dx * dx + dy * dy + dz * dz - t * t));
                if (Math.abs(t - q * q / 60) < 0.95 && q < wide * (0.7 + 0.5 * noise.even(px, pz + y, 4, 1342)) && y > dug(px, pz) - 2) pile.put(px, y, pz, q % 8 < 0.8 ? GLASS[1] : mirror(noise, px, y, pz));
            }
        }
    }
    private void rubble(Masonry pile, RandomSource r) {
        for (int k = 0; k < 260; k++) {
            double a = fell + 0.55 * r.nextGaussian(), d = 37 + Math.abs(12 * r.nextGaussian()), size = 0.8 + 1.9 * Math.pow(r.nextDouble(), 2);
            int[] m = ring(a, d);
            if (d > 78 || Math.abs(Math.IEEEremainder(a - up, 2 * Math.PI)) * d < 5) continue;
            int g = dug(m[0], m[1]), n = 3;
            for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) for (int h = -1; h <= n; h++) if (Math.sqrt(i * i + j * j * 1.3 + h * h * 1.5) < size && g + h >= dug(m[0] + i, m[1] + j)) pile.put(m[0] + i, g + h, m[1] + j, noise.hash(m[0] + i, m[1] + j + 3L * h, 1343) < 0.2 ? TRIM : masonry(noise, m[0] + i, g + h, m[1] + j));
        }
    }
    /** A long table laid in a round, for many. */
    private void furnish(Masonry pile, RandomSource r) {
        for (int px = x - 32; px <= x + 32; px++) for (int pz = z - 32; pz <= z + 32; pz++) {
            double q = Math.hypot(px - x, pz - z), a = Math.atan2(pz - z, px - x);
            if (Math.abs(q - 17.5) < 0.9 && noise.even(px, pz, 4, 1344) < 0.66 && Math.abs(Math.IEEEremainder(a - up, Math.PI / 2)) * q > 2.6 && pile.get(px, floor + 1, pz) == null) {
                pile.put(px, floor + 1, pz, TABLE);
                if (noise.hash(px, pz, 1345) < 0.12) pile.put(px, floor + 2, pz, Veillaye.candle(1 + r.nextInt(3), false));
            }
        }
        int[] c = ring(door(3) + 1.2, 11.5);
        if (pile.get(c[0], floor + FOOT[3] + 1, c[1]) == null) chest(pile, r, c[0], floor + FOOT[3] + 1, c[1], "hoard");
    }
    /** One of the court, as a figure: the clothes of a guard and nobody in them. They can't be taken off it. */
    static CompoundTag figure(RandomSource r, double facing) {
        CompoundTag guard = WHOSE.standing(r.nextInt(3) == 0 ? "captain" : "fighter"), one = new CompoundTag();
        one.putString("id", "minecraft:armor_stand");
        if (guard.contains("equipment")) one.put("equipment", guard.get("equipment").copy());
        one.putBoolean("ShowArms", true);
        one.putBoolean("NoBasePlate", true);
        one.putBoolean("Invulnerable", true);
        one.putInt("DisabledSlots", 0x3F3F3F);
        net.minecraft.nbt.ListTag turn = new net.minecraft.nbt.ListTag();
        turn.add(net.minecraft.nbt.FloatTag.valueOf((float) Math.toDegrees(facing) - 90));
        turn.add(net.minecraft.nbt.FloatTag.valueOf(0));
        one.put("Rotation", turn);
        return one;
    }
    private void guards(Masonry pile, RandomSource r) {
        for (int k = 0; k < 14; k++) {
            double a = up + 0.26 + k * 0.449, q = k % 2 == 0 ? 20.5 : 14.6;
            int[] p = ring(a, q);
            if (pile.get(p[0], floor + 1, p[1]) == null && r.nextInt(5) > 0) pile.live(p[0], floor + 1, p[1], figure(r, k % 2 == 0 ? a + Math.PI : a));
        }
        int[] a = ring(up + 0.62, 29), b = ring(up - 1.7, 29), c = ring(door(1) - 0.9, 16), d = ring(door(3) - 0.9, 11), e = ring(up + 2.9, 44);
        WHOSE.keepers(pile, a[0], floor + 1, a[1], 4 + r.nextInt(2), 2, new int[]{3, 1, 0, 0});
        WHOSE.keepers(pile, b[0], floor + 1, b[1], 3, 1, new int[]{2, 1, 1, 0});
        WHOSE.keepers(pile, c[0], floor + FOOT[1] + 1, c[1], 3, 2, new int[]{0, 3, 0, 0});
        WHOSE.keepers(pile, d[0], floor + FOOT[3] + 1, d[1], 2, 1, new int[]{0, 1, 1, 0});
        WHOSE.keepers(pile, e[0], dug(e[0], e[1]) + 1, e[1], 1, 1, new int[]{0, 0, 0, 1});
        for (int s = -1; s <= 1; s += 2) { int[] f = ring(up + s * 0.13, 45); Guards.flag(pile, f[0], dug(f[0], f[1]) + 1, f[1], 6, WHOSE.colors, City.facing(up)); }
        int[] p = ring(up + 0.12, 58), q = ring(up + 0.12, 60);
        if (dug(p[0], p[1]) == dug(q[0], q[1]) && pile.get(p[0], dug(p[0], p[1]) + 1, p[1]) == null) {
            CompoundTag keeper = WHOSE.standing("fighter");
            Guards.led(pile, r, p, q, dug(p[0], p[1]) + 1, keeper, SNAKE);
        }
    }
    static final String SNAKE = "naturalist:snake";
}
