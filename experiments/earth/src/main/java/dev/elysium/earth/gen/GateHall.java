package dev.elysium.earth.gen;

import dev.elysium.atlas.bonfire.Bonfire;
import dev.elysium.atlas.gate.TearBlock;
import dev.elysium.atlas.site.StationSpawners;
import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A sanctuary that the kingdoms after the old world raised around a tear, to draw Estus from it: a stepped stone pit with
 * ramps down into it, a ring wall with arched windows and a gatehouse at every ramp, the high ribs of a vault that has
 * mostly come down, hearths gone cold about the tear, and ground outside where nothing much grows. One in three was
 * built onto the frame of an old world building. Everything is drawn by the seed: how wide and deep, round or with
 * corners, of what stone, how many ribs and how high, which have snapped, and which way the tear stands.
 */
final class GateHall {
    /** The pit with its level rim, the ground that slopes back to the land's own, and the dead ground around. */
    static final int LAND = 42, SKIRT = 34, DEAD = 380;
    /** Blocks from the middle that anything built can reach. */
    static final int WIDE = 48;
    private static final int FLOOR = 9, TREADS = 4;

    private static final BlockState BLACK = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), GILT = Blocks.GILDED_BLACKSTONE.defaultBlockState(), GOLD = Blocks.GOLD_BLOCK.defaultBlockState(),
            GRAVEL = Blocks.GRAVEL.defaultBlockState(), DIRT = Blocks.COARSE_DIRT.defaultBlockState(), SOUL = Blocks.SOUL_SOIL.defaultBlockState(),
            SHARD = Blocks.OBSIDIAN.defaultBlockState(), WEEPING = Blocks.CRYING_OBSIDIAN.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(),
            HEARTH = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false);

    /** What a sanctuary is built of: the walling, what it wears to, its dressed and carved stone, and its timber. */
    record Stone(BlockState[] wall, BlockState worn, BlockState rubble, BlockState trim, BlockState carved, BlockState beam) {
        static Stone of(String wall, String worn, String rubble, String trim, String carved, String beam) {
            return new Stone(java.util.Arrays.stream(wall.split(" ")).map(GateHall::named).toArray(BlockState[]::new), named(worn), named(rubble), named(trim), named(carved), named(beam));
        }
    }
    private static final Stone[] DRY = {Stone.of("smooth_sandstone cut_sandstone smooth_sandstone", "sandstone", "sandstone", "cut_sandstone", "chiseled_sandstone", "stripped_spruce_log"),
            Stone.of("mud_bricks packed_mud mud_bricks", "packed_mud", "packed_mud", "smooth_sandstone", "chiseled_sandstone", "stripped_oak_log"),
            Stone.of("stone_bricks stone_bricks andesite", "cracked_stone_bricks", "cobblestone", "smooth_sandstone", "chiseled_stone_bricks", "stripped_spruce_log")},
            WET = {Stone.of("stone_bricks stone_bricks andesite", "mossy_stone_bricks", "mossy_cobblestone", "polished_andesite", "chiseled_stone_bricks", "spruce_log"),
            Stone.of("cobblestone stone_bricks cobblestone", "mossy_cobblestone", "mossy_cobblestone", "stone_bricks", "chiseled_stone_bricks", "dark_oak_log"),
            Stone.of("tuff_bricks tuff_bricks polished_tuff", "tuff", "tuff", "polished_tuff", "chiseled_tuff_bricks", "dark_oak_log")},
            FAIR = {Stone.of("stone_bricks stone_bricks stone", "cracked_stone_bricks", "cobblestone", "polished_andesite", "chiseled_stone_bricks", "dark_oak_log"),
            Stone.of("polished_diorite calcite diorite", "diorite", "diorite", "smooth_stone", "chiseled_stone_bricks", "spruce_log"),
            Stone.of("tuff_bricks polished_tuff tuff_bricks", "tuff", "cobblestone", "polished_tuff", "chiseled_tuff_bricks", "spruce_log")};

    /** The stones a climate builds with. */
    static Stone[] stones(Decay decay) { return decay.dust() > 0.45 ? DRY : decay.green() > 0.6 ? WET : FAIR; }

    private static BlockState named(String name) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(name)).orElseThrow(() -> new IllegalStateException("no block " + name)).defaultBlockState();
    }

    final int x, z, base;
    private final int radius, depth;
    private final double[] ramps;
    private final long seed;
    private final Noise noise;
    private final Direction.Axis axis;
    private final BlockPos tear;
    private final Stone stone;
    /** Corners of the ring wall, or 0 for a round one, and which way the first points. */
    private final int corners;
    private final double cornerTurn;

    record Block(int x, int y, int z, BlockState state) {}
    /** The road that branches off a highway to the hall: its middle line every few blocks, as x height z; empty where no highway is near. */
    private final double[][] spur;
    private static final double SPUR = 2.8, SPUR_BANK = 6;
    private int west = Integer.MAX_VALUE, east = Integer.MIN_VALUE, north = Integer.MAX_VALUE, south = Integer.MIN_VALUE;
    private volatile Map<Long, List<Block>> cubes;
    private List<CompoundTag> spawners;
    private Long2IntOpenHashMap roofs;
    private int highest;

    /** @param road the nearest place on a highway as x z, or null
     *  @param decay what the climate does to walls here
     *  @param land height of the natural ground */
    GateHall(int x, int z, int base, long seed, Noise noise, double[] road, Decay decay, DoubleBinaryOperator land) {
        this.x = x; this.z = z; this.base = base; this.seed = seed; this.noise = noise;
        RandomSource r = RandomSource.create(seed);
        radius = 26 + r.nextInt(8);
        depth = 12 + r.nextInt(radius - FLOOR - 11);
        ramps = new double[2 + r.nextInt(2)];
        double first = road != null ? Math.atan2(road[1] - z, road[0] - x) : r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < ramps.length; i++) ramps[i] = first + 2 * Math.PI * (i + (i == 0 && road != null ? 0 : 0.5 * (r.nextDouble() - 0.5))) / ramps.length;
        axis = r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z;
        tear = new BlockPos(x, base - depth + 1, z);
        Stone[] of = stones(decay);
        stone = of[r.nextInt(of.length)];
        corners = r.nextInt(5) < 2 ? 0 : 5 + r.nextInt(4);
        cornerTurn = r.nextDouble() * 2 * Math.PI;
        spur = road == null ? new double[0][] : spur(road, land, r);
    }

    /** From the ramp out to the highway in one easy bend, running evenly up and down. */
    private double[][] spur(double[] road, DoubleBinaryOperator land, RandomSource r) {
        double dx = road[0] - x, dz = road[1] - z, far = Math.hypot(dx, dz), bend = (r.nextBoolean() ? 1 : -1) * (0.08 + 0.2 * r.nextDouble());
        if (far < LAND + 10) return new double[0][];
        double ax = x + dx / far * radius, az = z + dz / far * radius, mx = x + dx * 0.55 - dz * bend, mz = z + dz * 0.55 + dx * bend;
        int count = (int) (far / 5) + 2;
        double[][] line = new double[count][];
        double[] raw = new double[count];
        for (int i = 0; i < count; i++) {
            double t = i / (count - 1.0), px = (1 - t) * (1 - t) * ax + 2 * t * (1 - t) * mx + t * t * road[0], pz = (1 - t) * (1 - t) * az + 2 * t * (1 - t) * mz + t * t * road[1];
            line[i] = new double[]{px, 0, pz};
            raw[i] = ground((int) px, (int) pz, land.applyAsDouble(px, pz));
            int margin = (int) (SPUR + SPUR_BANK) + 2;
            west = Math.min(west, (int) px - margin); east = Math.max(east, (int) px + margin);
            north = Math.min(north, (int) pz - margin); south = Math.max(south, (int) pz + margin);
        }
        for (int i = 0; i < count; i++) {
            double sum = 0;
            int reach = Math.min(4, Math.min(i, count - 1 - i));
            for (int k = i - reach; k <= i + reach; k++) sum += raw[k];
            line[i][1] = sum / (2 * reach + 1);
        }
        return line;
    }

    /** Blocks from the spur's middle, its height there and blocks along it, or null when a column is not on it. */
    private double[] onSpur(int px, int pz) {
        // Null while the spur itself is being laid out.
        if (spur == null || px < west || px > east || pz < north || pz > south) return null;
        double best = SPUR + SPUR_BANK, height = 0, along = -1;
        for (int i = 0; i + 1 < spur.length; i++) {
            double[] a = spur[i], b = spur[i + 1];
            double dx = b[0] - a[0], dz = b[2] - a[2], t = Math.clamp(((px + 0.5 - a[0]) * dx + (pz + 0.5 - a[2]) * dz) / Math.max(1e-6, dx * dx + dz * dz), 0, 1);
            double d = Math.hypot(px + 0.5 - a[0] - t * dx, pz + 0.5 - a[2] - t * dz);
            if (d < best) { best = d; height = a[1] + t * (b[1] - a[1]); along = (i + t) * 5; }
        }
        return along < 0 ? null : new double[]{best, height, along};
    }

    double distance(int px, int pz) { return Math.hypot(px - x, pz - z); }
    BlockPos tear() { return tear; }
    /** Where a traveller steps out: clear floor in front of the tear. */
    BlockPos exit() { return axis == Direction.Axis.X ? tear.south(4) : tear.east(4); }

    // Ground -------------------------------------------------------------------------------------

    /** The dug ground: a flat floor, treads or a ramp up to the rim, and past it an easy slope to the land's own height. */
    double ground(int px, int pz, double natural) {
        double d = distance(px, pz);
        double[] way = d < LAND ? null : onSpur(px, pz);
        if (way != null) {
            double t = Math.clamp(1 - (way[0] - SPUR) / SPUR_BANK, 0, 1), bare = skirt(d, natural);
            return bare + t * t * (3 - 2 * t) * (way[1] - bare);
        }
        return d < LAND ? dug(px, pz, d) : skirt(d, natural);
    }

    private double skirt(double d, double natural) {
        if (d >= LAND + SKIRT) return natural;
        if (d >= LAND) {
            double t = (d - LAND) / SKIRT;
            t = t * t * (3 - 2 * t);
            return base * (1 - t) + natural * t;
        }
        return base;
    }

    private int dug(int px, int pz) { return (int) Math.round(dug(px, pz, distance(px, pz))); }

    private double dug(int px, int pz, double d) {
        if (d <= FLOOR) return base - depth;
        if (d >= radius) return base;
        double u = (d - FLOOR) / (radius - FLOOR), turn = Math.atan2(pz - z, px - x);
        for (double ramp : ramps) if (Math.abs(Math.sin((turn - ramp) / 2)) * 2 * d < 3.5) return base - depth + depth * u;
        // Treads, worn at their edges.
        double worn = u + 0.05 * noise.at(px, pz, 7, 210);
        return base - depth + depth * Math.clamp(Math.floor(worn * (TREADS + 1)) / TREADS, 0, 1);
    }

    BlockState cover(int px, int pz, BlockState natural) {
        double d = distance(px, pz);
        if (d >= DEAD) return null;
        double mix = 0.6 * noise.even(px, pz, 6, 211) + 0.4 * noise.hash(px, pz, 212);
        if (d < radius + 3) {
            // Dressed stone along the edge of each tread, and on the floor a ring of dark stone with gold in it.
            double step = (d - FLOOR) / (radius - FLOOR) * (TREADS + 1);
            if (Math.abs(d - 4.6) < 0.6) return noise.hash(px, pz, 223) < 0.22 ? GILT : BLACK;
            if (d > FLOOR && d < radius && step - Math.floor(step) < 0.17 && mix < 0.7) return stone.trim;
            return mix < 0.4 ? stone.wall[0] : mix < 0.55 ? stone.wall[1] : mix < 0.7 ? stone.worn : mix < 0.86 ? stone.rubble : GRAVEL;
        }
        double[] way = onSpur(px, pz);
        if (way != null && way[0] < SPUR) {
            // A line of dark stone with a little gold in it runs down the middle.
            if (way[0] < 0.5 && noise.even(px, pz, 14, 218) < 0.85) return noise.hash(px, pz, 221) < 0.16 ? GILT : BLACK;
            if (way[0] < SPUR - 1.1 * noise.even(px, pz, 11, 219)) return mix < 0.3 ? stone.worn : mix < 0.6 ? stone.rubble : mix < 0.85 ? stone.wall[0] : GRAVEL;
        }
        // Dead ground, whole near the hall, then in long bays and islands until the living closes over it.
        double dead = 1 - (d - radius) / (DEAD - radius) + 0.3 * noise.at(px, pz, 90, 213) + 0.14 * noise.at(px, pz, 21, 220);
        if (dead < 0.42 + 0.06 * noise.hash(px, pz, 214)) return null;
        // The Nether's own soil about the hall, thinning out to plain dead earth, in patches some blocks wide.
        double patch = noise.even(px, pz, 13, 222);
        if (patch < 1.5 * (dead - 0.45)) return SOUL;
        if (patch > 0.86) return GRAVEL;
        return natural != null && (natural.is(BlockTags.SAND) || natural.is(BlockTags.TERRACOTTA)) ? patch < 0.6 ? natural : GRAVEL : DIRT;
    }

    double trees(int px, int pz) {
        double d = distance(px, pz);
        return d < LAND + 14 ? 0 : d >= DEAD ? 1 : Math.pow((d - LAND - 14) / (DEAD - LAND - 14), 1.5);
    }

    // Building -----------------------------------------------------------------------------------

    Map<Long, List<Block>> blocks() {
        Map<Long, List<Block>> known = cubes;
        if (known != null) return known;
        synchronized (this) { return cubes != null ? cubes : (cubes = build()); }
    }

    /** Collects blocks, the last one at a place winning. Heights are kept from the rim: a packed position ends at 2,047, below much of the Rockies. */
    private final class Pile {
        final Long2ObjectOpenHashMap<BlockState> at = new Long2ObjectOpenHashMap<>();
        void put(int x, int y, int z, BlockState state) { at.put(BlockPos.asLong(x, y - base, z), state); }
        void ball(double x, double y, double z, double r, RandomSource random, BlockState... of) {
            for (int k = (int) Math.floor(y - r); k <= y + r; k++) for (int j = (int) Math.floor(z - r); j <= z + r; j++) for (int i = (int) Math.floor(x - r); i <= x + r; i++)
                if ((i + 0.5 - x) * (i + 0.5 - x) + (k + 0.5 - y) * (k + 0.5 - y) + (j + 0.5 - z) * (j + 0.5 - z) <= r * r) put(i, k, j, of[random.nextInt(of.length)]);
        }
    }

    private Map<Long, List<Block>> build() {
        RandomSource r = RandomSource.create(seed ^ 0x48414C4CL);
        Pile pile = new Pile();
        treads(pile, r);
        ribs(pile, r);
        wall(pile, r);
        if (r.nextInt(3) == 0) relic(pile, r);
        rubble(pile, r);
        heart(pile, r);
        hearths(pile, r);
        guards(r);
        int high = base;
        for (long key : pile.at.keySet()) high = Math.max(high, base + BlockPos.getY(key));
        Mend.all(x - WIDE - 4, base - depth - 1, z - WIDE - 4, x + WIDE + 4, high, z + WIDE + 4, 2, 3, s -> s.is(TearBlock.TEAR), (px, py, pz) -> {
            BlockState state = pile.at.get(BlockPos.asLong(px, py - base, pz));
            return state != null ? state : py <= (distance(px, pz) < LAND ? dug(px, pz) : base) ? null : AIR;
        }, pile::put);

        Map<Long, List<Block>> made = new java.util.HashMap<>();
        Long2IntOpenHashMap top = new Long2IntOpenHashMap();
        top.defaultReturnValue(Built.NOTHING);
        high = base;
        for (var e : pile.at.long2ObjectEntrySet()) {
            BlockPos p = BlockPos.of(e.getLongKey()).above(base);
            BlockState state = e.getValue();
            made.computeIfAbsent(BlockPos.asLong(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4), k -> new ArrayList<>()).add(new Block(p.getX(), p.getY(), p.getZ(), state));
            high = Math.max(high, p.getY());
            if (state.propagatesSkylightDown() && state.getLightDampening() == 0) continue;
            long column = BlockPos.asLong(p.getX(), 0, p.getZ());
            if (p.getY() > top.get(column)) top.put(column, p.getY());
        }
        roofs = top;
        highest = high;
        return made;
    }

    private BlockState masonry(RandomSource r) {
        int n = r.nextInt(12);
        return n < 2 ? stone.worn : n == 2 ? stone.rubble : stone.wall[n % stone.wall.length];
    }

    /** The pit's risers, faced in stone. */
    private void treads(Pile pile, RandomSource r) {
        for (int dz = -radius - 1; dz <= radius + 1; dz++) for (int dx = -radius - 1; dx <= radius + 1; dx++) {
            int px = x + dx, pz = z + dz, top = dug(px, pz), low = Math.min(Math.min(dug(px + 1, pz), dug(px - 1, pz)), Math.min(dug(px, pz + 1), dug(px, pz - 1)));
            for (int y = top - 1; y > low; y--) pile.put(px, y, pz, masonry(r));
        }
    }

    private double clearOfRamps(double turn, double d) {
        double least = Double.MAX_VALUE;
        for (double ramp : ramps) least = Math.min(least, Math.abs(Math.sin((turn - ramp) / 2)) * 2 * d);
        return least;
    }

    /** How far out the ring wall's inner face lies: the same all round, or drawn in between corners. */
    private double face(double turn) {
        if (corners == 0) return radius + 2;
        double half = Math.PI / corners, a = Math.floorMod((int) Math.floor((turn - cornerTurn) / half), 2) == 0
                ? (turn - cornerTurn) - 2 * half * Math.floor((turn - cornerTurn) / (2 * half)) : 2 * half - ((turn - cornerTurn) - 2 * half * Math.floor((turn - cornerTurn) / (2 * half)));
        // A side is nearest at its middle, where it touches the pit's rim.
        return Math.min((radius + 1.5) / Math.cos(half - a), radius + 4.5);
    }

    /** What is left of the ring wall: arched windows between buttresses, battlements, and a gatehouse at every ramp. */
    private void wall(Pile pile, RandomSource r) {
        int high = 9 + r.nextInt(6), bays = (int) Math.round(2 * Math.PI * (radius + 3) / (7 + r.nextInt(3))), sill = 3 + r.nextInt(2);
        double gap = 2 * Math.PI / bays, half = 1.1 + 0.6 * r.nextDouble(), spring = high - 4.5;
        for (int dz = -radius - 9; dz <= radius + 9; dz++) for (int dx = -radius - 9; dx <= radius + 9; dx++) {
            double d = Math.hypot(dx, dz), turn = Math.atan2(dz, dx), in = d - face(turn);
            if (in < 0 || in > 4.2 || d > LAND - 0.5) continue;
            double way = clearOfRamps(turn, d);
            if (way < 9.5) continue;
            double bay = turn / gap, off = (bay - Math.floor(bay) - 0.5) * gap * d;
            boolean buttress = Math.abs(off) > gap * d / 2 - 0.9;
            if (in > 2.5 && !buttress) continue;
            double left = 1.7 * noise.even(x + dx, z + dz, 17, 215) - 0.4 + 0.1 * noise.at(x + dx, z + dz, 3, 216);
            int up = (int) Math.round((high + 1) * Math.min(1, left));
            if (in > 2.5) up = Math.min(up, high - 3 - (int) (2 * (in - 2.5)));
            for (int k = 1; k <= up; k++) {
                double w = Math.abs(off), arch = spring - k;
                // Pointed: two arcs that meet above the middle of the window.
                if (!buttress && k > sill && w < (arch > 0 ? half : half * (1 + arch / 3.2))) continue;
                if (k == high + 1 && Math.floorMod((int) Math.floor(turn * d / 2), 2) == 0) continue;
                pile.put(x + dx, base + k, z + dz, k == high ? stone.trim : k == high - 1 && in < 1 ? noise.hash(x + dx, z + dz, 224) < 0.12 ? GILT : BLACK
                        : k == sill && !buttress ? stone.trim : masonry(r));
            }
        }
        for (double ramp : ramps) gatehouse(pile, r, ramp, high + 5 + r.nextInt(5));
    }

    /** Two square towers with a pointed arch between them, over the head of a ramp. */
    private void gatehouse(Pile pile, RandomSource r, double turn, int high) {
        double[] stands = {high * (r.nextInt(3) == 0 ? 0.3 + 0.4 * r.nextDouble() : 1), high * (r.nextInt(3) == 0 ? 0.3 + 0.4 * r.nextDouble() : 1)};
        double cos = Math.cos(turn), sin = Math.sin(turn), top = high - 4, foot = radius + 1.5;
        boolean whole = stands[0] == high && stands[1] == high;
        for (int dz = -LAND; dz <= LAND; dz++) for (int dx = -LAND; dx <= LAND; dx++) {
            double out = dx * cos + dz * sin - foot, w = -dx * sin + dz * cos, aside = Math.abs(w);
            if (out < -0.5 || out > 6 || aside > 9 || Math.hypot(dx, dz) > LAND) continue;
            if (aside >= 3.6) {
                boolean shell = aside < 5 || aside > 7.6 || out < 1 || out > 4.6;
                double tall = stands[w < 0 ? 0 : 1] + (stands[w < 0 ? 0 : 1] < high ? 2 * noise.at(x + dx, z + dz, 3, 225) : 0);
                for (int k = 1; k <= tall + 1; k++) {
                    // Hollow, with slits, and merlons on top.
                    if (!shell && k != (int) (high * 0.55) && k != high) continue;
                    if (k == high + 1 && Math.floorMod(dx + dz, 3) == 0) continue;
                    if (Math.abs(aside - 6.3) < 0.5 && k % 6 > 2 && k % 6 < 5) continue;
                    pile.put(x + dx, base + k, z + dz, k == high || k == 1 ? stone.trim : k == high - 2 ? noise.hash(x + dx, z + dz, 226) < 0.15 ? GILT : BLACK : masonry(r));
                }
            } else if (out > 0.8 && out < 4.8) {
                // The arch: whole between two standing towers, else only the stubs that lean on them.
                double curve = top * Math.pow(1 - Math.pow(aside / 3.7, 1.7), 0.62);
                if (!whole && aside < 1.5 + 1.5 * noise.hash(x + dx, z + dz, 227)) continue;
                for (int k = (int) Math.ceil(Math.max(5, curve)); k <= high - 1; k++)
                    pile.put(x + dx, base + k, z + dz, k < curve + 1.2 ? aside < 0.6 ? stone.carved : stone.trim : masonry(r));
            }
        }
    }

    /** The ribs of the vault, that ran up from the rim to a crown over the tear. Built alike, and fallen each in its own way. */
    private void ribs(Pile pile, RandomSource r) {
        // High enough to stand above the woods from some kilometres away.
        int count = 6 + r.nextInt(4), high = 62 + r.nextInt(64);
        double first = r.nextDouble() * 2 * Math.PI, bend = 1.6 + 1.6 * r.nextDouble(), tip = 3.5 + 4 * r.nextDouble(), band = 9 + r.nextInt(9);
        // One course in several is of dark stone with gold in it, the rest of dressed stone.
        int gilt = 3 + r.nextInt(3);
        double[] ends = new double[count], turns = new double[count];
        for (int i = 0; i < count; i++) {
            turns[i] = first + 2 * Math.PI * i / count;
            int lot = r.nextInt(10);
            ends[i] = lot < 5 ? 1 : lot < 9 ? 0.3 + 0.55 * r.nextDouble() : 0.12;
        }
        // One always stands whole, to be seen from afar.
        ends[r.nextInt(count)] = 1;
        for (int i = 0; i < count; i++) rib(pile, r, turns[i], high, bend, tip, band, gilt, ends[i]);
        // Hoops of timber between neighbours, and the crown, where those that carried them still stand.
        double[] hoops = {0.3 + 0.1 * r.nextDouble(), 0.55 + 0.1 * r.nextDouble(), 0.78};
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            double least = Math.min(ends[i], ends[j]);
            for (double hoop : hoops) if (hoop < least) beam(pile, r, turns[i], turns[i] + 2 * Math.PI / count, out(hoop, tip, bend), base + 1 + high * hoop);
            if (least == 1) for (double a = turns[i]; a < turns[i] + 2 * Math.PI / count; a += 0.04)
                pile.ball(x + 0.5 + tip * Math.cos(a), base + 1 + high, z + 0.5 + tip * Math.sin(a), 1.3, r, stone.trim, stone.trim, stone.wall[0]);
        }
    }

    private double out(double t, double tip, double bend) { return radius + 7.2 - (radius + 7.2 - tip) * Math.pow(Math.max(0, t), bend); }

    private void rib(Pile pile, RandomSource r, double turn, int high, double bend, double tip, double band, int gilt, double end) {
        double cos = Math.cos(turn), sin = Math.sin(turn);
        for (double t = -0.05; t <= end; t += 0.4 / high) {
            double u = Math.max(0, t), out = out(u, tip, bend), y = base + 1 + high * t;
            // Square in section, deeper than wide, and stepped in as it climbs.
            double wide = 2.6 - 1.5 * u, deep = 3.5 - 2 * u;
            double course = (high * u) % band;
            boolean broken = end < 1 && t > end - 0.06;
            for (double a = -deep; a <= deep; a += 0.5) for (double w = -wide; w <= wide; w += 0.5) {
                if (broken && noise.at(x + a * 3 + 40 * turn, y * 2 + w * 3, 3, 228) > 6 * (end - t) / 0.12 - 1) continue;
                double o = out + a;
                boolean face = Math.abs(a) > deep - 0.6 || Math.abs(w) > wide - 0.6;
                BlockState of = course < 1 && u > 0.02 ? (int) (high * u / band) % gilt != 1 ? stone.trim : face && r.nextInt(3) == 0 ? GILT : BLACK : masonry(r);
                pile.put((int) Math.floor(x + 0.5 + o * cos - w * sin), (int) Math.floor(y), (int) Math.floor(z + 0.5 + o * sin + w * cos), of);
            }
        }
        if (end == 1) {
            // The gold is still up there for whoever climbs.
            for (int k = 0; k < 4; k++) pile.put((int) Math.floor(x + 0.5 + tip * cos), base + high + 1 + k, (int) Math.floor(z + 0.5 + tip * sin), k < 3 ? stone.trim : GOLD);
            return;
        }
        // Drums of the fallen part lie outside the wall, in the line they came down in.
        double way = turn + 0.9 * (r.nextDouble() - 0.5);
        for (int n = 0, drums = 2 + r.nextInt(4); n < drums; n++) {
            double at = turn + 0.16 + 0.05 * n, d = radius + 7.5 + 0.8 * r.nextDouble(), size = 1.4 + 0.7 * r.nextDouble();
            if (clearOfRamps(at, d) > 6) pile.ball(x + d * Math.cos(at) + 1.5 * n * Math.cos(way) * 0.3, base + 0.6, z + d * Math.sin(at), size, r, stone.wall[0], stone.worn, stone.rubble);
        }
    }

    /** One bay of a timber hoop, sagging where it has rotted, or gone but for its ends. */
    private void beam(Pile pile, RandomSource r, double from, double to, double out, double y) {
        int lot = r.nextInt(5);
        double x0 = x + 0.5 + out * Math.cos(from), z0 = z + 0.5 + out * Math.sin(from), x1 = x + 0.5 + out * Math.cos(to), z1 = z + 0.5 + out * Math.sin(to), length = Math.hypot(x1 - x0, z1 - z0);
        double kept = lot == 0 ? 0 : lot < 3 ? 1 : 0.15 + 0.3 * r.nextDouble(), sag = length * 0.03 * r.nextDouble();
        BlockState log = stone.beam.setValue(RotatedPillarBlock.AXIS, Math.abs(x1 - x0) > Math.abs(z1 - z0) ? Direction.Axis.X : Direction.Axis.Z);
        for (double s = 0; s <= length; s += 0.4) {
            double t = s / length;
            if (Math.min(t, 1 - t) > kept / 2 && kept < 1) continue;
            pile.put((int) Math.floor(x0 + t * (x1 - x0)), (int) Math.floor(y - 4 * sag * t * (1 - t)), (int) Math.floor(z0 + t * (z1 - z0)), log);
        }
    }

    private static final BlockState[][] FRAMES = {{named("light_gray_concrete"), named("stone")}, {named("polished_andesite"), named("andesite")}, {named("gray_concrete"), named("brown_terracotta")}};

    /** The frame of an old world building at the pit's edge, that the sanctuary was built onto: bare floors above, walled up in stone below. */
    private void relic(Pile pile, RandomSource r) {
        double turn = 0;
        for (int n = 0; n < 30; n++) { turn = r.nextDouble() * 2 * Math.PI; if (clearOfRamps(turn, radius) > 24) break; }
        if (clearOfRamps(turn, radius) <= 21) return;
        double cos = Math.cos(turn), sin = Math.sin(turn);
        int floors = 4 + r.nextInt(7), storey = 4 + r.nextInt(2), walled = 2 + r.nextInt(2);
        BlockState[] frame = FRAMES[r.nextInt(FRAMES.length)];
        int foot = base - depth;
        for (int dz = -WIDE; dz <= WIDE; dz++) for (int dx = -WIDE; dx <= WIDE; dx++) {
            double out = dx * cos + dz * sin - radius + 3, w = -dx * sin + dz * cos;
            if (out < 0 || out > 10.5 || Math.abs(w) > 10.5) continue;
            boolean column = (out < 1.5 || out > 9 || Math.abs(out - 5.2) < 0.8) && (Math.abs(w) > 9 || Math.abs(Math.abs(w) - 3.2) < 0.8), edge = out < 1 || out > 9.5 || Math.abs(w) > 9.5;
            // Whole at one side, down to a few storeys at the other.
            double left = floors * (0.35 + 0.65 * noise.even(x + dx, z + dz, 13, 229)) + (column ? 0.7 : 0);
            for (int k = 0; k <= floors * storey; k++) {
                int floor = k / storey, y = base + k;
                if (k > left * storey) break;
                if (column) { pile.put(x + dx, y, z + dz, frame[r.nextInt(5) == 0 ? 1 : 0]); continue; }
                if (k > 0 && k % storey == 0) { if (noise.even(x + dx + 7 * floor, z + dz, 6, 230) > 0.25) pile.put(x + dx, y, z + dz, frame[r.nextInt(4) == 0 ? 1 : 0]); continue; }
                boolean window = Math.abs(Math.abs(w) - 6.2) < 1 && k % storey > 1 || Math.abs(w) < 1 && k % storey > 1 && k % storey < storey - 1;
                if (edge && floor < walled && k > 0 && !window) pile.put(x + dx, y, z + dz, k % storey == storey - 1 ? BLACK : masonry(r));
                else pile.put(x + dx, y, z + dz, k == 0 ? stone.rubble : AIR);
            }
            if (column) for (int y = foot; y < base; y++) if (y > dug(x + dx, z + dz)) pile.put(x + dx, y, z + dz, frame[0]);
        }
    }

    /** Heaps of what has fallen, on the rim and on the treads. */
    private void rubble(Pile pile, RandomSource r) {
        for (int n = 7 + r.nextInt(8); n > 0; n--) {
            double a = r.nextDouble() * 2 * Math.PI, d = FLOOR + 3 + (radius - FLOOR + 1) * r.nextDouble();
            if (clearOfRamps(a, d) < 5) continue;
            int px = (int) (x + d * Math.cos(a)), pz = (int) (z + d * Math.sin(a));
            pile.ball(px, dug(px, pz) + 0.7, pz, 0.9 + 1.1 * r.nextDouble(), r, stone.rubble, stone.worn, stone.wall[0], GRAVEL);
        }
    }

    /** Cold hearths about the tear, each on a carved block. They burn again when Estus is offered. */
    private void hearths(Pile pile, RandomSource r) {
        int count = 3 + r.nextInt(3), y = base - depth;
        double start = r.nextDouble() * 2 * Math.PI, far = FLOOR - 2;
        List<BlockPos> set = new ArrayList<>();
        // Evenly about the floor, except on a ramp's foot or where travellers step out.
        for (int n = 0; n < 40 && set.size() < count; n++) {
            double a = start + n * 2.399963;
            BlockPos at = new BlockPos((int) Math.round(x + far * Math.cos(a)), y + 2, (int) Math.round(z + far * Math.sin(a)));
            if (atRamp(a, far) || at.distSqr(exit().above()) < 10 || set.stream().anyMatch(o -> o.distSqr(at) < 30)) continue;
            set.add(at);
        }
        for (BlockPos at : set) {
            for (int k = 1; k <= 2; k++) for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) pile.put(at.getX() + i, y + k, at.getZ() + j, AIR);
            pile.put(at.getX(), y + 1, at.getZ(), stone.carved);
            pile.put(at.getX(), y + 2, at.getZ(), HEARTH);
        }
    }

    private boolean atRamp(double turn, double d) {
        for (double ramp : ramps) if (Math.abs(Math.sin((turn - ramp) / 2)) * 2 * d < 3) return true;
        return false;
    }

    /** The tear, the pointed arch that framed it, and the black stone that has grown out of the floor around it. */
    private void heart(Pile pile, RandomSource r) {
        int along = axis == Direction.Axis.X ? 1 : 0, across = 1 - along, high = 9 + r.nextInt(5), floor = base - depth;
        double lean = (r.nextDouble() - 0.5) * 3, sway = r.nextDouble() * 6;
        double foot = 5.4 + 0.8 * r.nextDouble(), crown = high + 3.5;
        for (int side = -1; side <= 1; side += 2) {
            double left = r.nextInt(3) > 0 ? 1 : 0.35 + 0.4 * r.nextDouble();
            for (double t = 0; t <= left; t += 0.02) {
                double w = side * foot * Math.pow(1 - Math.pow(t, 2.2), 0.75);
                boolean ring = (int) (t * 9) % 3 == 1;
                pile.ball(x + 0.5 + along * w, floor + 0.5 + crown * t, z + 0.5 + across * w, 1.25 - 0.2 * t, r, ring ? BLACK : stone.trim, ring ? GILT : stone.wall[0], ring ? BLACK : stone.trim);
            }
        }
        for (int n = 9 + r.nextInt(6); n > 0; n--) {
            double w = (r.nextBoolean() ? 1 : -1) * (3 + 3.5 * r.nextDouble()), o = (r.nextDouble() - 0.5) * 4;
            int tall = 1 + r.nextInt(4), px = (int) Math.floor(x + 0.5 + along * w + across * o), pz = (int) Math.floor(z + 0.5 + across * w + along * o);
            for (int k = 1; k <= tall; k++) pile.put(px, floor + k, pz, r.nextInt(4) == 0 ? WEEPING : SHARD);
        }
        BlockState asleep = TearBlock.state(false, axis);
        for (int k = 1; k <= high; k++) {
            double t = (k - 0.4) / high, half = 0.3 + 2 * Math.pow(Math.sin(Math.PI * Math.min(1, t)), 0.9) + 0.2 * Math.sin(k * 0.8 + sway), mid = lean * t + 0.5 * Math.sin(k * 0.9 + sway) * t;
            for (int w = -4; w <= 4; w++) if (Math.abs(w - mid) <= half || k == 1 && w == 0) pile.put(x + along * w, floor + k, z + across * w, asleep);
        }
    }

    /** The dead of that age, who still guard it. Each lot pays out Estus Ash, so nobody has to look elsewhere for an offering. */
    private void guards(RandomSource r) {
        spawners = new ArrayList<>();
        int count = 2 + r.nextInt(2);
        double first = r.nextDouble() * 6;
        for (int i = 0; i < count; i++) {
            double a = first + 2 * Math.PI * i / count, d = FLOOR + 3 + r.nextInt(Math.max(1, radius - FLOOR - 6));
            int px = (int) Math.round(x + d * Math.cos(a)), pz = (int) Math.round(z + d * Math.sin(a));
            CompoundTag tag = StationSpawners.tag(r.nextBoolean() ? "skeleton" : "zombie", 3 + r.nextInt(3), 1 + r.nextInt(2), "elysium_atlas:spawners/gate");
            tag.putString("id", "minecraft:trial_spawner");
            tag.putInt("x", px); tag.putInt("y", dug(px, pz) + 1); tag.putInt("z", pz);
            spawners.add(tag);
        }
    }

    int roof(int px, int pz) { blocks(); return roofs.get(BlockPos.asLong(px, 0, pz)); }
    int top() { blocks(); return highest; }

    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, boolean awake) {
        for (Block b : blocks().getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) {
            BlockState state = !awake ? b.state : b.state.is(TearBlock.TEAR) ? b.state.setValue(TearBlock.OPEN, true) : b.state == HEARTH ? Bonfire.burning(HEARTH) : b.state;
            section.setBlockState(b.x & 15, b.y & 15, b.z & 15, state, false);
            if (b.state == HEARTH) blockEntities.add(campfire(b));
        }
        for (CompoundTag tag : spawners) {
            int px = tag.getIntOr("x", 0), py = tag.getIntOr("y", 0), pz = tag.getIntOr("z", 0);
            if (px >> 4 != cx || py >> 4 != cy || pz >> 4 != cz) continue;
            section.setBlockState(px & 15, py & 15, pz & 15, Blocks.TRIAL_SPAWNER.defaultBlockState(), false);
            blockEntities.add(tag.copy());
        }
    }

    private static CompoundTag campfire(Block b) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:campfire");
        tag.putInt("x", b.x); tag.putInt("y", b.y); tag.putInt("z", b.z);
        return tag;
    }

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level;
        // Thin ribs must still show, single blocks must not swell.
        int need = Math.max(1, v * v * v / 40);
        Map<Integer, int[]> full = new java.util.HashMap<>();
        Map<Integer, BlockState> seen = new java.util.HashMap<>();
        for (List<Block> cube : blocks().values()) for (Block b : cube) {
            int vx = Math.floorDiv(b.x - x0, v), vy = Math.floorDiv(b.y - y0, v), vz = Math.floorDiv(b.z - z0, v);
            if (vx < 0 || vz < 0 || vy < 0 || vx > 15 || vz > 15 || vy >= height || b.y <= dugAt(b) || !b.state.canOcclude()) continue;
            int key = (vy * 16 + vz) * 16 + vx;
            full.computeIfAbsent(key, k -> new int[1])[0]++;
            seen.putIfAbsent(key, b.state);
        }
        full.forEach((key, n) -> { if (n[0] >= need) out.set(key & 15, key >> 8, key >> 4 & 15, seen.get(key)); });
    }

    private int dugAt(Block b) { return distance(b.x, b.z) < LAND ? dug(b.x, b.z) : base; }
}
