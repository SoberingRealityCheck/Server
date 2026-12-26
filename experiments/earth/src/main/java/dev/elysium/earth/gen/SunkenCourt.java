package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A sunken court of the kingdoms after the old world: a garden dug deep into the ground, out of the wind and out of
 * sight until one stands at its rim. Round its sides stand storeys of fluted columns with dark galleries between them;
 * below, terraces curve about a pool that sits well off the middle, so that they climb high on one side and hardly at all
 * on the other. Straight stairs cut across them and out through the columns to the rim. Some of the wall has come down.
 *
 * <p>Everything is drawn by the seed. The terraces are part of the ground itself, so the region's own soil, grass and
 * flowers grow on them.
 */
final class SunkenCourt {
    /** Blocks from the middle that anything dug or built can reach, and where the region's woods are back to themselves. */
    static final int WIDE = 104, CLEARING = 12;
    /** How thick the colonnade is, its dark back wall included. */
    private static final int THICK = 6;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(),
            MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), DARK = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), SHADE = Blocks.DEEPSLATE_TILES.defaultBlockState(),
            GILT = Blocks.GILDED_BLACKSTONE.defaultBlockState();

    enum Focus { POOL, GREAT_TREE, DRY_BASIN }

    final int x, z, base;
    private final long seed;
    private final Noise noise;
    private final Decay decay;
    private final GateHall.Stone stone;
    private final double radius, stretch, turn, wave2, wave3;
    final int depth;
    private final double fx, fz, floorRadius;
    final Focus focus;
    private final int pool;
    /** Outer distance from the pool of each terrace and its height above the floor. */
    private final double[] reach;
    private final int[] rise;
    private final int storey, bay;
    private final double column;
    /** Where the wall has fallen: direction, half width in radians, how much of the depth its slope of rubble fills. */
    private final double[][] falls;
    /** Stairs as straight lines from near the pool: from x, z, along x, z (unit), length, half width. */
    private final double[][] stairs;
    private volatile Map<Long, List<GateHall.Block>> cubes;
    private Long2IntOpenHashMap roofs;
    private int highest;

    SunkenCourt(int x, int z, int base, long seed, Noise noise, Decay decay) {
        this.x = x; this.z = z; this.base = base; this.seed = seed; this.noise = noise; this.decay = decay;
        RandomSource r = RandomSource.create(seed);
        GateHall.Stone[] of = GateHall.stones(decay);
        stone = of[r.nextInt(of.length)];
        radius = 34 + r.nextInt(23);
        stretch = 0.82 + 0.4 * r.nextDouble();
        turn = r.nextDouble() * Math.PI;
        wave2 = r.nextDouble() * 6.3; wave3 = r.nextDouble() * 6.3;
        depth = Math.min(28 + r.nextInt(21), (int) (radius * 0.85));
        double toward = r.nextDouble() * 2 * Math.PI, off = radius * (0.18 + 0.28 * r.nextDouble());
        fx = x + off * Math.cos(toward); fz = z + off * Math.sin(toward);
        floorRadius = Math.max(9, radius * (0.24 + 0.14 * r.nextDouble()));
        int roll = r.nextInt(20);
        focus = roll < 13 ? Focus.POOL : roll < 16 ? Focus.GREAT_TREE : Focus.DRY_BASIN;
        pool = 4 + r.nextInt((int) Math.max(1, floorRadius - 7));

        // Terraces, each of its own width and height, as far as the columns need left standing above them.
        List<double[]> steps = new ArrayList<>();
        int most = (int) (depth * (0.34 + 0.24 * r.nextDouble())), height = 0, tread = 4 + r.nextInt(3), riser = 2 + r.nextInt(3);
        for (double q = floorRadius; height < most; ) {
            q += tread + r.nextInt(3) - 1;
            steps.add(new double[]{q, height});
            height += Math.min(most - height, riser + r.nextInt(2));
        }
        steps.add(new double[]{1e9, height});
        reach = steps.stream().mapToDouble(s -> s[0]).toArray();
        rise = steps.stream().mapToInt(s -> (int) s[1]).toArray();

        storey = 11 + r.nextInt(7);
        bay = 6 + r.nextInt(3);
        column = Math.min(bay - 2.4, 2.8 + 1.8 * r.nextDouble());

        int fallen = r.nextInt(5) == 0 ? 0 : r.nextInt(4) == 0 ? 2 : 1;
        falls = new double[fallen][];
        for (int i = 0; i < fallen; i++) falls[i] = new double[]{r.nextDouble() * 2 * Math.PI, 0.3 + 0.3 * r.nextDouble(), 0.4 + 0.35 * r.nextDouble()};

        int count = 1 + r.nextInt(3);
        stairs = new double[count][];
        double first = r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < count; i++) {
            double a = first + 2 * Math.PI * i / count + 0.8 * (r.nextDouble() - 0.5);
            // Most run straight out from the pool; some slant across the terraces.
            double slant = r.nextInt(3) == 0 ? (r.nextBoolean() ? 1 : -1) * (0.45 + 0.35 * r.nextDouble()) : 0.12 * (r.nextDouble() - 0.5);
            double sx = fx + (pool + 4) * Math.cos(a), sz = fz + (pool + 4) * Math.sin(a), dx = Math.cos(a + slant), dz = Math.sin(a + slant), length = 4;
            while (length < 2 * WIDE && outside(sx + dx * length, sz + dz * length) < 0) length++;
            stairs[i] = new double[]{sx, sz, dx, dz, length, 1.6 + r.nextInt(2)};
        }
    }

    // Plan ---------------------------------------------------------------------------------------

    /** Blocks outward of the colonnade's face; negative inside the court. */
    private double outside(double px, double pz) {
        double dx = px - x, dz = pz - z, c = Math.cos(turn), s = Math.sin(turn);
        double u = (dx * c + dz * s) / stretch, w = -dx * s + dz * c, d = Math.hypot(u, w), a = Math.atan2(w, u);
        return d - radius * (1 + 0.06 * Math.sin(2 * a + wave2) + 0.035 * Math.sin(3 * a + wave3));
    }

    /** The stair a column lies on and how high its walk is there above the floor, or -1. */
    private double onStair(double px, double pz) {
        double best = -1;
        for (double[] s : stairs) {
            double rx = px - s[0], rz = pz - s[1], along = rx * s[2] + rz * s[3], aside = Math.abs(-rx * s[3] + rz * s[2]);
            if (aside > s[5] || along < 0) continue;
            // Even steps from the floor, reaching the rim some way behind the columns.
            double run = Math.max(s[4] + THICK + 3, depth / 0.75), height = Math.min(depth, along * depth / run);
            if (along <= run + 2) best = Math.max(best, height);
        }
        return best;
    }

    private int terrace(double px, double pz) {
        double q = Math.hypot(px - fx, pz - fz) + 1.3 * noise.at(px, pz, 19, 301);
        if (q < floorRadius) return 0;
        for (int i = 0; ; i++) if (q < reach[i]) return rise[i];
    }

    /** Height above the floor of the slope of rubble where the wall has fallen, 0 elsewhere. */
    private double slide(double px, double pz, double out) {
        double a = Math.atan2(pz - z, px - x), most = 0;
        for (double[] f : falls) {
            double off = Math.abs(Math.atan2(Math.sin(a - f[0]), Math.cos(a - f[0]))) / f[1];
            if (off >= 1) continue;
            double back = -out, top = depth * f[2] * (1 - off * off);
            most = Math.max(most, top - back * 0.7 + 2.2 * noise.at(px, pz, 6, 302));
        }
        return most;
    }

    /** The ground once dug, at a column whose natural height is given. */
    double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, out = outside(cx, cz);
        double way = onStair(cx, cz);
        if (out >= THICK) {
            if (way >= 0 && way < depth) return base - depth + Math.floor(way);
            double far = Math.hypot(px - x, pz - z), from = radius * Math.max(1, stretch) * 1.1 + 6, to = WIDE;
            if (far >= to) return natural;
            double t = Math.clamp((far - from) / (to - from), 0, 1);
            t = t * t * (3 - 2 * t);
            return base * (1 - t) + natural * t;
        }
        if (way >= 0) return base - depth + Math.floor(way);
        // Under the columns the ground is that of the court just inside them; what stands above it is built.
        double inx = cx, inz = cz;
        if (out > -0.5) {
            double d = Math.max(1, Math.hypot(cx - x, cz - z));
            inx = cx - (cx - x) / d * (out + 0.5); inz = cz - (cz - z) / d * (out + 0.5);
        }
        double h = Math.max(terrace(inx, inz), slide(inx, inz, Math.min(0, outside(inx, inz))));
        if (inBasin(cx, cz)) h = focus == Focus.GREAT_TREE ? 0 : -3;
        return base - depth + Math.round(h);
    }

    private boolean inBasin(double px, double pz) { return focus != Focus.GREAT_TREE && Math.hypot(px - fx, pz - fz) < pool; }

    /** What the ground is made of, or null where the region's own soil stays. */
    BlockState cover(int px, int pz, BlockState natural) {
        double cx = px + 0.5, cz = pz + 0.5, out = outside(cx, cz), q = Math.hypot(cx - fx, cz - fz);
        double mix = 0.55 * noise.even(px, pz, 5, 303) + 0.45 * noise.hash(px, pz, 304);
        if (onStair(cx, cz) >= 0) return paving(mix);
        if (out > THICK + 4) return null;
        if (out > -1) return mix < 0.55 - (out > THICK ? 0.25 : 0) ? paving(noise.hash(px, pz, 305)) : null;
        if (slide(cx, cz, out) > terrace(cx, cz)) return mix < 0.3 ? stone.rubble() : mix < 0.45 ? stone.worn() : mix < 0.55 ? GRAVEL : null;
        if (inBasin(cx, cz)) return focus == Focus.POOL ? (mix < 0.5 ? GRAVEL : SHADE) : paving(mix);
        // Walks: round the basin, one ring farther out, and from the basin to each stair.
        double wear = 0.45 * noise.even(px, pz, 11, 306) + 0.55 * noise.hash(px, pz, 307);
        boolean walk = q < pool + 3.5 || Math.abs(q - floorRadius + 2) < 1;
        for (double[] s : stairs) {
            double ax = s[0] - fx, az = s[1] - fz, t = Math.clamp(((cx - fx) * ax + (cz - fz) * az) / Math.max(1e-6, ax * ax + az * az), 0, 1);
            walk |= Math.hypot(cx - fx - t * ax, cz - fz - t * az) < 1.6;
        }
        if (walk && wear < 0.72) return paving(mix);
        // Dressed stone along the lip of each terrace.
        int here = terrace(cx, cz);
        if (here > 0 && (terrace(cx + 1, cz) < here || terrace(cx - 1, cz) < here || terrace(cx, cz + 1) < here || terrace(cx, cz - 1) < here))
            return wear < 0.6 ? stone.trim() : stone.worn();
        return decay.moss() > 0.45 && noise.even(px, pz, 9, 308) < decay.moss() - 0.3 ? MOSS : null;
    }

    private BlockState paving(double mix) { return mix < 0.35 ? stone.wall()[0] : mix < 0.55 ? stone.worn() : mix < 0.8 ? stone.rubble() : GRAVEL; }

    /** The share of the region's own trees that stand here: none within the court, where only the court's small ones grow. */
    double trees(int px, int pz) {
        double out = outside(px + 0.5, pz + 0.5);
        return out < CLEARING ? 0 : Math.min(1, (out - CLEARING) / 24);
    }

    /** Where it is widest and where its pool lies, for those who picture it. */
    String plan() { return "radius " + (int) radius + " pool " + (int) Math.floor(fx) + " " + (int) Math.floor(fz) + " floor " + (int) floorRadius; }

    boolean covers(int px, int pz) { return outside(px + 0.5, pz + 0.5) < THICK + 2 || onStair(px + 0.5, pz + 0.5) >= 0; }

    // Building -----------------------------------------------------------------------------------

    private final class Pile {
        final Long2ObjectOpenHashMap<BlockState> at = new Long2ObjectOpenHashMap<>();
        /** Heights are kept from the rim: a packed position ends at 2,047, below much of the Rockies. */
        void put(int x, int y, int z, BlockState state) { at.put(BlockPos.asLong(x, y - base, z), state); }
        BlockState get(int x, int y, int z) { return at.get(BlockPos.asLong(x, y - base, z)); }
    }

    Map<Long, List<GateHall.Block>> blocks() {
        Map<Long, List<GateHall.Block>> known = cubes;
        if (known != null) return known;
        synchronized (this) { return cubes != null ? cubes : (cubes = build()); }
    }

    private Map<Long, List<GateHall.Block>> build() {
        RandomSource r = RandomSource.create(seed ^ 0x434F5552L);
        Pile pile = new Pile();
        risers(pile, r);
        colonnade(pile, r);
        stairSlabs(pile);
        basin(pile, r);
        gardens(pile, r);
        creepers(pile, r);

        Map<Long, List<GateHall.Block>> made = new HashMap<>();
        Long2IntOpenHashMap top = new Long2IntOpenHashMap();
        top.defaultReturnValue(Built.NOTHING);
        int high = base;
        for (var e : pile.at.long2ObjectEntrySet()) {
            BlockPos p = BlockPos.of(e.getLongKey()).above(base);
            BlockState state = e.getValue();
            made.computeIfAbsent(BlockPos.asLong(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4), k -> new ArrayList<>()).add(new GateHall.Block(p.getX(), p.getY(), p.getZ(), state));
            high = Math.max(high, p.getY());
            if (state.propagatesSkylightDown() && state.getLightDampening() == 0) continue;
            long col = BlockPos.asLong(p.getX(), 0, p.getZ());
            if (p.getY() > top.get(col)) top.put(col, p.getY());
        }
        roofs = top;
        highest = high;
        return made;
    }

    private BlockState masonry(RandomSource r) {
        int n = r.nextInt(12);
        return n < 2 ? stone.worn() : n == 2 ? stone.rubble() : stone.wall()[n % stone.wall().length];
    }

    private int dug(int px, int pz) { return (int) ground(px, pz, base); }

    /**
     * Every face the digging leaves is walled: the terraces with close-set half columns and here and there a low dark door
     * to a cell behind, the flanks of the stairs and of the cuttings they climb out by, and the fallen slopes as heaped stone.
     */
    private void risers(Pile pile, RandomSource r) {
        int n = WIDE - 2;
        int flute = 2 + r.nextInt(2), cellEvery = 9 + r.nextInt(9);
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            int px = x + dx, pz = z + dz;
            double out = outside(px + 0.5, pz + 0.5);
            boolean stair = onStair(px + 0.5, pz + 0.5) >= 0;
            int top = dug(px, pz), low = Math.min(Math.min(dug(px + 1, pz), dug(px - 1, pz)), Math.min(dug(px, pz + 1), dug(px, pz - 1)));
            if (top - low < 2 || out > THICK + 16 && !stair && top >= base && !besideStair(px, pz)) continue;
            double a = Math.atan2(pz + 0.5 - fz, px + 0.5 - fx), arc = a * Math.hypot(px + 0.5 - fx, pz + 0.5 - fz);
            boolean rib = Math.floorMod((int) Math.floor(arc), flute + 1) == 0;
            boolean fallen = !stair && out <= 0 && slide(px + 0.5, pz + 0.5, out) > terrace(px + 0.5, pz + 0.5);
            if (fallen) {
                for (int y = low + 1; y <= top; y++) pile.put(px, y, pz, noise.hash(px * 7 + y, pz, 318) < 0.35 ? GRAVEL : noise.hash(px, pz * 7 + y, 319) < 0.5 ? stone.rubble() : stone.worn());
                continue;
            }
            boolean cell = !stair && out < -2 && Math.floorMod((int) Math.floor(arc), cellEvery) == 1 && noise.hash(px, pz, 309) < 0.8 && top - low >= 3;
            for (int y = low + 1; y < top; y++) pile.put(px, y, pz, cell && y <= low + 2 ? AIR : rib ? stone.trim() : masonry(r));
            // The course that shows from above, and a broken stretch of parapet along the lip.
            if (!stair) {
                pile.put(px, top, pz, noise.hash(px, pz, 320) < 0.6 ? stone.trim() : stone.worn());
                if (!rib && out < -1 && noise.even(px, pz, 8, 310) > 0.8) pile.put(px, top + 1, pz, stone.worn());
            }
        }
    }

    private boolean besideStair(int px, int pz) {
        return onStair(px + 1.5, pz + 0.5) >= 0 || onStair(px - 0.5, pz + 0.5) >= 0 || onStair(px + 0.5, pz + 1.5) >= 0 || onStair(px + 0.5, pz - 0.5) >= 0;
    }

    /** The storeys of fluted columns that hold back the earth, with dark galleries between and cornices over them. */
    private void colonnade(Pile pile, RandomSource r) {
        int n = (int) (radius * Math.max(1.1, stretch * 1.1)) + THICK + 2;
        double mean = 2 * Math.PI * radius;
        int bays = (int) Math.round(mean * Math.sqrt((1 + stretch * stretch) / 2) / bay);
        int floor = base - depth, crown = 1 + r.nextInt(3);
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            int px = x + dx, pz = z + dz;
            double out = outside(px + 0.5, pz + 0.5);
            if (out < -1 || out >= THICK) continue;
            double way = onStair(px + 0.5, pz + 0.5);
            double a = Math.atan2(dz + 0.5, dx + 0.5), at = (a / (2 * Math.PI) + 0.5) * bays;
            int which = Math.floorMod((int) Math.floor(at), bays);
            double aside = Math.abs(at - Math.floor(at) - 0.5) * (2 * Math.PI * (radius + out) / bays);
            // How much of it still stands: each column broken at its own height, and nothing where the wall has fallen.
            double stands = depth;
            RandomSource own = RandomSource.create(seed + which * 7919L);
            if (own.nextInt(6) == 0) stands = depth * (0.35 + 0.6 * own.nextDouble());
            for (double[] f : falls) {
                double off = Math.abs(Math.atan2(Math.sin(a - f[0]), Math.cos(a - f[0]))) / f[1];
                if (off < 1.25) stands = Math.min(stands, depth * (f[2] * 0.7 + Math.max(0, off - 0.6) * 0.9) + 3 * noise.at(px, pz, 4, 311));
            }
            int from = dug(px, pz) + 1;
            // Flutes: the face of each column steps in and out, block by block, and its sides are rounded off.
            boolean shaft = aside <= column / 2 + 0.3;
            double face = (int) Math.floor(aside * 1.4) % 2 == 0 ? 0 : 0.9;
            if (shaft && aside > column / 2 - 0.7) face += 0.7;
            for (int y = from; y <= base + crown; y++) {
                int k = y - floor, under = Math.floorMod(depth - k, storey);
                boolean cornice = under < 2 && k < depth;
                if (k > stands + (out >= 4 ? 2 : 0)) continue;
                // The stair goes out through the columns under a lintel.
                if (way >= 0 && y - floor < way + 6) { pile.put(px, y, pz, AIR); continue; }
                if (k > depth) {
                    if (out > 0 && out < 1.2 && shaft && k <= depth + crown) pile.put(px, y, pz, k == depth + crown ? stone.trim() : masonry(r));
                    continue;
                }
                if (k == depth && out >= 1) pile.put(px, y, pz, noise.hash(px, pz, 321) < 0.45 ? paving(noise.hash(px, pz, 322)) : noise.even(px, pz, 5, 323) < 0.5 ? MOSS : Blocks.COARSE_DIRT.defaultBlockState());
                else if (out >= 4.2) pile.put(px, y, pz, out < 5.2 ? noise.hash(px * 31 + y, pz, 312) < 0.5 ? SHADE : stone.worn() : masonry(r));
                else if (cornice) pile.put(px, y, pz, under == 0 ? stone.trim() : out < 0 ? AIR : noise.hash(px, pz, 313) < 0.06 ? GILT : DARK);
                else if (out < 0) { if (shaft && (under == 2 || under == storey - 1) && face < 0.5) pile.put(px, y, pz, stone.trim()); }
                else if (shaft && out >= face) pile.put(px, y, pz, under == 2 || under == storey - 1 ? stone.trim() : masonry(r));
                else pile.put(px, y, pz, AIR);
            }
        }
    }

    /** Half steps on the stairs, so they are walked without jumping. */
    private void stairSlabs(Pile pile) {
        BlockState slab = slabOf(stone.wall()[0]);
        for (int dz = -WIDE; dz <= WIDE; dz++) for (int dx = -WIDE; dx <= WIDE; dx++) {
            double way = onStair(x + dx + 0.5, z + dz + 0.5);
            if (way < 0 || way >= depth) continue;
            int y = base - depth + (int) Math.floor(way);
            if (way - Math.floor(way) >= 0.5) pile.put(x + dx, y + 1, z + dz, slab);
            // Cleared of anything built over the walk.
            for (int k = way - Math.floor(way) >= 0.5 ? 2 : 1; k <= 4; k++) pile.put(x + dx, y + k, z + dz, AIR);
        }
    }

    private static BlockState slabOf(BlockState full) {
        var block = full.getBlock();
        var slab = block == Blocks.STONE_BRICKS ? Blocks.STONE_BRICK_SLAB : block == Blocks.SMOOTH_SANDSTONE ? Blocks.SMOOTH_SANDSTONE_SLAB : block == Blocks.MUD_BRICKS ? Blocks.MUD_BRICK_SLAB
                : block == Blocks.TUFF_BRICKS ? Blocks.TUFF_BRICK_SLAB : block == Blocks.COBBLESTONE ? Blocks.COBBLESTONE_SLAB : block == Blocks.POLISHED_DIORITE ? Blocks.POLISHED_DIORITE_SLAB : Blocks.STONE_BRICK_SLAB;
        return slab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
    }

    /** The pool with its stepped lip, or the great tree, at the point the terraces curve about. */
    private void basin(Pile pile, RandomSource r) {
        int floor = base - depth, cx = (int) Math.floor(fx), cz = (int) Math.floor(fz);
        for (int dz = -pool - 4; dz <= pool + 4; dz++) for (int dx = -pool - 4; dx <= pool + 4; dx++) {
            int px = cx + dx, pz = cz + dz;
            double q = Math.hypot(px + 0.5 - fx, pz + 0.5 - fz);
            if (focus == Focus.POOL && q < pool) for (int y = floor - 2; y <= floor - 1; y++) pile.put(px, y, pz, WATER);
            if (focus != Focus.GREAT_TREE && q >= pool && q < pool + 1.4) {
                pile.put(px, floor, pz, stone.trim());
                if (noise.hash(px, pz, 314) < 0.75) pile.put(px, floor + 1, pz, noise.hash(px, pz, 315) < 0.6 ? stone.trim() : stone.worn());
            }
        }
        if (focus == Focus.GREAT_TREE) tree(pile, r, cx, floor + 1, cz, 9 + r.nextInt(5), 5.5 + 2.5 * r.nextDouble());
    }

    /** Small trees gone wild on the terraces and floor, in thickets, with open ground between. */
    private void gardens(Pile pile, RandomSource r) {
        int cell = 6, n = (int) (radius * 1.4 / cell) + 1;
        double much = Math.clamp(0.28 + 0.55 * decay.green() - 0.3 * decay.dust(), 0.16, 0.7);
        for (int j = -n; j <= n; j++) for (int i = -n; i <= n; i++) {
            int px = x + i * cell + r.nextInt(cell), pz = z + j * cell + r.nextInt(cell);
            double out = outside(px + 0.5, pz + 0.5), q = Math.hypot(px - fx, pz - fz);
            if (out > -4 || q < pool + 6 || noise.even(px, pz, 23, 316) > much || r.nextInt(4) == 0) continue;
            boolean taken = false;
            for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) taken |= onStair(px + dx + 0.5, pz + dz + 0.5) >= 0;
            if (taken || dug(px, pz) != dug(px + 1, pz) || dug(px, pz) != dug(px - 1, pz)) continue;
            BlockState soil = cover(px, pz, null);
            if (soil != null && soil != MOSS) continue;
            // Mostly small; now and then one that has had a century to itself.
            boolean old = r.nextInt(11) == 0;
            tree(pile, r, px, dug(px, pz) + 1, pz, old ? 4 + r.nextInt(2) : 2 + r.nextInt(2), old ? 2.8 + r.nextDouble() : 1.3 + 0.9 * r.nextDouble());
        }
    }

    private void tree(Pile pile, RandomSource r, int px, int y, int pz, int trunk, double crown) {
        var kinds = decay.dust() > 0.45 ? new net.minecraft.world.level.block.Block[][]{{Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES}, {Blocks.OAK_LOG, Blocks.ACACIA_LEAVES}}
                : decay.cold() > 0.4 ? new net.minecraft.world.level.block.Block[][]{{Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES}, {Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES}}
                : new net.minecraft.world.level.block.Block[][]{{Blocks.OAK_LOG, Blocks.OAK_LEAVES}, {Blocks.OAK_LOG, Blocks.AZALEA_LEAVES}, {Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES}};
        var kind = kinds[r.nextInt(kinds.length)];
        BlockState log = kind[0].defaultBlockState(), leaves = kind[1].defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        double squash = 0.65 + 0.35 * r.nextDouble(), cy = y + trunk;
        int n = (int) Math.ceil(crown);
        for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            if (dx * dx + dz * dz + dy * dy / (squash * squash) > crown * crown * (0.65 + 0.55 * r.nextDouble())) continue;
            int bx = px + dx, by = (int) cy + dy, bz = pz + dz;
            if (by > dug(bx, bz) && pile.get(bx, by, bz) == null) pile.put(bx, by, bz, leaves);
        }
        for (int k = 0; k < trunk; k++) pile.put(px, y + k, pz, log);
    }

    /** Creepers down the columns and terrace faces, as the climate allows. */
    private void creepers(Pile pile, RandomSource r) {
        double much = Math.clamp(0.1 + 0.7 * Math.max(decay.climbers(), decay.moss()) - 0.5 * decay.dust(), 0, 0.6);
        if (much <= 0) return;
        List<long[]> hung = new ArrayList<>();
        for (var e : pile.at.long2ObjectEntrySet()) {
            BlockState s = e.getValue();
            if (s.isAir() || !s.canOcclude()) continue;
            BlockPos p = BlockPos.of(e.getLongKey());
            for (Direction d : Direction.Plane.HORIZONTAL) hung.add(new long[]{p.getX() + d.getStepX(), p.getY(), p.getZ() + d.getStepZ(), d.getOpposite().ordinal()});
        }
        // In the same order every time, whatever order the map gives.
        hung.sort(java.util.Arrays::compare);
        for (long[] h : hung) {
            int px = (int) h[0], y = (int) h[1] + base, pz = (int) h[2];
            if (noise.hash(px * 13 + y, pz, 317) > 0.03 * much || outside(px + 0.5, pz + 0.5) > 1) continue;
            Direction face = Direction.values()[(int) h[3]];
            var side = VineBlock.getPropertyForFace(face);
            for (int k = 0, length = 2 + r.nextInt(9); k < length; k++) {
                BlockState there = pile.get(px, y - k, pz);
                if (y - k <= dug(px, pz) || there != null && !there.isAir()) break;
                pile.put(px, y - k, pz, Blocks.VINE.defaultBlockState().setValue(side, true));
            }
        }
    }

    // Into the world -----------------------------------------------------------------------------

    int roof(int px, int pz) { blocks(); return roofs.get(BlockPos.asLong(px, 0, pz)); }
    int top() { blocks(); return highest; }

    void place(LevelChunkSection section, int cx, int cy, int cz) {
        for (GateHall.Block b : blocks().getOrDefault(BlockPos.asLong(cx, cy, cz), List.of()))
            section.setBlockState(b.x() & 15, b.y() & 15, b.z() & 15, b.state(), false);
    }

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level, need = Math.max(1, v * v * v / 24);
        Map<Integer, int[]> full = new HashMap<>();
        Map<Integer, BlockState> seen = new HashMap<>();
        for (List<GateHall.Block> cube : blocks().values()) for (GateHall.Block b : cube) {
            int vx = Math.floorDiv(b.x() - x0, v), vy = Math.floorDiv(b.y() - y0, v), vz = Math.floorDiv(b.z() - z0, v);
            if (vx < 0 || vz < 0 || vy < 0 || vx > 15 || vz > 15 || vy >= height || b.state().isAir() || b.state().is(Blocks.VINE)) continue;
            int key = (vy * 16 + vz) * 16 + vx;
            full.computeIfAbsent(key, k -> new int[1])[0]++;
            seen.putIfAbsent(key, b.state());
        }
        full.forEach((key, n) -> { if (n[0] >= need) out.set(key & 15, key >> 8, key >> 4 & 15, seen.get(key)); });
    }
}
