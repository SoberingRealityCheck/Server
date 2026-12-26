package dev.elysium.earth.gen;

import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.gate.TearBlock;
import dev.elysium.atlas.site.StationSpawners;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A containment hall that the old world built around a tear, long after both were left alone: a stepped pit with ramps
 * down into it, what stands of a ring wall, high ribs that lean in over the middle, cooling rods, cable runs to the
 * machine that held the tear, and ground about it where nothing much grows. Everything is drawn by the seed: how wide and
 * deep, how many ribs and how high, which have snapped, where the wall is gone and which way the tear stands.
 */
final class GateHall {
    /** The pit with its level rim, the ground that slopes back to the land's own, and the dead ground around. */
    static final int LAND = 42, SKIRT = 34, DEAD = 380;
    /** Blocks from the middle that anything built can reach. */
    static final int WIDE = 48;
    private static final int FLOOR = 9, TREADS = 4;

    private static final BlockState TILES = Blocks.DEEPSLATE_TILES.defaultBlockState(), CRACKED = Blocks.CRACKED_DEEPSLATE_TILES.defaultBlockState(),
            PLATE = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), COBBLED = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), BLACK = Blocks.POLISHED_BLACKSTONE.defaultBlockState(),
            COPPER = named("waxed_oxidized_cut_copper"), GRATE = named("waxed_oxidized_copper_grate"),
            ROD = named("waxed_oxidized_lightning_rod"), TUFF = Blocks.TUFF.defaultBlockState(), GRAVEL = Blocks.GRAVEL.defaultBlockState(),
            DIRT = Blocks.COARSE_DIRT.defaultBlockState(), SOUL = Blocks.SOUL_SOIL.defaultBlockState(), SHARD = Blocks.OBSIDIAN.defaultBlockState(), WEEPING = Blocks.CRYING_OBSIDIAN.defaultBlockState();

    /** The copper family has no constants of its own. */
    private static BlockState named(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }

    final int x, z, base;
    private final int radius, depth;
    private final double[] ramps;
    private final long seed;
    private final Noise noise;
    private final Direction.Axis axis;
    private final BlockPos tear;

    private record Block(int x, int y, int z, BlockState state) {}
    /** The road that branches off a highway to the hall: its middle line every few blocks, as x height z; empty where no highway is near. */
    private final double[][] spur;
    private static final double SPUR = 2.8, SPUR_BANK = 6;
    private int west = Integer.MAX_VALUE, east = Integer.MIN_VALUE, north = Integer.MAX_VALUE, south = Integer.MIN_VALUE;
    private volatile Map<Long, List<Block>> cubes;
    private List<CompoundTag> spawners;
    private Long2IntOpenHashMap roofs;
    private int highest;

    /** @param road the nearest place on a highway as x z, or null
     *  @param land height of the natural ground */
    GateHall(Gates.Gate gate, int x, int z, int base, long seed, Noise noise, double[] road, DoubleBinaryOperator land) {
        this.x = x; this.z = z; this.base = base; this.seed = seed; this.noise = noise;
        RandomSource r = RandomSource.create(seed);
        radius = 26 + r.nextInt(8);
        depth = 12 + r.nextInt(radius - FLOOR - 11);
        ramps = new double[2 + r.nextInt(2)];
        double first = road != null ? Math.atan2(road[1] - z, road[0] - x) : r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < ramps.length; i++) ramps[i] = first + 2 * Math.PI * (i + (i == 0 && road != null ? 0 : 0.5 * (r.nextDouble() - 0.5))) / ramps.length;
        axis = r.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z;
        tear = new BlockPos(x, base - depth + 1, z);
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
        if (d < radius + 3) return mix < 0.22 ? CRACKED : mix < 0.45 ? TILES : mix < 0.62 ? COBBLED : mix < 0.8 ? TUFF : GRAVEL;
        double[] way = onSpur(px, pz);
        if (way != null && way[0] < SPUR) {
            // The line that fed the machine still lies in the paving.
            if (way[0] < 0.5 && noise.even(px, pz, 14, 218) < 0.85) return noise.even(px, pz, 7, 221) < 0.3 ? COPPER : BLACK;
            if (way[0] < SPUR - 1.1 * noise.even(px, pz, 11, 219)) return mix < 0.3 ? CRACKED : mix < 0.6 ? TILES : mix < 0.85 ? COBBLED : GRAVEL;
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

    private Map<Long, List<Block>> blocks() {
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
        wall(pile, r);
        int count = 5 + r.nextInt(4);
        double first = r.nextDouble() * 2 * Math.PI;
        for (int i = 0; i < count; i++) {
            double turn = first + 2 * Math.PI * (i + 0.35 * (r.nextDouble() - 0.5)) / count;
            rib(pile, r, turn);
            cable(pile, r, turn);
        }
        rods(pile, r);
        heart(pile, r);
        guards(r);

        Map<Long, List<Block>> made = new java.util.HashMap<>();
        Long2IntOpenHashMap top = new Long2IntOpenHashMap();
        top.defaultReturnValue(Built.NOTHING);
        int high = base;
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

    /** What is left of a ring wall on the rim: high in places, knee high in others, gone at the ramps. */
    private void wall(Pile pile, RandomSource r) {
        int high = 5 + r.nextInt(4);
        for (int dz = -radius - 6; dz <= radius + 6; dz++) for (int dx = -radius - 6; dx <= radius + 6; dx++) {
            double d = Math.hypot(dx, dz);
            if (d < radius + 2 || d > radius + 4.4) continue;
            double turn = Math.atan2(dz, dx);
            boolean way = false;
            for (double ramp : ramps) way |= Math.abs(Math.sin((turn - ramp) / 2)) * 2 * d < 6;
            double left = 1.6 * noise.even(x + dx, z + dz, 15, 215) - 0.45 + 0.12 * noise.at(x + dx, z + dz, 3, 216);
            int up = way ? 0 : (int) Math.round(high * Math.min(1, left));
            for (int k = 1; k <= up; k++)
                pile.put(x + dx, base + k, z + dz, k == high ? BLACK : k == 3 && d > radius + 3.4 ? COPPER : r.nextInt(5) == 0 ? CRACKED : k % 4 == 0 ? PLATE : TILES);
        }
    }

    /** A curved arm from the rim up and in over the pit. Some have snapped, and the rest of those lies on the ground. */
    private void rib(Pile pile, RandomSource r, double turn) {
        // High enough to stand above the woods from some kilometres away.
        double foot = radius + 7.5, tip = 5 + r.nextInt(8), high = 62 + r.nextInt(64), bend = 1.8 + r.nextDouble(), twist = (r.nextDouble() - 0.5) * 0.35;
        double[] collars = new double[1 + r.nextInt(3)];
        for (int i = 0; i < collars.length; i++) collars[i] = 0.12 + 0.8 * r.nextDouble();
        double end = r.nextInt(3) == 0 ? 0.3 + 0.4 * r.nextDouble() : 1;
        for (double t = -0.05; t <= end; t += 0.007) {
            double u = Math.max(0, t), out = foot - (foot - tip) * Math.pow(u, bend), a = turn + twist * u;
            double thick = 3.7 - 2.2 * u - (end < 1 && t > end - 0.05 ? 0.6 * r.nextDouble() : 0);
            pile.ball(x + 0.5 + out * Math.cos(a), base + 1 + high * t, z + 0.5 + out * Math.sin(a), thick, r, TILES, TILES, PLATE, CRACKED, BLACK);
            // A few collars, and streaks where the plating has come away from the pipes beneath.
            boolean collar = false;
            for (double c : collars) collar |= Math.abs(u - c) < 0.006;
            if (!collar && noise.at(u * 60 + 40 * turn, 9 * turn, 5, 217) > 0.55)
                pile.ball(x + 0.5 + (out - thick * 0.6) * Math.cos(a), base + 1 + high * t, z + 0.5 + (out - thick * 0.6) * Math.sin(a), 0.8, r, COPPER, GRATE);
            if (collar) pile.ball(x + 0.5 + out * Math.cos(a), base + 1 + high * t, z + 0.5 + out * Math.sin(a), thick + 0.35, r, COPPER);
        }
        if (end == 1) return;
        // Where the broken part came down, outside the wall.
        double at = turn + 0.25 + 0.2 * r.nextDouble(), way = at + 1.2 + 0.7 * r.nextDouble();
        int length = 7 + r.nextInt(7);
        double px = x + (radius + 7) * Math.cos(at), pz = z + (radius + 7) * Math.sin(at);
        for (double s = 0; s < length; s += 0.5) {
            double qx = px + s * Math.cos(way), qz = pz + s * Math.sin(way);
            if (Math.hypot(qx - x, qz - z) < LAND - 1.5) pile.ball(qx, base + 1.2, qz, 1.5 - 0.06 * s, r, TILES, CRACKED, PLATE);
        }
    }

    /** From a rib's foot down over the treads to the middle, wandering, with pieces missing. */
    private void cable(Pile pile, RandomSource r, double turn) {
        double sway = r.nextDouble() * 6, wide = 0.05 + 0.1 * r.nextDouble();
        int before = Integer.MIN_VALUE, gap = 0;
        for (double d = radius + 5; d > 3.5; d -= 0.4) {
            double a = turn + wide * Math.sin(d / 4 + sway);
            int px = (int) Math.floor(x + 0.5 + d * Math.cos(a)), pz = (int) Math.floor(z + 0.5 + d * Math.sin(a)), y = dug(px, pz);
            if (gap-- > 0) continue;
            if (r.nextInt(45) == 0) gap = 6;
            // Hangs down the face of a tread.
            for (int k = Math.min(y, before); k <= (before == Integer.MIN_VALUE ? y : Math.max(y, before)); k++) if (k >= y) pile.put(px, k, pz, k == y ? GRATE : COPPER);
            before = y;
        }
    }

    /** Cooling rods in stands about the floor, some fallen away. */
    private void rods(Pile pile, RandomSource r) {
        int count = 7 + r.nextInt(6);
        double first = r.nextDouble() * 6;
        for (int i = 0; i < count; i++) {
            if (r.nextInt(5) == 0) continue;
            double a = first + 2 * Math.PI * i / count;
            int px = (int) Math.round(x + (FLOOR - 1.3) * Math.cos(a)), pz = (int) Math.round(z + (FLOOR - 1.3) * Math.sin(a)), y = base - depth;
            // The way in and the place where travellers step out stay free.
            if (exit().distToCenterSqr(px, exit().getY(), pz) < 9 || atRamp(a, FLOOR)) continue;
            int tall = 3 + r.nextInt(6);
            pile.put(px, y + 1, pz, COPPER);
            for (int k = 2; k <= tall; k++) pile.put(px, y + k, pz, ROD);
        }
    }

    private boolean atRamp(double turn, double d) {
        for (double ramp : ramps) if (Math.abs(Math.sin((turn - ramp) / 2)) * 2 * d < 3) return true;
        return false;
    }

    /** The tear, the broken ring that held it, and the black stone that has grown out of the floor around it. */
    private void heart(Pile pile, RandomSource r) {
        int along = axis == Direction.Axis.X ? 1 : 0, across = 1 - along, high = 9 + r.nextInt(5), floor = base - depth;
        double lean = (r.nextDouble() - 0.5) * 3, sway = r.nextDouble() * 6;
        double middle = high / 2.0 + 0.5, ring = middle + 2.6, from = r.nextDouble() * 6, open = 1.2 + 1.4 * r.nextDouble();
        for (double a = 0; a < 2 * Math.PI - open; a += 0.05) {
            double w = ring * Math.cos(from + a), y = middle + ring * Math.sin(from + a);
            if (y < -0.5) continue;
            pile.ball(x + 0.5 + along * w, floor + 0.5 + y, z + 0.5 + across * w, 1.05, r, PLATE, TILES, BLACK, (int) (a * 4) % 3 == 0 ? COPPER : CRACKED);
        }
        for (int n = 9 + r.nextInt(6); n > 0; n--) {
            double w = (r.nextBoolean() ? 1 : -1) * (3 + 3.5 * r.nextDouble()), o = (r.nextDouble() - 0.5) * 4;
            int tall = 1 + r.nextInt(4), px = (int) Math.floor(x + 0.5 + along * w + across * o), pz = (int) Math.floor(z + 0.5 + across * w + along * o);
            for (int k = 1; k <= tall; k++) pile.put(px, floor + k, pz, r.nextInt(4) == 0 ? WEEPING : SHARD);
        }
        BlockState asleep = TearBlock.state(false, axis);
        for (int k = 1; k <= high; k++) {
            double t = (k - 0.4) / high, half = 0.4 + 1.9 * Math.pow(Math.sin(Math.PI * Math.min(1, t)), 0.8) + 0.35 * Math.sin(k * 1.7 + sway), mid = lean * t + 0.5 * Math.sin(k * 0.9 + sway) * t;
            for (int w = -4; w <= 4; w++) if (Math.abs(w - mid) <= half || k == 1 && w == 0) pile.put(x + along * w, floor + k, z + across * w, asleep);
        }
    }

    /** What still guards it. Each pays out a part of the old world, so nobody has to look elsewhere for the first one. */
    private void guards(RandomSource r) {
        spawners = new ArrayList<>();
        int count = 2 + r.nextInt(2);
        double first = r.nextDouble() * 6;
        for (int i = 0; i < count; i++) {
            double a = first + 2 * Math.PI * i / count, d = FLOOR + 3 + r.nextInt(Math.max(1, radius - FLOOR - 6));
            int px = (int) Math.round(x + d * Math.cos(a)), pz = (int) Math.round(z + d * Math.sin(a));
            CompoundTag tag = StationSpawners.tag(r.nextInt(3) == 0 ? "drone" : r.nextBoolean() ? "skeleton" : "zombie", 3 + r.nextInt(3), 1 + r.nextInt(2), "elysium_atlas:spawners/gate");
            tag.putString("id", "minecraft:trial_spawner");
            tag.putInt("x", px); tag.putInt("y", dug(px, pz) + 1); tag.putInt("z", pz);
            spawners.add(tag);
        }
    }

    int roof(int px, int pz) { blocks(); return roofs.get(BlockPos.asLong(px, 0, pz)); }
    int top() { blocks(); return highest; }

    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, boolean awake) {
        for (Block b : blocks().getOrDefault(BlockPos.asLong(cx, cy, cz), List.of()))
            section.setBlockState(b.x & 15, b.y & 15, b.z & 15, awake && b.state.is(TearBlock.TEAR) ? b.state.setValue(TearBlock.OPEN, true) : b.state, false);
        for (CompoundTag tag : spawners) {
            int px = tag.getIntOr("x", 0), py = tag.getIntOr("y", 0), pz = tag.getIntOr("z", 0);
            if (px >> 4 != cx || py >> 4 != cy || pz >> 4 != cz) continue;
            section.setBlockState(px & 15, py & 15, pz & 15, Blocks.TRIAL_SPAWNER.defaultBlockState(), false);
            blockEntities.add(tag.copy());
        }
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
