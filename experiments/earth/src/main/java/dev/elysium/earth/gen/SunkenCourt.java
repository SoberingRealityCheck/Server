package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A sunken court of the kingdoms after the old world: a round garden some 180 blocks across and 80 deep, out of sight
 * until one stands at its rim. Everything in it shares one centre. A pool lies there, in a ring of paved walks; terraces
 * planted with small trees climb away from it in rings, their faces set with close pilasters and little dark doors; and
 * above the topmost stand two storeys of fluted columns, each as tall as a great tree, with deep galleries between them.
 * Straight stairs climb from the pool to doors in the columns, and on through the earth to the land above.
 *
 * <p>The seed draws the sizes, the number of stairs and how they are turned, what lies at the centre, whether part of the
 * wall has fallen, the stone (by climate) and every tree and vine. The terraces are part of the ground itself, so the
 * region's own soil and grass grow on them.
 */
final class SunkenCourt {
    /** Blocks from the middle that anything dug or built can reach, and how far from the wall the region's woods stay out. */
    static final int WIDE = 190, CLEARING = 24;
    /** How thick the colonnade is, its dark back wall included: the columns stand this far less one out from it. */
    private static final int THICK = 8, BACK = 6;
    private static final int CORNICE = 3, PLINTH = 2;
    /** The foot of a groove, where moss and weather gather. */
    private static final java.util.function.BiPredicate<Integer, Integer> SHADOWED = (up, of) -> up * 3 <= of;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(),
            MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), SHADE = Blocks.DEEPSLATE_TILES.defaultBlockState(), GILT = Blocks.GILDED_BLACKSTONE.defaultBlockState();

    enum Focus { POOL, GREAT_TREE, DRY_BASIN }

    final int x, z, base;
    private final long seed;
    private final Noise noise;
    private final Decay decay;
    private final GateHall.Stone stone;
    /** The colonnade's face, the edge of the floor, and the depth of each terrace. */
    private final double radius, floorRadius, tread;
    private final int terraces, riser, storey, attic;
    final int depth;
    final Focus focus;
    private final int pool;
    private final int column, gap, stairHalf;
    private final double[] stairs;
    private final int bays;
    /** Where the wall has fallen: direction and half width in radians; null where it all stands. */
    private final double[] fall;
    private volatile Map<Long, List<GateHall.Block>> cubes;
    /** The block entities of what is kept in the hidden rooms, by cube. */
    private Map<Long, List<CompoundTag>> kept;
    /** The doorways that lead somewhere, and what each leads to. */
    private final List<String> rooms = new ArrayList<>();
    private Long2IntOpenHashMap roofs;
    private int highest;

    SunkenCourt(int x, int z, int base, long seed, Noise noise, Decay decay) {
        this.x = x; this.z = z; this.base = base; this.seed = seed; this.noise = noise; this.decay = decay;
        RandomSource r = RandomSource.create(seed);
        GateHall.Stone[] of = GateHall.stones(decay);
        stone = of[r.nextInt(of.length)];
        radius = 82 + r.nextInt(17);
        floorRadius = 25 + r.nextInt(6);
        terraces = 7 + r.nextInt(3);
        riser = terraces > 8 ? 3 + r.nextInt(2) : 4;
        tread = (radius - floorRadius) / terraces;
        storey = 17 + r.nextInt(5);
        attic = 6 + r.nextInt(3);
        depth = terraces * riser + PLINTH + 2 * storey + CORNICE + attic;
        int roll = r.nextInt(20);
        focus = roll < 14 ? Focus.POOL : roll < 17 ? Focus.GREAT_TREE : Focus.DRY_BASIN;
        pool = 8 + r.nextInt(4);
        column = r.nextInt(5) == 0 ? 9 : 7;
        gap = 4 + r.nextInt(2);
        stairHalf = 2 + r.nextInt(2) * r.nextInt(2);
        int ways = r.nextInt(5) == 0 ? 2 : 4;
        // Along the grid or across its corners, where steps come out straight.
        double first = r.nextInt(8) * Math.PI / 4;
        stairs = new double[ways];
        for (int i = 0; i < ways; i++) stairs[i] = first + 2 * Math.PI * i / ways;
        // A whole number of bays between one stair and the next, so that each arrives in the middle of a gallery.
        bays = ways * (int) Math.max(1, Math.round(2 * Math.PI * radius / (column + gap) / ways));
        fall = r.nextInt(3) == 0 ? new double[]{first + Math.PI / ways + 2 * Math.PI / ways * r.nextInt(ways), 0.16 + 0.16 * r.nextDouble()} : null;
    }

    // Plan ---------------------------------------------------------------------------------------

    private double far(double px, double pz) { return Math.hypot(px - x - 0.5, pz - z - 0.5); }

    /** Blocks outward of the colonnade's face; negative inside the court. */
    private double outside(double px, double pz) { return far(px, pz) - radius; }

    /** Which stair a column lies along: blocks out from the middle, and aside from its line. Null off all of them. */
    private double[] along(double px, double pz) {
        double dx = px - x - 0.5, dz = pz - z - 0.5;
        for (double a : stairs) {
            double out = dx * Math.cos(a) + dz * Math.sin(a), aside = -dx * Math.sin(a) + dz * Math.cos(a);
            if (out > 0 && Math.abs(aside) <= stairHalf + 1.5) return new double[]{out, Math.abs(aside)};
        }
        return null;
    }

    /** How high above the floor a stair walks, so far out from the middle: from the floor to the top terrace, on through
     *  a level passage behind the columns, and then up through the earth to the rim. */
    private double walk(double out) {
        double top = terraces * riser;
        if (out < radius + THICK + 2) return Math.clamp((out - floorRadius + tread / 2) / tread, 0, terraces) * riser;
        return Math.min(depth, top + (out - radius - THICK - 2) * 0.8);
    }

    private double reachOfStairs() { return radius + THICK + 2 + (depth - terraces * riser) / 0.8 + 3; }

    /** The stair a column lies on and how high its walk is there, or -1. Only within the court. */
    private double onStair(double px, double pz) {
        double[] way = along(px, pz);
        if (way == null || way[1] > stairHalf || way[0] < floorRadius - tread / 2 || way[0] >= radius + THICK) return -1;
        return walk(way[0]);
    }

    private int terrace(double d) {
        if (d < floorRadius) return 0;
        return Math.min(terraces, 1 + (int) ((d - floorRadius) / tread)) * riser;
    }

    /** Height above the floor of the slope of rubble where the wall has fallen, 0 elsewhere. */
    private double slide(double px, double pz) {
        if (fall == null) return 0;
        double a = Math.atan2(pz - z - 0.5, px - x - 0.5), off = Math.abs(Math.atan2(Math.sin(a - fall[0]), Math.cos(a - fall[0]))) / fall[1];
        double back = radius + THICK - far(px, pz);
        if (off >= 1 || back < 0) return 0;
        return Math.max(0, depth * (1 - 0.45 * off * off) - back * 1.25 + 3 * noise.at(px, pz, 7, 302));
    }

    private boolean inBasin(double px, double pz) { return focus != Focus.GREAT_TREE && far(px, pz) < pool; }

    /** The ground once dug, at a column whose natural height is given. */
    double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5, d = far(cx, cz);
        double way = onStair(cx, cz);
        double slide = slide(cx, cz);
        if (d >= radius + THICK) {
            double from = radius + THICK + 8, to = radius + THICK + 48;
            if (d >= to) return natural;
            double t = Math.clamp((d - from) / (to - from), 0, 1);
            t = t * t * (3 - 2 * t);
            return Math.round(base * (1 - t) + natural * t);
        }
        if (way >= 0) return base - depth + Math.floor(way);
        double h = Math.max(terrace(Math.min(d, radius - 0.5)), slide);
        if (inBasin(cx, cz)) h = -4;
        return base - depth + Math.round(Math.min(h, depth));
    }

    /** What the ground is made of, or null where the region's own soil stays. */
    BlockState cover(int px, int pz, BlockState natural) {
        double cx = px + 0.5, cz = pz + 0.5, d = far(cx, cz), out = d - radius;
        double mix = 0.55 * noise.even(px, pz, 5, 303) + 0.45 * noise.hash(px, pz, 304);
        if (onStair(cx, cz) >= 0) return paving(mix);
        if (out > THICK + 5) return null;
        if (out > -1) return mix < 0.35 ? paving(noise.hash(px, pz, 305)) : null;
        if (slide(cx, cz) > terrace(d)) return mix < 0.3 ? stone.rubble() : mix < 0.45 ? stone.worn() : mix < 0.55 ? GRAVEL : null;
        if (inBasin(cx, cz)) return focus == Focus.POOL ? (mix < 0.5 ? GRAVEL : SHADE) : paving(mix);
        if (d < floorRadius) {
            // Walks: an apron round the basin, a ring farther out, and from the basin to the foot of each stair.
            double ring = (pool + floorRadius) / 2 + 1;
            boolean walk = d < pool + 3.5 || Math.abs(d - ring) < 1.6;
            double[] way = along(cx, cz);
            walk |= way != null && way[1] < 2.2;
            if (walk && noise.hash(px, pz, 307) < 0.92) return paving(mix);
        }
        return decay.moss() > 0.45 && noise.even(px, pz, 9, 308) < decay.moss() - 0.3 ? MOSS : null;
    }

    private BlockState paving(double mix) { return mix < 0.35 ? stone.wall()[0] : mix < 0.55 ? stone.worn() : mix < 0.8 ? stone.rubble() : GRAVEL; }

    /** Offerings that sank into the silt of the basin; none where the great tree stands. */
    List<Buried> buried() {
        if (focus == Focus.GREAT_TREE) return List.of();
        RandomSource r = RandomSource.create(seed ^ 0x46494E44L);
        List<Buried> all = new ArrayList<>();
        double turn = r.nextDouble() * 2 * Math.PI;
        int count = 2 + r.nextInt(3);
        for (int i = 0; i < count; i++) {
            double a = turn + (i + 0.6 * r.nextDouble()) * 2 * Math.PI / count, d = 1.5 + (pool - 3.5) * Math.sqrt(r.nextDouble());
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a));
            all.add(new Buried(px, dug(px, pz), pz, "offering"));
        }
        return all;
    }

    /** The share of the region's own trees that stand here: none within the court, where only the court's own grow. */
    double trees(int px, int pz) {
        double out = outside(px + 0.5, pz + 0.5) - THICK;
        return out < CLEARING ? 0 : Math.min(1, (out - CLEARING) / 24);
    }

    /** Where it is wide and deep, for those who picture it. */
    String plan() {
        return "radius " + (int) radius + " floor " + (int) floorRadius + " terraces " + terraces + "x" + riser + " tread " + String.format("%.1f", tread)
                + " stone " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(stone.wall()[0].getBlock()).getPath() + " stairs " + stairs.length + " from " + (int) Math.toDegrees(stairs[0]) + (fall != null ? " fallen" : "");
    }

    boolean covers(int px, int pz) { return outside(px + 0.5, pz + 0.5) < THICK + 2; }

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
        climbs(pile, r);
        crown(pile, r);
        basin(pile, r);
        gardens(pile, r);
        creepers(pile, r);
        // Drawn apart, so that the rooms do not reshuffle the rest of the court.
        Map<Long, List<CompoundTag>> tags = new HashMap<>();
        chambers(pile, RandomSource.create(seed ^ 0x524F4F4DL), tags);
        kept = tags;
        System.out.println("[courts] " + x + " " + z + " rooms " + rooms);
        mend(pile);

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

    /** Joins or clears loose stones. Lamps, plants and anything else not a full block is left as it is. */
    private void mend(Pile pile) {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long key : pile.at.keySet()) {
            int[] p = {BlockPos.getX(key), BlockPos.getY(key) + base, BlockPos.getZ(key)};
            for (int i = 0; i < 3; i++) { low[i] = Math.min(low[i], p[i]); high[i] = Math.max(high[i], p[i]); }
        }
        BlockState air = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        Mend.all(low[0], low[1], low[2], high[0], high[1], high[2], 3, 3, s -> !s.isSolidRender(), (px, py, pz) -> {
            BlockState state = pile.get(px, py, pz);
            return state != null ? state : py <= dug(px, pz) ? null : air;
        }, pile::put);
    }

    private BlockState masonry(RandomSource r) {
        int n = r.nextInt(12);
        return n < 2 ? stone.worn() : n == 2 ? stone.rubble() : stone.wall()[n % stone.wall().length];
    }

    /** Streaks that run down a face: chosen by where the column of blocks stands, not by its height. */
    private BlockState streak(int px, int y, int pz, BlockState clean) {
        double h = noise.hash(px, pz, 330);
        if (h < 0.14) return noise.hash(px * 31 + y / 5, pz, 331) < 0.6 ? stone.worn() : clean;
        return noise.hash(px * 17 + y, pz, 332) < 0.06 ? stone.rubble() : clean;
    }

    private int dug(int px, int pz) { return (int) ground(px, pz, base); }

    /**
     * The faces of the terraces. A lip of dressed stone runs unbroken along each, pilasters stand out from the face at
     * every other block, and every so often three little doors open side by side.
     */
    private void risers(Pile pile, RandomSource r) {
        int n = (int) radius + THICK;
        int every = 3 + r.nextInt(3);
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            int px = x + dx, pz = z + dz;
            double d = far(px + 0.5, pz + 0.5);
            if (d > radius + 0.5 || onStair(px + 0.5, pz + 0.5) >= 0) continue;
            int top = dug(px, pz), low = Math.min(Math.min(dug(px + 1, pz), dug(px - 1, pz)), Math.min(dug(px, pz + 1), dug(px, pz - 1)));
            if (slide(px + 0.5, pz + 0.5) > terrace(d)) {
                for (int y = low + 1; y <= top; y++) pile.put(px, y, pz, noise.hash(px * 7 + y, pz, 318) < 0.3 ? GRAVEL : noise.hash(px, pz * 7 + y, 319) < 0.5 ? stone.rubble() : stone.worn());
                continue;
            }
            if (top - low < 2) continue;
            double a = Math.atan2(pz - z, px - x), arc = a * d;
            int slot = Math.floorMod((int) Math.floor(arc / 3.0), every * 3);
            // Three doors, then a long blank stretch.
            boolean door = slot < 3 && Math.floorMod((int) Math.floor(arc), 3) == 1;
            for (int y = low + 1; y < top; y++) pile.put(px, y, pz, streak(px, y, pz, stone.wall()[0]));
            pile.put(px, top, pz, noise.hash(px, pz, 320) < 0.75 ? stone.trim() : stone.worn());
            // The face looks towards the middle: the door goes away from it, the pilaster stands out into it.
            int sx = (int) Math.round(Math.cos(a)), sz = (int) Math.round(Math.sin(a));
            if (!door && top - low >= 3 && Math.floorMod((int) Math.floor(a * (floorRadius + Math.floor((d - floorRadius) / tread + 0.5) * tread) / 2), 2) == 0) {
                // A groove every other stretch, under the lip: what stands between reads as a pilaster.
                for (int y = low + 1; y < top; y++) {
                    pile.put(px, y, pz, AIR);
                    pile.put(px + sx, y, pz + sz, SHADOWED.test(y - low, top - low) ? stone.worn() : masonry(r));
                }
            }
            if (door && top - low >= 4) {
                // A cross-shaped opening: a tall slot with an arm to each side.
                for (int y = low + 1; y < Math.min(top, low + 4); y++) for (int w = -1; w <= 1; w++) {
                    if (w != 0 && y != low + 2) continue;
                    int bx = px - sz * w, bz = pz + sx * w;
                    for (int in = 0; in <= 1; in++) pile.put(bx + sx * in, y, bz + sz * in, AIR);
                    pile.put(bx + sx * 2, y, bz + sz * 2, SHADE);
                }
            }
        }
    }

    /**
     * Two storeys of fluted columns on a plinth, a heavy cornice between them and a ribbed attic above, up to the level of
     * the land. Behind them the galleries run back into the dark.
     */
    private void colonnade(Pile pile, RandomSource r) {
        int n = (int) radius + THICK + 2;
        int sill = base - depth + terraces * riser;
        int lower = PLINTH + storey, upper = lower + CORNICE + storey, crown = upper + attic;
        double pitch = 2 * Math.PI / bays;
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            int px = x + dx, pz = z + dz;
            double d = far(px + 0.5, pz + 0.5), out = d - radius;
            if (out < -2.5 || out >= THICK) continue;
            double a = Math.atan2(pz - z, px - x);
            // Blocks to the side of the middle of the nearest gallery, measured on the face.
            double turn = (a - stairs[0]) / pitch, aside = Math.abs(turn - Math.round(turn)) * pitch * radius;
            double galleries = 2 * Math.PI * radius / bays - column;
            boolean shaft = aside > galleries / 2;
            // Blocks to the side of the middle of the column.
            double mid = Math.abs(aside - (galleries + column) / 2);
            // Flutes: the face steps in and out across a column, and its corners are cut back.
            int flute = (int) Math.floor(mid + 0.5);
            double face = flute % 2 == 0 ? 0 : 1;
            if (mid > column / 2.0 - 0.6) face += 1;
            double[] way = along(px + 0.5, pz + 0.5);
            boolean passage = way != null && way[1] <= stairHalf;
            double broken = 1e9;
            if (fall != null) {
                double off = Math.abs(Math.atan2(Math.sin(a - fall[0]), Math.cos(a - fall[0]))) / fall[1];
                if (off < 1.3) broken = slide(px + 0.5, pz + 0.5) + base - depth - sill + crown * Math.max(0, off - 0.55) * 1.4 + 4 * noise.at(px, pz, 4, 311);
            }
            int from = dug(px, pz) + 1;
            for (int y = from; y <= base; y++) {
                int k = y - sill;
                if (k > broken) continue;
                if (passage && k <= 7) { pile.put(px, y, pz, AIR); continue; }
                BlockState state = null;
                if (k >= crown) {
                    // The top course, flush with the land.
                    // Solid all the way back: there is nothing under it but the galleries.
                    if (out >= -1) state = out < 1 ? stone.trim() : noise.even(px, pz, 4, 323) < decay.moss() ? MOSS : noise.hash(px, pz, 321) < 0.3 || decay.dust() > 0.45 ? paving(noise.hash(px, pz, 322)) : Blocks.GRASS_BLOCK.defaultBlockState();
                } else if (k > upper) {
                    // The attic: short flat ribs, two blocks wide.
                    double rib = Math.floorMod((int) Math.floor(a * radius), 4) < 2 ? 0 : 1;
                    if (out >= rib) state = streak(px, y, pz, out < 2 ? stone.wall()[0] : masonry(r));
                    else if (k == upper + 1 && out >= -1) state = stone.trim();
                } else if (k > lower && k <= lower + CORNICE || k <= PLINTH) {
                    // Cornice and plinth stand out furthest before the columns.
                    double proud = k <= PLINTH ? -1 : shaft && mid < column / 2.0 ? -2 : -1;
                    if (out >= proud) state = k == lower + CORNICE || k == PLINTH ? (noise.hash(px, pz, 313) < 0.6 * decay.moss() ? MOSS : stone.trim())
                            : k == lower + 1 && noise.hash(px, pz, 314) < 0.03 ? GILT : streak(px, y, pz, stone.wall()[0]);
                    else state = AIR;
                } else {
                    boolean head = k > lower - 2 && k <= lower || k > upper - 2 && k <= upper;
                    boolean foot = k > lower + CORNICE && k <= lower + CORNICE + 2 || k > PLINTH && k <= PLINTH + 2;
                    if (out >= BACK) state = out < BACK + 1 ? SHADE : masonry(r);
                    else if (shaft && mid < column / 2.0 + 0.2) {
                        if (head || foot) { if (out >= -0.6) state = stone.trim(); else state = AIR; }
                        // Face and groove are of different stone, so the flutes read from far off.
                        else state = out >= face ? streak(px, y, pz, flute % 2 == 0 || out > face + 1 ? stone.wall()[0] : stone.carved() == stone.trim() ? stone.worn() : stone.rubble()) : AIR;
                    } else state = AIR;
                }
                if (state != null) pile.put(px, y, pz, state);
            }
        }
    }

    /** The stairs: half steps between low curbs, and beyond the columns a passage cut up through the earth. */
    private void climbs(Pile pile, RandomSource r) {
        int floor = base - depth;
        BlockState slab = slabOf(stone.wall()[0]);
        int n = (int) reachOfStairs();
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            int px = x + dx, pz = z + dz;
            double[] way = along(px + 0.5, pz + 0.5);
            if (way == null || way[0] < floorRadius - tread / 2 || way[0] > reachOfStairs()) continue;
            double h = walk(way[0]);
            int y = floor + (int) Math.floor(h);
            boolean step = way[1] <= stairHalf, inside = way[0] < radius + THICK;
            if (step) {
                pile.put(px, y, pz, paving(0.2 + 0.5 * noise.hash(px, pz, 340)));
                for (int below = y - 1; below > y - 3; below--) pile.put(px, below, pz, masonry(r));
                if (h - Math.floor(h) >= 0.5 && h < depth) pile.put(px, y + 1, pz, slab);
                if (h < depth) for (int k = h - Math.floor(h) >= 0.5 ? 2 : 1; k <= 6; k++) if (!inside || way[0] >= radius - 2) pile.put(px, y + k, pz, AIR);
            } else if (inside && way[0] < radius - 2.5) {
                // Curbs, filled down to the terrace they pass over.
                for (int k = dug(px, pz) + 1; k <= y + 1; k++) pile.put(px, k, pz, streak(px, k, pz, stone.wall()[0]));
                pile.put(px, y + 2, pz, stone.trim());
            }
            if (!step) continue;
            // Flanks, where a flight runs above the terraces or below them.
            for (int[] side : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int bx = px + side[0], bz = pz + side[1];
                double[] other = along(bx + 0.5, bz + 0.5);
                if (inside && (other == null || other[1] > stairHalf)) for (int k = y + 1; k <= dug(bx, bz); k++) pile.put(bx, k, bz, streak(bx, k, bz, stone.wall()[0]));
            }
        }
    }

    private static BlockState slabOf(BlockState full) {
        var block = full.getBlock();
        var slab = block == Blocks.STONE_BRICKS ? Blocks.STONE_BRICK_SLAB : block == Blocks.SMOOTH_SANDSTONE ? Blocks.SMOOTH_SANDSTONE_SLAB : block == Blocks.MUD_BRICKS ? Blocks.MUD_BRICK_SLAB
                : block == Blocks.TUFF_BRICKS ? Blocks.TUFF_BRICK_SLAB : block == Blocks.COBBLESTONE ? Blocks.COBBLESTONE_SLAB : block == Blocks.POLISHED_DIORITE ? Blocks.POLISHED_DIORITE_SLAB : Blocks.STONE_BRICK_SLAB;
        return slab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
    }

    /** The pool in its stepped lip, or the great tree. */
    private void basin(Pile pile, RandomSource r) {
        int floor = base - depth;
        for (int dz = -pool - 4; dz <= pool + 4; dz++) for (int dx = -pool - 4; dx <= pool + 4; dx++) {
            int px = x + dx, pz = z + dz;
            double q = far(px + 0.5, pz + 0.5);
            if (focus == Focus.GREAT_TREE) continue;
            if (focus == Focus.POOL && q < pool) for (int y = floor - 3; y <= floor - 1; y++) pile.put(px, y, pz, WATER);
            // Two courses: an inner ledge level with the walk, and a raised outer lip.
            if (q >= pool && q < pool + 1) pile.put(px, floor, pz, stone.trim());
            if (q >= pool + 1 && q < pool + 2.3) {
                pile.put(px, floor, pz, stone.wall()[0]);
                pile.put(px, floor + 1, pz, noise.hash(px, pz, 315) < 0.2 ? MOSS : stone.trim());
            }
        }
        if (focus == Focus.GREAT_TREE) tree(pile, r, x, floor + 1, z, 14 + r.nextInt(5), 9 + 3 * r.nextDouble(), Blocks.OAK_LOG, Blocks.OAK_LEAVES);
    }

    /** Small round trees gone wild about the rim, so that the edge is planted like the terraces. */
    private void crown(Pile pile, RandomSource r) {
        double a = r.nextDouble();
        while (a < 2 * Math.PI) {
            double at = radius + THICK + 3 + 7 * r.nextDouble();
            int px = (int) Math.floor(x + 0.5 + at * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + at * Math.sin(a));
            a += (6 + 11 * r.nextDouble()) / at;
            if (along(px + 0.5, pz + 0.5) != null) continue;
            plant(pile, r, px, pz, 3 + r.nextInt(2), 2.2 + 1.2 * r.nextDouble());
        }
    }

    /** Small trees planted along every terrace, and on the floor thickets between the walks. */
    private void gardens(Pile pile, RandomSource r) {
        int floor = base - depth;
        double much = Math.clamp(0.66 + 0.3 * decay.green() - 0.3 * decay.dust(), 0.35, 0.85);
        for (int step = 1; step <= terraces; step++) {
            double a = r.nextDouble(), at = floorRadius + (step - 0.45) * tread;
            while (a < 2 * Math.PI) {
                double off = at + (r.nextDouble() - 0.5) * Math.max(0, tread - 5);
                int px = (int) Math.floor(x + 0.5 + off * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + off * Math.sin(a));
                // Now and then two or three crowd together.
                a += (r.nextInt(5) == 0 ? 3.5 : 7 + 7 * r.nextDouble()) / at;
                if (r.nextDouble() > much) continue;
                plant(pile, r, px, pz, 2 + r.nextInt(3), 1.9 + 1.3 * r.nextDouble());
            }
        }
        for (int i = (int) (floorRadius * floorRadius * much / 16); i > 0; i--) {
            double a = r.nextDouble() * 2 * Math.PI, d = pool + 7 + r.nextDouble() * (floorRadius - pool - 9);
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a));
            if (noise.even(px, pz, 19, 316) < 0.55) plant(pile, r, px, pz, 2 + r.nextInt(3), 2 + 1.8 * r.nextDouble());
        }
    }

    private void plant(Pile pile, RandomSource r, int px, int pz, int trunk, double crown) {
        double[] way = along(px + 0.5, pz + 0.5);
        if (way != null && way[1] < stairHalf + crown || slide(px + 0.5, pz + 0.5) > 0) return;
        int ground = dug(px, pz);
        if (dug(px + 1, pz) != ground || dug(px - 1, pz) != ground || dug(px, pz + 1) != ground || dug(px, pz - 1) != ground) return;
        BlockState soil = cover(px, pz, null);
        if (soil != null && soil != MOSS) return;
        Block[][] kinds = decay.dust() > 0.45 ? new Block[][]{{Blocks.ACACIA_LOG, Blocks.ACACIA_LEAVES}, {Blocks.OAK_LOG, Blocks.ACACIA_LEAVES}}
                : decay.cold() > 0.4 ? new Block[][]{{Blocks.SPRUCE_LOG, Blocks.SPRUCE_LEAVES}, {Blocks.BIRCH_LOG, Blocks.BIRCH_LEAVES}}
                : new Block[][]{{Blocks.OAK_LOG, Blocks.OAK_LEAVES}, {Blocks.OAK_LOG, Blocks.AZALEA_LEAVES}, {Blocks.OAK_LOG, Blocks.AZALEA_LEAVES}, {Blocks.OAK_LOG, Blocks.FLOWERING_AZALEA_LEAVES}};
        Block[] kind = kinds[r.nextInt(kinds.length)];
        tree(pile, r, px, ground + 1, pz, trunk, crown, kind[0], kind[1]);
    }

    private void tree(Pile pile, RandomSource r, int px, int y, int pz, int trunk, double crown, Block wood, Block foliage) {
        BlockState log = wood.defaultBlockState(), leaves = foliage.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        double squash = 0.65 + 0.25 * r.nextDouble(), cy = y + trunk + crown * squash * 0.5;
        int n = (int) Math.ceil(crown);
        for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            if (dx * dx + dz * dz + dy * dy / (squash * squash) > crown * crown * (0.75 + 0.4 * r.nextDouble())) continue;
            int bx = px + dx, by = (int) cy + dy, bz = pz + dz;
            if (by > dug(bx, bz) && pile.get(bx, by, bz) == null) pile.put(bx, by, bz, leaves);
        }
        for (int k = 0; k < trunk + 1; k++) pile.put(px, y + k, pz, log);
    }

    /** Curtains of creeper down the flanks and faces of the columns and from the cornice, and trails on the terrace walls. */
    private void creepers(Pile pile, RandomSource r) {
        double much = Math.clamp(0.45 + 0.5 * Math.max(decay.climbers(), decay.moss()) - 0.5 * decay.dust(), 0.12, 0.85);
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
            double d = far(px + 0.5, pz + 0.5);
            // Some stretches are thick with it and some are bare.
            double here = much * Math.clamp(2.2 * noise.even(px, pz, 13, 317) - 0.4, 0, 1.5);
            if (d > radius + BACK - 0.5 || noise.hash(px * 13 + y, pz, 318) > (d > radius - 3 ? 0.03 : 0.012) * here) continue;
            var side = VineBlock.getPropertyForFace(Direction.values()[(int) h[3]]);
            for (int k = 0, length = 4 + r.nextInt(d > radius - 3 ? 18 : 4); k < length; k++) {
                BlockState there = pile.get(px, y - k, pz);
                if (y - k <= dug(px, pz) || there != null && !there.isAir()) break;
                pile.put(px, y - k, pz, Blocks.VINE.defaultBlockState().setValue(side, true));
            }
        }
    }

    // Hidden halls -------------------------------------------------------------------------------

    private enum Room { STORE, HOARD, TOMB, SHRINE }

    /**
     * A few of the little doors in the terraces go somewhere: an arched stair down under the terraces to a hall. A shrine
     * or a hoard lies in a domed rotunda, a tomb or a store in a vaulted nave that ends in an apse. Which doors, how
     * large, how high and what was left there is the seed's to say.
     */
    private void chambers(Pile pile, RandomSource r, Map<Long, List<CompoundTag>> tags) {
        rooms.clear();
        int want = 2 + r.nextInt(3);
        List<Double> taken = new ArrayList<>();
        boolean hoard = false;
        for (int tries = 0; tries < 120 && taken.size() < want; tries++) {
            double a = r.nextDouble() * 2 * Math.PI;
            if (taken.stream().anyMatch(t -> Math.abs(Math.atan2(Math.sin(a - t), Math.cos(a - t))) < 0.9)) continue;
            int step = r.nextInt(3);
            Room kind = Room.values()[r.nextInt(4)];
            if (kind == Room.HOARD && hoard) kind = Room.SHRINE;
            if (!room(pile, r, tags, a, step, kind)) continue;
            hoard |= kind == Room.HOARD;
            taken.add(a);
        }
    }

    /** One hall and the way to it, measured in blocks along from the doorway (u) and aside (w), from the floor at the door. */
    private final class Hall {
        final boolean round;
        /** How far the floor lies below the door, where the hall begins, and its half width. */
        final int drop, start, half, length, high, spring, bay;
        final int columns;

        Hall(boolean round, RandomSource r, int extra) {
            this.round = round;
            drop = 4 + r.nextInt(4);
            start = drop + 4 + extra;
            half = round ? 9 + r.nextInt(3) : 7 + r.nextInt(2);
            length = round ? 2 * half : 16 + 4 * r.nextInt(3);
            high = half + 3 + r.nextInt(3);
            spring = 5 + r.nextInt(2);
            bay = 4 + r.nextInt(2);
            columns = half > 10 ? 10 : 8;
        }

        /** The floor's height at u: level at the door, a stair, then the hall's. */
        int floor(int u) { return -Math.clamp(u - 1, 0, drop); }

        /** The last row of the hall, the apse included. */
        int end() { return start + (round ? 2 * half : length + half); }

        /** Blocks from the hall's middle line or point, or beyond the hall's half width where outside it. */
        double reach(int u, int w) {
            if (round) return Math.hypot(u - start - half, w);
            if (u < start) return 99;
            return u <= start + length ? Math.abs(w) : Math.hypot(u - start - length, w);
        }

        /** How many blocks of air stand above the floor, 0 where it is solid. */
        int air(int u, int w) {
            int tall = 0;
            // The way in: an arch three wide, low at the door and rising as the stair takes it under the ground.
            if (u >= 0 && u <= start + 1 && Math.abs(w) <= 1) tall = Math.min(2 - floor(u), u < 2 ? 2 : w == 0 ? 4 : 3);
            double d = reach(u, w);
            if (d <= half + 0.3) {
                double t = Math.min(1, d / (half + 0.3));
                int vault = (int) Math.round(round ? spring + (high - spring) * Math.sqrt(1 - t * t) : high - (high - spring) * Math.pow(t, 1.7));
                if (rib(u, w)) vault--;
                tall = Math.max(tall, vault);
            } else if (d <= half + 2.3 && niche(u, w)) tall = Math.max(tall, Math.abs(d - half - 1) < 0.8 ? 4 : 3);
            return tall;
        }

        /** Ribs: across the nave at each pair of columns, and down the dome to each of its own. */
        boolean rib(int u, int w) {
            if (!round) return u >= start && u <= start + length && Math.floorMod(u - start - 2, bay) == 0;
            double a = Math.atan2(w, u - start - half), pitch = 2 * Math.PI / columns;
            double off = Math.abs(a / pitch - 0.5 - Math.round(a / pitch - 0.5)) * pitch;
            return off * reach(u, w) < 0.6 && reach(u, w) > 1.5;
        }

        /** A recess in the wall, midway between two columns. */
        boolean niche(int u, int w) {
            if (!round) return u > start + 2 && u < start + length && Math.floorMod(u - start - 2 - bay / 2, bay) == 0;
            double a = Math.atan2(w, u - start - half), pitch = 2 * Math.PI / columns;
            // Not where the stair comes in.
            return Math.abs(a) < Math.PI - pitch && Math.abs(a / pitch - Math.round(a / pitch)) * pitch * half < 1.2;
        }

        /** The middles of the columns. They stand clear of the way in. */
        List<int[]> posts() {
            List<int[]> at = new ArrayList<>();
            if (round) for (int i = 0; i < columns; i++) {
                double a = (i + 0.5) * 2 * Math.PI / columns;
                int u = start + half + (int) Math.round((half - 3) * Math.cos(a)), w = (int) Math.round((half - 3) * Math.sin(a));
                // None before the way in: the hall opens to the one who enters.
                if (Math.cos(a) > -0.8) at.add(new int[]{u, w});
            }
            else for (int u = start + 2; u <= start + length; u += bay) for (int w : new int[]{3 - half, half - 3}) at.add(new int[]{u, w});
            return at;
        }
    }

    private boolean room(Pile pile, RandomSource r, Map<Long, List<CompoundTag>> tags, double a, int step, Room kind) {
        // Outward along the grid, whichever way is nearest, so that the stair can be walked.
        Direction in = Math.abs(Math.cos(a)) > Math.abs(Math.sin(a)) ? (Math.cos(a) > 0 ? Direction.EAST : Direction.WEST) : Math.sin(a) > 0 ? Direction.SOUTH : Direction.NORTH;
        Direction side = in.getClockWise();
        double at = floorRadius + step * tread - 2.5;
        int px = (int) Math.floor(x + 0.5 + at * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + at * Math.sin(a));
        int low = dug(px, pz), march = 0;
        // In until the face stands across the whole doorway and its arms, where it runs aslant.
        while (march < 11 && !faced(px, pz, side, low)) { px += in.getStepX(); pz += in.getStepZ(); march++; }
        if (march == 0 || dug(px, pz) - low != riser) return false;
        long shape = r.nextLong();
        boolean round = kind == Room.SHRINE || kind == Room.HOARD;
        // The nearer the door the better, and as much farther out as it takes to be wholly under the ground.
        for (int extra = 0; extra <= 2 * (int) tread; extra += 3) {
            Hall hall = new Hall(round, RandomSource.create(shape), extra);
            if (!buried(hall, px, low, pz, in)) continue;
            carve(pile, r, hall, px, low, pz, in);
            furnish(pile, r, tags, kind, hall, px, low, pz, in);
            rooms.add(kind + " " + px + " " + (low + 1) + " " + pz + " " + in.getName() + " down " + hall.drop + " hall " + hall.start + " " + hall.half + " " + hall.length + " " + hall.high);
            return true;
        }
        return false;
    }

    private boolean faced(int px, int pz, Direction side, int low) {
        for (int w = -2; w <= 2; w++) if (dug(px + side.getStepX() * w, pz + side.getStepZ() * w) <= low) return false;
        return true;
    }

    /** Whether all of a hall and the masonry about it lies under the ground, off the stairs and short of the columns. */
    private boolean buried(Hall hall, int px, int low, int pz, Direction in) {
        Direction side = in.getClockWise();
        int wide = hall.half + 3;
        for (int u = 0; u <= hall.end() + 3; u++) for (int w = -wide; w <= wide; w++) {
            int tall = 0, air = hall.air(u, w);
            if (air > 0) tall = air + 1;
            for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int beside = u + n[0] < 0 ? 0 : hall.air(u + n[0], w + n[1]);
                if (beside > 0) tall = Math.max(tall, beside + hall.floor(u + n[0]) - hall.floor(u));
            }
            if (tall == 0) continue;
            int bx = px + in.getStepX() * u + side.getStepX() * w, bz = pz + in.getStepZ() * u + side.getStepZ() * w;
            if (along(bx + 0.5, bz + 0.5) != null || slide(bx + 0.5, bz + 0.5) > 0 || far(bx + 0.5, bz + 0.5) > radius - 2 || dug(bx, bz) < low + hall.floor(u) + tall) return false;
        }
        return true;
    }

    private void carve(Pile pile, RandomSource r, Hall hall, int px, int low, int pz, Direction in) {
        Direction side = in.getClockWise();
        int wide = hall.half + 3;
        Set<BlockPos> hollow = new LinkedHashSet<>();
        for (int u = 0; u <= hall.end(); u++) for (int w = -wide; w <= wide; w++)
            for (int k = 1, air = hall.air(u, w); k <= air; k++) hollow.add(new BlockPos(u, hall.floor(u) + k, w));
        java.util.function.Function<BlockPos, BlockPos> place = p -> new BlockPos(px + in.getStepX() * p.getX() + side.getStepX() * p.getZ(), low + p.getY(),
                pz + in.getStepZ() * p.getX() + side.getStepZ() * p.getZ());
        // The masonry is whatever touches the hollow; before the doorway there is only the open court.
        for (BlockPos p : hollow) for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (hollow.contains(n) || n.getX() < 0) continue;
            BlockPos q = place.apply(n);
            BlockState state;
            if (d == Direction.DOWN) state = hall.round && Math.abs(hall.reach(n.getX(), n.getZ()) % 4 - 2) < 0.5 || !hall.round && Math.abs(n.getZ()) == 2 && n.getX() >= hall.start
                    ? stone.trim() : paving(noise.hash(q.getX(), q.getZ(), 350));
            else if (hall.rib(n.getX(), n.getZ()) && n.getY() > hall.floor(n.getX()) + hall.spring - 1 || n.getY() == hall.floor(n.getX()) + hall.spring) state = stone.trim();
            else state = masonry(r);
            pile.put(q.getX(), q.getY(), q.getZ(), state);
        }
        for (BlockPos p : hollow) { BlockPos q = place.apply(p); pile.put(q.getX(), q.getY(), q.getZ(), AIR); }
        // The stair down, with the doorway's side in the upper step.
        for (int u = 2; u <= hall.drop + 1; u++) for (int w = -1; w <= 1; w++) {
            BlockPos q = place.apply(new BlockPos(u, hall.floor(u) + 1, w));
            pile.put(q.getX(), q.getY(), q.getZ(), stairOf(stone.wall()[0]).setValue(StairBlock.FACING, in.getOpposite()));
        }
        // A porch cut back to the doorway, where the face of the terrace runs aslant before it.
        for (int u = 1; u <= 3; u++) for (int w = -1; w <= 1; w++) {
            int bx = px - in.getStepX() * u + side.getStepX() * w, bz = pz - in.getStepZ() * u + side.getStepZ() * w;
            if (dug(bx, bz) <= low) continue;
            pile.put(bx, low, bz, paving(noise.hash(bx, bz, 351)));
            for (int y = low + 1; y <= dug(bx, bz); y++) pile.put(bx, y, bz, AIR);
        }
        // The doorway, cut like every other: a slot with an arm to each side.
        for (int y = low + 1; y <= low + Math.min(3, riser - 1); y++) pile.put(px, y, pz, AIR);
        for (int w = -2; w <= 2; w += 4) {
            pile.put(px + side.getStepX() * w, low + 2, pz + side.getStepZ() * w, AIR);
            pile.put(px + side.getStepX() * w + in.getStepX(), low + 2, pz + side.getStepZ() * w + in.getStepZ(), SHADE);
        }
        // Columns: a square foot, a shaft cut like a cross, and a head that spreads under the vault.
        int floor = -hall.drop;
        for (int[] post : hall.posts()) {
            int top = floor + hall.air(post[0], post[1]);
            for (int y = floor + 1; y <= top; y++) for (int du = -1; du <= 1; du++) for (int dw = -1; dw <= 1; dw++) {
                boolean cap = y == floor + 1 || y == floor + hall.spring || y == floor + hall.spring - 1 && Math.abs(du) + Math.abs(dw) < 2;
                boolean shaft = Math.abs(du) + Math.abs(dw) < 2 && y < floor + hall.spring || du == 0 && dw == 0;
                if (!cap && !shaft) continue;
                BlockPos q = place.apply(new BlockPos(post[0] + du, y, post[1] + dw));
                pile.put(q.getX(), q.getY(), q.getZ(), cap ? stone.trim() : stone.wall()[0]);
            }
        }
        // A candle in every niche.
        for (int u = hall.start; u <= hall.end(); u++) for (int w = -wide; w <= wide; w++) {
            double d = hall.reach(u, w);
            if (d > hall.half + 1.3 && d <= hall.half + 2.3 && hall.niche(u, w) && r.nextInt(3) > 0) candles(pile, r, place.apply(new BlockPos(u, floor + 1, w)));
        }
        // Lanterns on chains from the crown of the vault.
        for (int u = hall.start + (hall.round ? hall.half : 2 + hall.bay / 2); u <= hall.start + (hall.round ? hall.half : hall.length); u += 2 * hall.bay) {
            int top = floor + hall.air(u, 0), at = floor + 5 + r.nextInt(2);
            for (int y = at; y <= top; y++) {
                BlockPos q = place.apply(new BlockPos(u, y, 0));
                pile.put(q.getX(), q.getY(), q.getZ(), y == at ? Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : Blocks.IRON_CHAIN.defaultBlockState());
            }
        }
    }

    private void furnish(Pile pile, RandomSource r, Map<Long, List<CompoundTag>> tags, Room kind, Hall hall, int px, int low, int pz, Direction in) {
        Direction side = in.getClockWise();
        int floor = low - hall.drop + 1;
        java.util.function.BiFunction<Integer, Integer, BlockPos> spot = (u, w) -> new BlockPos(px + in.getStepX() * u + side.getStepX() * w, floor,
                pz + in.getStepZ() * u + side.getStepZ() * w);
        BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, in.getOpposite());
        // The heart of the hall: the middle of a rotunda, the apse of a nave.
        int heart = hall.round ? hall.start + hall.half : hall.start + hall.length + 2;
        // A dais under it, one half step high.
        for (int du = -3; du <= 3; du++) for (int w = -3; w <= 3; w++) if (du * du + w * w <= 10) {
            BlockPos p = spot.apply(heart + du, w);
            pile.put(p.getX(), p.getY(), p.getZ(), slabOf(stone.wall()[0]));
        }
        switch (kind) {
            case SHRINE, HOARD -> {
                BlockPos p = spot.apply(heart + 1, 0);
                pile.put(p.getX(), p.getY(), p.getZ(), GILT);
                if (kind == Room.SHRINE) pile.put(p.getX(), p.getY() + 1, p.getZ(), Blocks.LANTERN.defaultBlockState());
                else keep(pile, tags, p.above(), chest, "hoard", r);
                BlockPos before = spot.apply(heart - 1, 0);
                pile.put(before.getX(), before.getY(), before.getZ(), stone.trim());
                if (kind == Room.SHRINE) keep(pile, tags, before.above(), chest, "shrine", r);
                else candles(pile, r, before.above());
                for (int w = -2; w <= 2; w += 4) {
                    BlockPos c = spot.apply(heart + 1, w);
                    pile.put(c.getX(), c.getY(), c.getZ(), stone.trim());
                    candles(pile, r, c.above());
                }
            }
            case TOMB -> {
                for (int u = heart - 2; u <= heart + 1; u++) for (int w = -1; w <= 1; w++) {
                    BlockPos p = spot.apply(u, w);
                    pile.put(p.getX(), p.getY(), p.getZ(), w == 0 ? stone.trim() : slabOf(stone.wall()[0]));
                    if (w == 0) pile.put(p.getX(), p.getY() + 1, p.getZ(), slabOf(stone.wall()[0]));
                }
                keep(pile, tags, spot.apply(heart + 3, 0), chest, "tomb", r);
                for (int w = -2; w <= 2; w += 4) candles(pile, r, spot.apply(heart + 3, w).above());
            }
            case STORE -> {
                // Barrels stacked about the columns and on the dais.
                for (int[] post : hall.posts()) if (r.nextInt(3) == 0) {
                    int w = post[1] + (post[1] > 0 ? 2 : -2);
                    pile.put(spot.apply(post[0], w).getX(), floor, spot.apply(post[0], w).getZ(), Blocks.HAY_BLOCK.defaultBlockState());
                }
                for (int w = -2; w <= 2; w += 2) keep(pile, tags, spot.apply(heart + 1, w).above(), Blocks.BARREL.defaultBlockState(), "store", r);
                for (int w = -2; w <= 2; w += 2) pile.put(spot.apply(heart + 1, w).getX(), floor, spot.apply(heart + 1, w).getZ(), stone.trim());
            }
        }
    }

    private static BlockState stairOf(BlockState full) {
        var block = full.getBlock();
        var stair = block == Blocks.SMOOTH_SANDSTONE ? Blocks.SMOOTH_SANDSTONE_STAIRS : block == Blocks.MUD_BRICKS ? Blocks.MUD_BRICK_STAIRS : block == Blocks.TUFF_BRICKS ? Blocks.TUFF_BRICK_STAIRS
                : block == Blocks.COBBLESTONE ? Blocks.COBBLESTONE_STAIRS : block == Blocks.POLISHED_DIORITE ? Blocks.POLISHED_DIORITE_STAIRS : Blocks.STONE_BRICK_STAIRS;
        return stair.defaultBlockState();
    }

    private void candles(Pile pile, RandomSource r, BlockPos p) {
        pile.put(p.getX(), p.getY(), p.getZ(), Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + r.nextInt(3)).setValue(CandleBlock.LIT, true));
    }

    private void keep(Pile pile, Map<Long, List<CompoundTag>> tags, BlockPos p, BlockState box, String table, RandomSource r) {
        pile.put(p.getX(), p.getY(), p.getZ(), box);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", box.is(Blocks.BARREL) ? "minecraft:barrel" : "minecraft:chest");
        tag.putInt("x", p.getX()); tag.putInt("y", p.getY()); tag.putInt("z", p.getZ());
        tag.putString("LootTable", "elysium_atlas:chests/court/" + table);
        tag.putLong("LootTableSeed", r.nextLong());
        tags.computeIfAbsent(BlockPos.asLong(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4), k -> new ArrayList<>()).add(tag);
    }

    /** The rooms that were made: kind, doorway and which way it leads. */
    List<String> rooms() { blocks(); return rooms; }

    // Into the world -----------------------------------------------------------------------------

    int roof(int px, int pz) { blocks(); return roofs.get(BlockPos.asLong(px, 0, pz)); }
    int top() { blocks(); return highest; }

    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        Map<Long, List<GateHall.Block>> made = blocks();
        for (CompoundTag tag : kept.getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) blockEntities.add(tag.copy());
        for (GateHall.Block b : made.getOrDefault(BlockPos.asLong(cx, cy, cz), List.of()))
            section.setBlockState(b.x() & 15, b.y() & 15, b.z() & 15, b.state(), false);
    }

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level, need = Math.max(1, v * v * v / 24);
        Map<Integer, int[]> full = new HashMap<>();
        Map<Integer, BlockState> seen = new HashMap<>();
        int wide = 16 << level;
        for (var cube : blocks().entrySet()) {
            // Only the cubes that reach into what is asked for.
            BlockPos c = BlockPos.of(cube.getKey());
            if ((c.getX() << 4) + 15 < x0 || c.getX() << 4 >= x0 + wide || (c.getZ() << 4) + 15 < z0 || c.getZ() << 4 >= z0 + wide || (c.getY() << 4) + 15 < y0 || c.getY() << 4 >= y0 + height * v) continue;
            for (GateHall.Block b : cube.getValue()) {
            int vx = Math.floorDiv(b.x() - x0, v), vy = Math.floorDiv(b.y() - y0, v), vz = Math.floorDiv(b.z() - z0, v);
            if (vx < 0 || vz < 0 || vy < 0 || vx > 15 || vz > 15 || vy >= height || b.state().isAir() || b.state().is(Blocks.VINE)) continue;
            int key = (vy * 16 + vz) * 16 + vx;
            full.computeIfAbsent(key, k -> new int[1])[0]++;
            seen.putIfAbsent(key, b.state());
            }
        }
        full.forEach((key, n) -> { if (n[0] >= need) out.set(key & 15, key >> 8, key >> 4 & 15, seen.get(key)); });
    }
}
