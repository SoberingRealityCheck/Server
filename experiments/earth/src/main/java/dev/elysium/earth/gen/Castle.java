package dev.elysium.earth.gen;

import static dev.elysium.earth.gen.Masonry.AIR;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A castle of the kingdoms after the old world, lost to whatever took them. It is fitted to its hill: the curtain wall
 * runs where the ground begins to fall away, so a mesa gives a broad ward and a crag a tight one, and the gatehouse looks
 * out over the gentlest way up. Round towers stand at the wall's corners. Farthest from the gate rises the great tower,
 * ribbed with buttresses and crowned with stone claws, with a vaulted hall on every floor, a crypt beneath, and a
 * stair that winds up inside its wall. A roofless hall stands in the ward.
 *
 * <p>The stone is the climate's. About the great tower it has gone black, and the black has crept out along the walls.
 * The seed draws every size and number, which towers have broken and how, and where the wall was breached.
 */
final class Castle {
    /** Blocks from the middle that anything built or cleared can reach. */
    static final int WIDE = 150;
    private static final int CLEARING = 22, WALL = 2;
    private static final BlockState SOOT = Blocks.COARSE_DIRT.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(), GLASS = Blocks.TINTED_GLASS.defaultBlockState(),
            ROOF = Blocks.DEEPSLATE_TILES.defaultBlockState(), ROOF_WORN = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(), GILT = Blocks.GILDED_BLACKSTONE.defaultBlockState(),
            BARK = Blocks.DARK_OAK_WOOD.defaultBlockState(), BARS = Blocks.IRON_BARS.defaultBlockState(),
            CARPET = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace("black_carpet")).defaultBlockState();
    /** What the black makes of stone, from walling to trim. */
    private static final BlockState[] BLACK = {Blocks.DEEPSLATE_BRICKS.defaultBlockState(), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()};
    private static final BlockState BLACK_WORN = Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), BLACK_RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), BLACK_TRIM = Blocks.POLISHED_DEEPSLATE.defaultBlockState();

    private record Tower(double x, double z, double radius, int foot, int walk, int top, boolean roofed, double loss, double lean) {}

    final int x, z, base;
    private final long seed;
    private final Noise noise;
    private final Decay decay;
    private final DoubleBinaryOperator land;
    private final GateHall.Stone stone;
    /** Corners of the curtain wall, and the height of the walk at each. */
    private final double[][] corners;
    private final int[] walks;
    /** The wall the gate stands in, the middle of the gate, which way it looks and how high its threshold lies. */
    private final int gate;
    private final double gateX, gateZ, out;
    private final int threshold;
    /** Heights of the road from the gate out, block by block, never steeper than one can walk. */
    private final double[] road = new double[72];
    private final double keepX, keepZ, keep;
    /** Heights of the great tower's floors above its threshold; the last is its roof. */
    private final int[] floors;
    private final int ribs, crown;
    /** Whether the great tower still has its claws and its lantern, and how far its head has fallen in: blocks lost on the worse side, 0 where it stands. */
    private final boolean clawed, lit;
    private final double lost, lean;
    /** The wall that was breached, how far along it, and the gap's half width; -1 where it held. */
    private final int breached;
    private final double breach, gap;
    /** The roofless hall: middle, half length and half width, whether it lies along x, and its floor; null where the ward has no room. */
    private final int[] hall;
    private volatile Masonry made;

    /** @param land height of the natural ground */
    Castle(int x, int z, long seed, Noise noise, Decay decay, DoubleBinaryOperator land) {
        this.x = x; this.z = z; this.seed = seed; this.noise = noise; this.decay = decay; this.land = remembered(x, z, land); land = this.land;
        base = (int) Math.round(land.applyAsDouble(x, z));
        RandomSource r = RandomSource.create(seed);
        GateHall.Stone[] of = GateHall.stones(decay);
        stone = of[r.nextInt(of.length)];
        int n = 6 + r.nextInt(4);
        double turn = r.nextDouble() * 2 * Math.PI, widest = 66 + 22 * r.nextDouble(), brink = 11 + 8 * r.nextDouble();
        double[] a = new double[n], far = new double[n];
        for (int i = 0; i < n; i++) {
            a[i] = turn + 2 * Math.PI * (i + 0.36 * (r.nextDouble() - 0.5)) / n;
            double limit = widest * (0.86 + 0.28 * r.nextDouble());
            far[i] = 44;
            while (far[i] < limit && base - land.applyAsDouble(x + far[i] * Math.cos(a[i]), z + far[i] * Math.sin(a[i])) < brink) far[i] += 2;
        }
        // No corner juts out alone: the wall would double back on itself.
        for (int k = 0; k < 2; k++) for (int i = 0; i < n; i++) far[i] = Math.min(far[i], 0.68 * (far[(i + 1) % n] + far[(i + n - 1) % n]));
        corners = new double[n][];
        for (int i = 0; i < n; i++) corners[i] = new double[]{x + far[i] * Math.cos(a[i]), z + far[i] * Math.sin(a[i])};

        int best = 0;
        double kindest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            double[] p = corners[i], q = corners[(i + 1) % n];
            double mx = (p[0] + q[0]) / 2, mz = (p[1] + q[1]) / 2, d = Math.hypot(mx - x, mz - z), ground = 0;
            for (int s = 12; s <= 48; s += 12) ground += land.applyAsDouble(mx + (mx - x) / d * s, mz + (mz - z) / d * s);
            if (Math.hypot(p[0] - q[0], p[1] - q[1]) > 34 && ground + 4 * r.nextDouble() > kindest) { kindest = ground; best = i; }
        }
        gate = best;
        double[] p = corners[gate], q = corners[(gate + 1) % n];
        gateX = (p[0] + q[0]) / 2; gateZ = (p[1] + q[1]) / 2;
        // Square to its own wall.
        double nx = q[1] - p[1], nz = p[0] - q[0];
        out = nx * (gateX - x) + nz * (gateZ - z) > 0 ? Math.atan2(nz, nx) : Math.atan2(-nz, -nx);

        double size = 15 + r.nextInt(4), kx = x, kz = z;
        for (double back = 0.42; back >= 0; back -= 0.06) {
            kx = x - back * (gateX - x); kz = z - back * (gateZ - z);
            if (edge(kx, kz) > size + 9) break;
        }
        keepX = Math.floor(kx) + 0.5; keepZ = Math.floor(kz) + 0.5;
        keep = Math.min(size, Math.max(12, edge(keepX, keepZ) - 7));
        double tall = 0.85 + 0.55 * r.nextDouble() * r.nextDouble();
        floors = new int[]{0, 25 + r.nextInt(6), 0, 0};
        floors[2] = floors[1] + (int) (tall * (18 + r.nextInt(5)));
        floors[3] = floors[2] + (int) (tall * (14 + r.nextInt(9)));
        ribs = 7 + r.nextInt(4);
        crown = 16 + r.nextInt(16);
        RandomSource shape = RandomSource.create(seed ^ 0x48454144L);
        lost = shape.nextInt(3) == 0 ? 10 + 18 * shape.nextDouble() : 0;
        lean = shape.nextDouble() * 2 * Math.PI;
        int head = shape.nextInt(5);
        clawed = head < 3; lit = head != 2;

        walks = new int[n];
        for (int i = 0; i < n; i++) walks[i] = (int) Math.round(Math.max(ward(corners[i][0], corners[i][1]), land.applyAsDouble(corners[i][0], corners[i][1]))) + 14 + r.nextInt(5);
        threshold = (int) Math.round(ward(gateX - 6 * Math.cos(out), gateZ - 6 * Math.sin(out)));
        road[0] = threshold;
        // Level as far as the gatehouse reaches.
        for (int i = 1; i < road.length; i++) road[i] = i < 10 ? threshold : Math.clamp(land.applyAsDouble(gateX + i * Math.cos(out), gateZ + i * Math.sin(out)), road[i - 1] - 0.72, road[i - 1] + 0.72);
        breached = r.nextInt(6) == 0 ? -1 : (gate + 1 + r.nextInt(n - 1)) % n;
        breach = 0.35 + 0.3 * r.nextDouble();
        gap = 5 + 5 * r.nextDouble();
        hall = hall(r);
    }

    /** The natural ground, asked for once at each column: rules here come back to it many times over. */
    private static DoubleBinaryOperator remembered(int x, int z, DoubleBinaryOperator land) {
        int reach = WIDE + 80, side = 2 * reach + 1;
        var known = new java.util.concurrent.atomic.AtomicLongArray(side * side);
        return (px, pz) -> {
            int bx = (int) Math.floor(px), bz = (int) Math.floor(pz), i = bx - x + reach, j = bz - z + reach;
            if (i < 0 || j < 0 || i >= side || j >= side) return land.applyAsDouble(px, pz);
            long bits = known.get(j * side + i);
            if (bits != 0) return Double.longBitsToDouble(~bits);
            double height = land.applyAsDouble(bx + 0.5, bz + 0.5);
            known.set(j * side + i, ~Double.doubleToRawLongBits(height));
            return height;
        };
    }

    // Plan ---------------------------------------------------------------------------------------

    /** Blocks along and off the wall from corner i to the next: share along it, distance from its line, its length. */
    private double[] along(int i, double px, double pz) {
        double[] p = corners[i], q = corners[(i + 1) % corners.length];
        double dx = q[0] - p[0], dz = q[1] - p[1], length = Math.hypot(dx, dz);
        double t = ((px - p[0]) * dx + (pz - p[1]) * dz) / (length * length);
        double side = ((px - p[0]) * dz - (pz - p[1]) * dx) / length, inward = ((x - p[0]) * dz - (z - p[1]) * dx) > 0 ? 1 : -1;
        return new double[]{t, side * inward, length};
    }

    /** Blocks in from the curtain wall's line; negative outside. */
    private double edge(double px, double pz) {
        double nearest = 1e9;
        boolean within = false;
        for (int i = 0, j = corners.length - 1; i < corners.length; j = i++) {
            double[] p = corners[i], q = corners[j];
            if (p[1] > pz != q[1] > pz && px < (q[0] - p[0]) * (pz - p[1]) / (q[1] - p[1]) + p[0]) within = !within;
            double dx = q[0] - p[0], dz = q[1] - p[1], t = Math.clamp(((px - p[0]) * dx + (pz - p[1]) * dz) / (dx * dx + dz * dz), 0, 1);
            nearest = Math.min(nearest, Math.hypot(px - p[0] - t * dx, pz - p[1] - t * dz));
        }
        return within ? nearest : -nearest;
    }

    private double toKeep(double px, double pz) { return Math.hypot(px - keepX, pz - keepZ); }

    /** Height of the ward: the hill itself, eased, and level about the great tower. */
    private double ward(double px, double pz) {
        double under = base - Math.min(base, land.applyAsDouble(px, pz)), eased = base - Math.min(10, 0.5 * under);
        double t = Math.clamp((toKeep(px, pz) - keep - 5) / 14, 0, 1);
        return base * (1 - t) + eased * t;
    }

    private int[] hall(RandomSource r) {
        for (int tries = 0; tries < 200; tries++) {
            int half = 8 + r.nextInt(3), length = 17 + r.nextInt(10);
            boolean alongX = r.nextBoolean();
            int hx = x + r.nextInt(141) - 70, hz = z + r.nextInt(141) - 70;
            boolean fits = true;
            for (int k = 0; k < 9 && fits; k++) {
                double px = hx + (k % 3 - 1) * (alongX ? length : half), pz = hz + (k / 3 - 1) * (alongX ? half : length);
                double ahead = (px - gateX) * Math.cos(out) + (pz - gateZ) * Math.sin(out), aside = Math.abs((px - gateX) * Math.sin(out) - (pz - gateZ) * Math.cos(out));
                fits = edge(px, pz) > 11 && toKeep(px, pz) > keep + 12 && !(ahead > -60 && aside < 7);
            }
            if (fits) return new int[]{hx, hz, length, half, alongX ? 1 : 0, (int) Math.round(ward(hx, hz))};
        }
        return null;
    }

    private boolean inHall(double px, double pz, double margin) {
        if (hall == null) return false;
        double u = hall[4] == 1 ? px - hall[0] : pz - hall[1], w = hall[4] == 1 ? pz - hall[1] : px - hall[0];
        return Math.abs(u) <= hall[2] + margin && Math.abs(w) <= hall[3] + margin;
    }

    /** The ground once built on, at a column whose natural height is given. */
    double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, in = edge(cx, cz);
        if (in > 0) {
            if (inHall(cx, cz, 3)) return hall[5];
            double h = ward(cx, cz);
            // Up to the gate's threshold, and rough elsewhere.
            double way = lane(cx, cz);
            if (way < 12) { double t = Math.clamp((way - 4) / 8, 0, 1), near = Math.clamp(Math.hypot(cx - gateX, cz - gateZ) / 30 - 0.4, 0, 1); t = Math.max(t, near); h = threshold * (1 - t) + h * t; }
            return Math.round(h + rubble(cx, cz));
        }
        double h = natural;
        // A causeway to the gate over whatever dip lies before it.
        double ahead = (cx - gateX) * Math.cos(out) + (cz - gateZ) * Math.sin(out), aside = lane(cx, cz);
        if (ahead > 0 && ahead < road.length && aside < 40) {
            // Its banks lie one to one, up or down.
            double over = road[(int) ahead] - h, bank = Math.max(0, aside - 3.5);
            h += Math.signum(over) * Math.max(0, Math.abs(over) - bank);
        }
        return Math.round(h + rubble(cx, cz));
    }

    /** Blocks to the side of the line through the gate, on the side the gate is; large elsewhere. */
    private double lane(double px, double pz) {
        return (px - x) * Math.cos(out) + (pz - z) * Math.sin(out) < 0 ? 1e9 : Math.abs((px - gateX) * Math.sin(out) - (pz - gateZ) * Math.cos(out));
    }

    /** Height of the fallen stone about the breach. */
    private double rubble(double px, double pz) {
        if (breached < 0) return 0;
        double[] w = along(breached, px, pz);
        double s = (w[0] - breach) * w[2] / (gap + 3), o = w[1] / (w[1] < 0 ? 15 : 9), q = s * s + o * o;
        return q >= 1 ? 0 : 5.5 * (1 - q) * (0.75 + 0.5 * noise.at(px, pz, 5, 401));
    }

    /** What the ground is made of, or null where the region's own soil stays. */
    BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5, in = edge(cx, cz), mix = 0.5 * noise.even(px, pz, 6, 402) + 0.5 * noise.hash(px, pz, 403);
        if (rubble(cx, cz) > 0.8) return mix < 0.4 ? wall(px, base, pz, 0) : mix < 0.7 ? GRAVEL : worn(px, base, pz);
        double way = lane(cx, cz), ahead = (cx - gateX) * Math.cos(out) + (cz - gateZ) * Math.sin(out);
        if (way < 3.4 && ahead < road.length && (in > 0 || ahead > 0)) return mix < 0.62 ? (mix < 0.3 ? GRAVEL : paving(px, pz)) : null;
        if (in > 0) return inHall(cx, cz, 0) ? mix < 0.75 ? paving(px, pz) : null : mix < 0.16 ? GRAVEL : mix < 0.62 ? SOOT : mix < 0.7 ? paving(px, pz) : null;
        // The black has got into the soil for a little way outside too.
        return in > -14 && mix < 0.5 + in / 28 ? SOOT : null;
    }

    private BlockState paving(int px, int pz) { return noise.hash(px, pz, 404) < 0.5 ? stone.rubble() : stone.worn(); }

    /** The share of the region's own trees that stand here. */
    double trees(int px, int pz) {
        double in = edge(px + 0.5, pz + 0.5);
        return in > -CLEARING ? 0 : Math.min(1, (-in - CLEARING) / 24);
    }

    boolean covers(int px, int pz) { return edge(px + 0.5, pz + 0.5) > -4; }

    /** What it is like, for those who picture it. */
    String plan() {
        return "corners " + corners.length + " keep " + (int) keep + " floors " + java.util.Arrays.toString(floors) + " ribs " + ribs + " crown " + crown + " gate " + (int) gateX + " " + threshold + " " + (int) gateZ
                + " looking " + (int) Math.toDegrees(out) + " tower " + (int) keepX + " " + (int) keepZ + (breached >= 0 ? " breached" : "") + (hall == null ? "" : " hall " + java.util.Arrays.toString(hall))
                + " stone " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(stone.wall()[0].getBlock()).getPath();
    }

    // Stone --------------------------------------------------------------------------------------

    /** Whether the black has a stone: always at the great tower, then in tongues that reach less and less far. */
    private boolean black(int px, int y, int pz) {
        double d = toKeep(px + 0.5, pz + 0.5) - keep;
        if (d < 7) return true;
        return noise.even(px + pz * 0.6, y * 0.55 + pz * 0.8, 13, 405) > 0.12 + d / 52 + 0.12 * noise.hash(px * 7 + y, pz, 406);
    }

    private BlockState wall(int px, int y, int pz, int salt) {
        boolean black = black(px, y, pz);
        double streak = noise.hash(px * 3 + salt, pz, 407), speck = noise.hash(px * 17 + y, pz * 5 + y, 408);
        if (streak < 0.13 && noise.hash(px * 31 + y / 5, pz, 409) < 0.6 || speck < 0.05) return black ? BLACK_WORN : stone.worn();
        if (speck > 0.96) return black ? BLACK_RUBBLE : stone.rubble();
        // Blackstone lies in courses among the deepslate, not in specks.
        return black ? BLACK[noise.even(px + pz, y * 2.5, 9, 421) > 0.8 ? 2 : 0] : stone.wall()[(int) (speck * 97) % stone.wall().length];
    }
    private BlockState worn(int px, int y, int pz) { return black(px, y, pz) ? BLACK_RUBBLE : stone.rubble(); }
    private BlockState trim(int px, int y, int pz) { return black(px, y, pz) ? BLACK_TRIM : stone.trim(); }

    /** Dressed stone on the great tower, which has kept some of its first colour. */
    private BlockState tracery(int px, int y, int pz) { return noise.even(px + pz * 0.5, y + pz * 0.5, 17, 422) > 0.42 + 0.004 * (y - base) ? stone.trim() : BLACK_TRIM; }

    // Building -----------------------------------------------------------------------------------

    Masonry blocks() {
        Masonry known = made;
        if (known != null) return known;
        synchronized (this) { return made != null ? made : (made = build()); }
    }

    private int dug(int px, int pz) { return (int) ground(px, pz, land.applyAsDouble(px + 0.5, pz + 0.5)); }

    private Masonry build() {
        RandomSource r = RandomSource.create(seed ^ 0x43415354L);
        Masonry pile = new Masonry(base);
        for (int i = 0; i < corners.length; i++) curtain(pile, i);
        for (int i = 0; i < corners.length; i++) {
            double radius = 5.5 + 2.4 * r.nextDouble();
            int foot = (int) Math.round(ward(corners[i][0], corners[i][1]));
            boolean broken = r.nextInt(5) < 2;
            drum(pile, new Tower(Math.floor(corners[i][0]) + 0.5, Math.floor(corners[i][1]) + 0.5, radius, foot, walks[i], walks[i] + 8 + r.nextInt(13),
                    !broken && r.nextInt(5) < 3, broken ? 6 + 14 * r.nextDouble() : r.nextInt(3) == 0 ? 3 : 0, r.nextDouble() * 2 * Math.PI));
        }
        gatehouse(pile, r);
        if (hall != null) nave(pile, r);
        greatTower(pile, r);
        deadTrees(pile, r);
        return pile.finish(this::dug);
    }

    /** How high the walk of a wall is so far along it: from one tower's to the next in a few long steps. */
    private int walk(int i, double t) {
        int a = walks[i], b = walks[(i + 1) % walks.length];
        return a + (int) Math.round((b - a) * Math.clamp(Math.floor(t * 4 + 0.5) / 4, 0, 1));
    }

    /** A length of curtain wall: battered foot, pilasters, slits, corbels under a parapet, and blind arches on the ward's side. */
    private void curtain(Masonry pile, int i) {
        double[] p = corners[i], q = corners[(i + 1) % corners.length];
        int pad = 8;
        for (int px = (int) Math.min(p[0], q[0]) - pad; px <= Math.max(p[0], q[0]) + pad; px++) for (int pz = (int) Math.min(p[1], q[1]) - pad; pz <= Math.max(p[1], q[1]) + pad; pz++) {
            double[] w = along(i, px + 0.5, pz + 0.5);
            double t = w[0], in = w[1], arc = t * w[2];
            if (t < 0 || t > 1 || in < -WALL - 4 || in > WALL + 1) continue;
            int ground = Math.min(dug(px, pz), (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5))), foot = (int) Math.round(ward(p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t));
            int walk = walk(i, t), cut = Integer.MAX_VALUE;
            if (i == breached) {
                double off = Math.abs(t - breach) * w[2] - gap;
                if (off < 9) cut = (int) (foot + 2 + Math.max(0, off) * 2.1 + 3 * noise.at(px, pz, 4, 410));
            }
            double bay = Math.floorMod((int) Math.floor(arc), 10);
            boolean pilaster = bay < 3;
            for (int y = ground - 3; y <= walk + 3 && y <= cut; y++) {
                int up = y - walk;
                double face = -WALL - 0.5 - (pilaster && up < -3 ? 1 : 0) - Math.clamp((foot + 5 - y) * 0.4, 0, 3);
                BlockState state = null;
                if (up <= 0) {
                    if (up > -4 && in < -WALL - 0.5) {
                        // Corbels: every other block, stepping out to carry the parapet.
                        if (in >= -WALL - 1.6 && (up >= -1 || Math.floorMod((int) Math.floor(arc), 2) == 0)) state = trim(px, y, pz);
                    } else if (in >= face && in <= WALL + 0.5) {
                        state = up == 0 || y == foot + 6 && in < -WALL + 0.5 ? trim(px, y, pz) : wall(px, y, pz, 0);
                        // Slits look out from the middle of every bay.
                        if (bay == 6 && Math.floorMod(foot + 10 - y, 60) < 3 && in < -WALL + 1) state = AIR;
                        // Blind arches towards the ward.
                        double from = Math.abs(bay + 0.5 - 6.5), high = foot + 9 - from * from * 0.55;
                        if (in > WALL - 0.6 && from < 3.2 && y > foot && y < Math.min(high, walk - 3)) state = AIR;
                    }
                } else if (in < -WALL + 0.5 && in >= -WALL - 1.6) {
                    if (up == 1 || Math.floorMod((int) Math.floor(arc), 5) < 3) state = up == 3 ? trim(px, y, pz) : wall(px, y, pz, 1);
                } else if (up == 1 && in > WALL - 0.5 && in <= WALL + 0.5 && noise.hash(px, pz, 411) < 0.5) state = wall(px, y, pz, 1);
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** A round tower: spreading foot, slits, a corbelled head, a stair winding up inside, sometimes the cone of its roof. */
    private void drum(Masonry pile, Tower t) {
        int n = (int) t.radius + 5, cx = (int) Math.floor(t.x), cz = (int) Math.floor(t.z), ring = (int) (t.radius * 6);
        double inner = t.radius - 2.4, tread = Math.max(1, inner - 1), steps = 2 * Math.PI * tread * 0.5;
        int cone = (int) (t.radius * 2.3);
        for (int px = cx - n; px <= cx + n; px++) for (int pz = cz - n; pz <= cz + n; pz++) {
            double dx = px + 0.5 - t.x, dz = pz + 0.5 - t.z, d = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            if (d > t.radius + 3.6) continue;
            int ground = Math.min(dug(px, pz), (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5)));
            double cut = t.loss == 0 ? 1e9 : t.top + 4 - t.loss * (1 + 0.9 * (dx * Math.cos(t.lean) + dz * Math.sin(t.lean)) / t.radius) + 3 * noise.at(px, pz, 3, 412);
            int slot = Math.floorMod((int) Math.floor((a + Math.PI) / (2 * Math.PI) * ring), 5);
            double slit = Math.abs(Math.sin(a * 2.5 + t.lean)) * d / 2.5;
            for (int y = ground - 3; y <= t.top + cone + 1; y++) {
                if (y > cut) break;
                int up = y - t.top;
                BlockState state = null;
                if (up <= 0) {
                    boolean head = up > -6;
                    double face = head ? t.radius + (up > -4 ? 1.3 : slot % 2 == 0 ? 0.9 : 0) : t.radius + Math.clamp((t.foot + 7 - y) * 0.4, 0, 3.2);
                    if (d <= face) {
                        boolean course = up == 0 || up == -4 || !head && Math.floorMod(y - t.foot, 11) == 9 && d > t.radius - 0.8;
                        state = course ? trim(px, y, pz) : wall(px, y, pz, 2);
                        if (d < inner && y > t.foot) {
                            state = AIR;
                            // Half steps against the wall, a storey to each turn.
                            if (d > inner - 2.2) {
                                double rise = Math.floorMod((long) ((a + t.lean) * 1000), 6283L) / 1000.0 * tread * 0.5, h = y - t.foot - 1;
                                double from = rise + Math.floor((h - rise + 1) / steps) * steps;
                                if (h >= Math.floor(from) - 0.01 && h < from + 0.01 || h == Math.floor(from)) state = from - Math.floor(from) >= 0.5 ? trim(px, y, pz) : slab(px, y, pz);
                            }
                            // The deck, with a hole for the stair.
                            if (up == 0 && d < inner - 2.2) state = trim(px, y, pz);
                        } else if (slit < 0.5 && !head && y > t.foot + 6 && Math.floorMod(y - t.foot, 11) >= 3 && Math.floorMod(y - t.foot, 11) <= 6) state = AIR;
                        // Doors: to the ward below and to the wall walks either way.
                        double toMiddle = Math.abs(Math.atan2(Math.sin(a - Math.atan2(z - t.z, x - t.x)), Math.cos(a - Math.atan2(z - t.z, x - t.x)))) * d;
                        if (toMiddle < 1.2 && d > inner - 0.5 && y > t.foot && y <= t.foot + 3) state = AIR;
                        if (d > inner - 0.5 && y > t.walk && y <= t.walk + 3 && onWalk(px, pz)) state = AIR;
                    }
                } else {
                    double k = up - 1;
                    if (t.roofed) {
                        double out = (t.radius + 1.8) * (1 - k / cone);
                        if (d <= out && d > out - 1.5 && noise.even(a * 5 + k * 0.1, k, 5, 413) > 0.22) state = noise.hash(px * 5 + y, pz, 414) < 0.2 ? ROOF_WORN : ROOF;
                        else if (d < 0.8 && k < cone) state = BARK;
                    } else if (up <= 3 && d > t.radius - 0.3 && d <= t.radius + 1.3 && (up == 1 || slot < 3)) state = up == 3 ? trim(px, y, pz) : wall(px, y, pz, 1);
                }
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    private boolean onWalk(int px, int pz) {
        for (int i = 0; i < corners.length; i++) { double[] w = along(i, px + 0.5, pz + 0.5); if (w[0] > 0 && w[0] < 1 && Math.abs(w[1]) < 1.1) return true; }
        return false;
    }

    private BlockState slab(int px, int y, int pz) { return (black(px, y, pz) ? Blocks.DEEPSLATE_BRICK_SLAB : Blocks.STONE_BRICK_SLAB).defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM); }

    /** Two towers and a deep pointed arch between them, its portcullis half down. */
    private void gatehouse(Masonry pile, RandomSource r) {
        double c = Math.cos(out), s = Math.sin(out), radius = 6 + r.nextDouble();
        int top = threshold + 24 + r.nextInt(7), walk = walk(gate, 0.5);
        for (int side = -1; side <= 1; side += 2)
            drum(pile, new Tower(Math.floor(gateX + c * 3 - s * side * (radius + 3.5)) + 0.5, Math.floor(gateZ + s * 3 + c * side * (radius + 3.5)) + 0.5, radius, threshold, walk, top + r.nextInt(5),
                    false, r.nextInt(3) == 0 ? 8 + 6 * r.nextDouble() : 0, r.nextDouble() * 6));
        int raised = 3 + r.nextInt(4);
        for (int px = (int) gateX - 18; px <= gateX + 18; px++) for (int pz = (int) gateZ - 18; pz <= gateZ + 18; pz++) {
            double dx = px + 0.5 - gateX, dz = pz + 0.5 - gateZ, u = dx * c + dz * s, w = Math.abs(-dx * s + dz * c);
            // The towers spread at the foot: the way between them is kept open.
            if ((u < -8 && u > -15 || u > 7 && u < 15) && w < 3.4) for (int k = 1; k <= 9; k++) pile.put(px, (u > 0 ? Math.max(dug(px, pz), threshold - 6) : dug(px, pz)) + k, pz, AIR);
            if (u < -8 || u > 7 || w > 6) continue;
            for (int y = threshold - 6; y <= top - 4; y++) {
                int k = y - threshold;
                // The arch steps in from its face: three orders, each narrower than the last.
                double order = u > 5.5 ? 1.6 : u > 4.4 ? 0.8 : u < -6.5 ? 0.8 : 0, half = 3.2 + order, high = 8.5 + order;
                boolean open = w < half && k >= 1 && k < 3.5 + (high - 3.5) * Math.pow(Math.max(0, 1 - w / half), 0.55);
                BlockState state = open ? AIR : k <= 0 ? w < 3.4 ? paving(px, pz) : wall(px, y, pz, 3) : wall(px, y, pz, 3);
                if (!open && w < half + 1 && k >= 1 && k < 10.5 && order > 0) state = trim(px, y, pz);
                if (open && Math.floor(u) == 1 && k >= raised) state = BARS;
                // A tall blind window over the arch.
                if (u > 5.9 && w < 1.6 && k > 12 && k < top - threshold - 6 - w * 1.5) state = u > 6.4 ? AIR : GLASS;
                if (y == top - 4 && (u > 5.6 || u < -6.6)) state = trim(px, y, pz);
                pile.put(px, y, pz, state);
                if (y == top - 4 && (u > 5.6 || u < -6.6)) for (int m = 1; m <= 3; m++) if (m == 1 || Math.floorMod((int) Math.floor(-dx * s + dz * c), 5) < 3) pile.put(px, y + m, pz, wall(px, y + m, pz, 3));
            }
        }
    }

    /** The roofless hall: buttressed walls with tall windows, and the pointed arches that carried its roof standing bare. */
    private void nave(Masonry pile, RandomSource r) {
        int length = hall[2], half = hall[3], floor = hall[5], high = half + 5 + r.nextInt(3), bay = 5 + r.nextInt(2);
        double pitch = 1.25;
        long fallen = r.nextLong();
        for (int u = -length - 2; u <= length + 2; u++) for (int w = -half - 4; w <= half + 4; w++) {
            int px = hall[4] == 1 ? hall[0] + u : hall[0] + w, pz = hall[4] == 1 ? hall[1] + w : hall[1] + u;
            int at = Math.floorDiv(u + length, bay), in = Math.floorMod(u + length, bay), aw = Math.abs(w);
            boolean end = Math.abs(u) >= length - 1 && Math.abs(u) <= length, side = aw >= half - 1 && aw <= half, frame = in == 0 && Math.abs(u) <= length;
            double gable = high + 2 + (half - aw) * pitch, cut = high + 6 + 9 * noise.at(px, pz, 11, 415) + 3 * noise.at(px, pz, 3, 416);
            for (int y = Math.min(dug(px, pz), (int) land.applyAsDouble(px, pz)) - 2; y <= floor + gable + 2; y++) {
                int k = y - floor;
                BlockState state = null;
                if (end && aw <= half) {
                    // A round window over the door in each gable.
                    boolean door = k >= 1 && aw < 2.5 && k < 6 - aw * 0.9, rose = Math.hypot(w, k - high - 0.5) < half * 0.42;
                    if (k <= gable && k <= cut + 7) state = door || rose && Math.hypot(w, k - high - 0.5) > 0.8 && Math.abs(w) > 0 && k != high ? AIR : k > gable - 1.3 ? trim(px, y, pz) : wall(px, y, pz, 4);
                } else if (side && Math.abs(u) <= length) {
                    boolean window = Math.abs(in - bay / 2.0) < 1.1 && k > 3 && k < high - 2 - Math.abs(in - bay / 2.0);
                    if (k <= Math.min(high, frame ? 99 : cut)) state = window ? AIR : k == high || k == 3 ? trim(px, y, pz) : wall(px, y, pz, 4);
                } else if (frame && aw > half && aw <= half + 3) {
                    if (k <= high - 2 - (aw - half) * 3) state = k == high - 2 - (aw - half) * 3 ? trim(px, y, pz) : wall(px, y, pz, 4);
                }
                // The great arches: some whole, some snapped off part way up.
                if (frame && !end && aw <= half - 1 && k > 3) {
                    double inner = 5 + (gable + (half - (half - aw)) * pitch - 9) * Math.pow(Math.max(0, 1 - Math.pow(aw / (half - 0.5), 1.8)), 0.6);
                    boolean whole = RandomSource.create(fallen + at * 7919L).nextInt(5) < 3;
                    double snapped = whole ? -1 : 2 + RandomSource.create(fallen + at * 104729L + (w > 0 ? 1 : 0)).nextInt(half);
                    if (k >= inner && k <= gable && aw >= snapped) state = k > gable - 1.2 ? trim(px, y, pz) : wall(px, y, pz, 4);
                }
                if (k <= 0 && aw <= half && Math.abs(u) <= length && state == null) state = k == 0 ? paving(px, pz) : wall(px, y, pz, 4);
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    // The great tower ----------------------------------------------------------------------------

    private void greatTower(Masonry pile, RandomSource r) {
        int roof = floors[3], n = (int) keep + 12, cx = (int) Math.floor(keepX), cz = (int) Math.floor(keepZ), deep = 15;
        double door = Math.atan2(gateZ - keepZ, gateX - keepX), pitch = 2 * Math.PI / ribs, first = door + pitch / 2;
        double hollow = keep - 5, mid = keep - 3.4, turn = 2 * Math.PI * mid * 0.5;
        double lantern = 5.5 + r.nextInt(2);
        int spire = 16 + r.nextInt(9);
        for (int px = cx - n; px <= cx + n; px++) for (int pz = cz - n; pz <= cz + n; pz++) {
            double dx = px + 0.5 - keepX, dz = pz + 0.5 - keepZ, d = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            if (d > keep + 11) continue;
            double slot = (a - first) / pitch, off = slot - Math.round(slot), aside = Math.abs(off) * pitch * d, between = Math.abs(Math.abs(off) - 0.5) * pitch * d;
            double front = Math.abs(Math.atan2(Math.sin(a - door), Math.cos(a - door))) * d;
            int ground = Math.min(dug(px, pz), (int) Math.floor(land.applyAsDouble(px + 0.5, pz + 0.5)));
            for (int y = Math.min(ground, base) - deep - 3; y <= base + roof + spire + 14; y++) {
                int k = y - base;
                int storey = k <= floors[1] ? 0 : k <= floors[2] ? 1 : 2;
                double body = keep - 0.8 * storey, up = k - floors[storey], tall = floors[storey + 1] - floors[storey];
                BlockState state = null;
                if (k <= roof) {
                    // Buttresses lose a step at every third of a storey, each step capped with a slope.
                    double step = Math.floor(k / 9.0), reach = Math.max(1.6, 9.2 - 1.05 * step), into = k - step * 9;
                    if (into > 6) reach = Math.max(1.6, reach - 1.05 * (into - 6) / 3);
                    double spread = Math.clamp((6 - k) * 0.45, 0, 2.7);
                    boolean rib = aside < (k < floors[1] ? 1.7 : 1.4) && d <= body + reach;
                    boolean course = up == tall || k == 7 || up == 3 && storey > 0;
                    double skin = body + spread + (course ? 0.9 : 0);
                    if (d <= skin || rib) state = course && d > body - 0.5 || rib && (into > 5.9 && d > body + reach - 1.5) ? tracery(px, y, pz) : wall(px, y, pz, 5);
                    // Tall windows between the buttresses, cut back in two steps to dark glass.
                    double low = storey == 0 ? 9 : 5, topmost = tall - 4, width = Math.min(3.6, pitch * body / 2 - 2.8);
                    if (state != null && !rib && up > low && up < tall - 1 && k > 7) {
                        double head = topmost - Math.pow(between / width, 1.5) * 4.5;
                        boolean mullion = between < 0.55 && width > 2;
                        if (between < width + 0.9 && up < head + 1.3 && d > body - 0.6) state = tracery(px, y, pz);
                        if (between < width && up < head && d > body - 0.6) state = AIR;
                        else if (between < width && up < head && d > body - 1.6) state = tracery(px, y, pz);
                        if (between < width - 0.9 && up < head - 1 && d > body - 1.6 && !(d <= body - 0.6 && mullion)) state = AIR;
                        else if (between < width - 0.9 && up < head - 1 && d > body - 2.5 && d <= body - 1.6) state = noise.hash(px * 3 + y, pz, 417) < 0.86 ? GLASS : AIR;
                    }
                    state = inside(px, y, pz, k, d, a, state, hollow, mid, turn, door, pitch, first, deep);
                    // The great door, in four orders.
                    if (k >= 1 && d > hollow - 0.5 && d < keep + 5) {
                        double order = d > keep + 1.2 ? 2.4 : d > keep ? 1.6 : d > keep - 1.2 ? 0.8 : 0, half = 2.2 + order, high = 7 + 1.3 * order;
                        double arch = 3 + (high - 3) * Math.pow(Math.max(0, 1 - front / half), 0.55);
                        if (front < half && k < arch) state = AIR;
                        else if (front < half + 1.1 && k < high + 1.5 && state != null && d > keep - 1.5) state = noise.hash(px, y, 418) < 0.06 ? GILT : tracery(px, y, pz);
                    }
                } else {
                    double t = k - roof;
                    // A walk round the head on corbels, with spikes for a parapet.
                    double head = keep - 1.6;
                    if (t <= 4 && d <= head + 0.6 * t && d > head - 0.7) state = t == 4 ? BLACK_TRIM : wall(px, y, pz, 5);
                    if (t > 4 && t <= 9 && d > head + 1.2 && d <= head + 2.6) {
                        double tooth = Math.abs(slot * 3 - Math.round(slot * 3)) / 3 * pitch * d;
                        if (t == 5 || tooth < 1.5 - (t - 6) * 0.4) state = wall(px, y, pz, 5);
                    }
                    // The lantern, open between its piers, and its spire.
                    if (lit && d <= lantern && t <= spire - 9) {
                        double pier = Math.abs(slot * 1 - Math.round(slot)) * pitch * d;
                        boolean solid = t <= 3 || t > spire - 12 || pier < 0.95;
                        if (d > lantern - 1.7 && solid) state = t == 3 || t == spire - 12 ? BLACK_TRIM : wall(px, y, pz, 5);
                        else if (t <= 1) state = BLACK_TRIM;
                    }
                    double cap = (lantern + 0.6) * (1 - (t - spire + 9) / 22.0);
                    if (lit && t > spire - 9 && d <= cap && (d > cap - 1.4 || cap < 2)) state = ROOF;
                }
                if (state != null && k <= gone(dx, dz)) pile.put(px, y, pz, state);
            }
        }
        if (clawed) claws(pile, r, first, pitch);
        hearts(pile, r, door, hollow, deep);
    }

    /** What is within the great tower's walls: halls with domed vaults, the stair in the wall, the crypt and its own stair. */
    private BlockState inside(int px, int y, int pz, int k, double d, double a, BlockState state, double hollow, double mid, double turn, double door, double pitch, double first, int deep) {
        // The crypt.
        if (k <= 0 && k > -deep) {
            double high = -4 - 5 * Math.pow(d / hollow, 3);
            if (d < hollow - 0.4 && k < high) return AIR;
            return stairs(px, y, pz, k, d, a, state, hollow, mid, door + Math.PI, -1, -deep, 0, turn);
        }
        if (k == -deep && d < hollow + 1) return d < hollow - 3 && Math.floor(d) % 3 == 0 ? BLACK_TRIM : wall(px, y, pz, 6);
        if (k <= -deep) return state;
        int storey = k <= floors[1] ? 0 : k <= floors[2] ? 1 : 2;
        int up = k - floors[storey], tall = floors[storey + 1] - floors[storey];
        if (d < hollow && up > 0) {
            // Ribs run up the wall and across the vault to its crown.
            double slot = (a - first) / pitch, aside = Math.abs(slot - Math.round(slot)) * pitch * d;
            double vault = tall - 3 - Math.min(9, tall * 0.42) * Math.pow(d / hollow, 2.6);
            boolean rib = aside < 0.8 && (d > hollow - 1.3 || up > vault - 1.6);
            if (up <= vault && !rib) state = AIR;
            else state = rib ? BLACK_TRIM : wall(px, y, pz, 6);
            // A gallery halfway up the great hall.
            if (storey == 0 && d > hollow - 3.2 && Math.abs(up - tall / 2) <= 1 && up <= vault) {
                if (up == tall / 2 - 1) state = BLACK_TRIM;
                else if (d <= hollow - 2.2 && up == tall / 2 && noise.hash(px, pz, 419) < 0.8) state = wall(px, y, pz, 6);
            }
        }
        if (k > 0) state = stairs(px, y, pz, k, d, a, state, hollow, mid, door + 0.45, 1, 0, floors[3], turn);
        if (k > 0 && k <= 4) state = stairs(px, y, pz, k, d, a, state, hollow, mid, door + Math.PI, -1, -deep, 0, turn);
        // Doorways from the stair to each floor and to the gallery.
        for (int f = 0; f < 5; f++) {
            int level = f < 3 ? floors[f] : f == 3 ? floors[1] / 2 - 1 : floors[3];
            if (f == 4 || k <= level || k > level + 3) continue;
            double where = door + 0.45 + (level + 0.8) / (mid * 0.5);
            if (Math.abs(Math.atan2(Math.sin(a - where), Math.cos(a - where))) * d < 1.2 && d > hollow - 1.6 && d < mid) state = AIR;
        }
        // The crypt's stair opens behind the throne.
        double back = door + Math.PI - 0.06;
        if (k > 0 && k <= 3 && Math.abs(Math.atan2(Math.sin(a - back), Math.cos(a - back))) * d < 1.2 && d > hollow - 1.6 && d < mid + 1) state = AIR;
        return state;
    }

    /** A stair in the thickness of the wall, rising by half steps the way it turns, or going down. */
    private BlockState stairs(int px, int y, int pz, int k, double d, double a, BlockState state, double hollow, double mid, double from, int way, int low, int high, double turn) {
        if (Math.abs(d - mid) > 1.05) {
            // The foot of the crypt's stair opens into it.
            double at = from + way * deepTurn(low, mid);
            if (way < 0 && k > low && k <= low + 3 && d < mid && d > hollow - 1.6 && Math.abs(Math.atan2(Math.sin(a - at), Math.cos(a - at))) * d < 1.3) return AIR;
            return state;
        }
        double round = (a - from) * (way > 0 ? 1 : -1);
        round -= Math.floor(round / (2 * Math.PI)) * 2 * Math.PI;
        for (int j = 0; j < 8; j++) {
            double h = (round * mid * 0.5 + j * turn) * way;
            if (h > high || h < low) continue;
            double rise = k - h;
            if (rise > 0.25 && rise <= 4.2) return Math.abs(rise - 0.5) < 0.26 ? slab(px, y, pz) : AIR;
            if (rise > -0.75 && rise <= 0.25) return trim(px, y, pz);
        }
        return state;
    }

    /** Height above the threshold over which the great tower's head has come down, at a place measured from its middle. */
    private double gone(double dx, double dz) {
        if (lost == 0) return 1e9;
        double side = (dx * Math.cos(lean) + dz * Math.sin(lean)) / keep;
        return floors[3] - lost * (0.55 + 0.75 * side) + 3.5 * noise.at(keepX + dx, keepZ + dz, 5, 423) + 1.5 * noise.at(keepX + dx, keepZ + dz, 2, 424);
    }

    private static double deepTurn(int low, double mid) { return (-low - 0.8) / (mid * 0.5); }

    /** Stone claws that spring from the head of every buttress and close over the tower. Some have snapped. */
    private void claws(Masonry pile, RandomSource r, double first, double pitch) {
        double from = keep + 0.6;
        for (int i = 0; i < ribs; i++) {
            double a = first + i * pitch, whole = r.nextInt(3) == 0 ? 0.3 + 0.4 * r.nextDouble() : 1, high = crown * (0.85 + 0.3 * r.nextDouble());
            for (double t = 0; t <= whole; t += 0.012) {
                double at = from + 4.2 * Math.sin(Math.PI * Math.min(1, t * 1.25)) - keep * 0.62 * t * t, y = base + floors[3] - 7 + (high + 7) * t, thick = 2.1 * (1 - 0.72 * t);
                double mx = keepX + at * Math.cos(a), mz = keepZ + at * Math.sin(a);
                if (floors[3] - 9 > gone(mx - keepX, mz - keepZ)) break;
                int n = (int) Math.ceil(thick);
                for (int bx = -n; bx <= n; bx++) for (int by = -n; by <= n; by++) for (int bz = -n; bz <= n; bz++) {
                    int px = (int) Math.floor(mx) + bx, py = (int) Math.floor(y) + by, pz = (int) Math.floor(mz) + bz;
                    if (Math.hypot(Math.hypot(px + 0.5 - mx, pz + 0.5 - mz), py + 0.5 - y) <= thick && Math.hypot(px + 0.5 - keepX, pz + 0.5 - keepZ) > keep - 6 - 20 * t)
                        pile.put(px, py, pz, wall(px, py, pz, 7));
                }
            }
        }
    }

    /** What is left in the halls: a throne, cold hearths, the dead who stayed, and in the crypt what they kept. */
    private void hearts(Masonry pile, RandomSource r, double door, double hollow, int deep) {
        double c = -Math.cos(door), s = -Math.sin(door);
        for (int px = (int) (keepX - hollow); px <= keepX + hollow; px++) for (int pz = (int) (keepZ - hollow); pz <= keepZ + hollow; pz++) {
            double dx = px + 0.5 - keepX, dz = pz + 0.5 - keepZ, u = dx * c + dz * s, w = Math.abs(-dx * s + dz * c), d = Math.hypot(dx, dz);
            if (d > hollow - 1.4) continue;
            double q = Math.hypot(dx - c * (hollow - 6), dz - s * (hollow - 6));
            for (int k = 1; k <= 2; k++) if (q < 5.2 - 1.6 * k) pile.put(px, base + k, pz, BLACK_TRIM);
            // The throne's back, taller than anyone who sat in it.
            double seat = u - (hollow - 5.4);
            if (seat >= 0 && seat < 1 && w < 2) for (int k = 3; k <= 11 - (int) (w * 2.5); k++) pile.put(px, base + k, pz, w < 0.5 && k > 7 ? GILT : BLACK_TRIM);
            if (seat >= -1 && seat < 0 && w < 0.8) pile.put(px, base + 3, pz, BLACK_TRIM);
            // Bones of a carpet from the door.
            if (w < 1.5 && u < hollow - 9 && noise.hash(px, pz, 420) < 0.5) pile.put(px, base + 1, pz, CARPET);
        }
        BlockState cold = Blocks.CAMPFIRE.defaultBlockState().setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false);
        for (int side = -1; side <= 1; side += 2) pile.put((int) Math.floor(keepX - s * side * hollow * 0.55), base + 1, (int) Math.floor(keepZ + c * side * hollow * 0.55), cold);
        chest(pile, r, (int) Math.floor(keepX), base - deep + 1, (int) Math.floor(keepZ), "hoard");
        chest(pile, r, (int) Math.floor(keepX + 3), base + floors[2] + 1, (int) Math.floor(keepZ), "store");
        dead(pile, r, (int) Math.floor(keepX), base + 1, (int) Math.floor(keepZ), "zombie");
        dead(pile, r, (int) Math.floor(keepX), base + floors[1] + 1, (int) Math.floor(keepZ), "skeleton");
        dead(pile, r, (int) Math.floor(keepX - 3), base - deep + 1, (int) Math.floor(keepZ), r.nextBoolean() ? "zombie" : "skeleton");
        if (hall != null) dead(pile, r, hall[0], hall[5] + 1, hall[1], "zombie");
    }

    private void chest(Masonry pile, RandomSource r, int px, int y, int pz, String table) {
        pile.put(px, y, pz, Blocks.CHEST.defaultBlockState());
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:chest");
        tag.putString("LootTable", "elysium_atlas:chests/court/" + table);
        tag.putLong("LootTableSeed", r.nextLong());
        pile.tag(px, y, pz, tag);
    }

    private void dead(Masonry pile, RandomSource r, int px, int y, int pz, String mob) {
        CompoundTag tag = dev.elysium.atlas.site.StationSpawners.tag(mob, 4 + r.nextInt(4), 2 + r.nextInt(2), "elysium_atlas:spawners/gate");
        tag.putString("id", "minecraft:trial_spawner");
        pile.put(px, y, pz, Blocks.TRIAL_SPAWNER.defaultBlockState());
        pile.tag(px, y, pz, tag);
    }

    /** Bare trees in the ward and before the walls. */
    private void deadTrees(Masonry pile, RandomSource r) {
        for (int i = 0; i < 26; i++) {
            double a = r.nextDouble() * 2 * Math.PI, d = 20 + 75 * r.nextDouble();
            int px = (int) (x + d * Math.cos(a)), pz = (int) (z + d * Math.sin(a));
            double in = edge(px, pz);
            if (in < -20 || Math.abs(in) < 9 || toKeep(px, pz) < keep + 12 || inHall(px, pz, 7) || lane(px, pz) < 7) continue;
            int foot = dug(px, pz), high = 6 + r.nextInt(8);
            for (int k = 0; k <= high; k++) pile.put(px, foot + k, pz, BARK);
            for (int b = 0; b < 4 + r.nextInt(4); b++) {
                double way = r.nextDouble() * 2 * Math.PI, bx = px, bz = pz, by = foot + high * (0.4 + 0.6 * r.nextDouble());
                int lx = px, ly = (int) by, lz = pz;
                for (int k = 0; k < 3 + r.nextInt(4); k++) {
                    bx += 0.95 * Math.cos(way); bz += 0.95 * Math.sin(way); by += 0.55;
                    int gx = (int) Math.round(bx), gy = (int) by, gz = (int) Math.round(bz);
                    // One face to the next, never corner to corner.
                    while (lx != gx || ly != gy || lz != gz) {
                        if (lx != gx) lx += Integer.signum(gx - lx); else if (lz != gz) lz += Integer.signum(gz - lz); else ly += Integer.signum(gy - ly);
                        if (pile.get(lx, ly, lz) == null) pile.put(lx, ly, lz, BARK);
                    }
                    way += 0.5 * (r.nextDouble() - 0.5);
                }
            }
        }
    }

    /** A place on the road before the gate, for the walking test. */
    int[] approach() { return new int[]{(int) Math.floor(gateX + 34 * Math.cos(out)), (int) Math.floor(gateZ + 34 * Math.sin(out))}; }

    /** Where one should be able to walk: the ward, the three halls, the roof, the crypt and the top of a wall. */
    int[][] landmarks() {
        int kx = (int) Math.floor(keepX), kz = (int) Math.floor(keepZ), far = (int) (keep * 0.55), whole = breached == gate ? (gate + 1) % corners.length : gate;
        double[] p = corners[whole], q = corners[(whole + 1) % corners.length];
        return new int[][]{{(int) Math.floor(gateX - 14 * Math.cos(out)), threshold + 1, (int) Math.floor(gateZ - 14 * Math.sin(out))}, {kx, base + 1, kz}, {kx, base + floors[1] + 1, kz}, {kx, base + floors[2] + 1, kz},
                {kx + far, base + floors[3] + 1, kz}, {kx, base - 14, kz}, {(int) Math.floor(p[0] + 0.25 * (q[0] - p[0])), walk(whole, 0.25) + 1, (int) Math.floor(p[1] + 0.25 * (q[1] - p[1]))}};
    }

    // Into the world -----------------------------------------------------------------------------

    int roof(int px, int pz) { return blocks().roof(px, pz); }
    /** The highest it may reach, known without building it. */
    int summit() { return base + floors[3] + 60; }
    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) { blocks().place(section, cx, cy, cz, blockEntities); }
    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) { blocks().far(level, x0, y0, z0, height, out); }
}
