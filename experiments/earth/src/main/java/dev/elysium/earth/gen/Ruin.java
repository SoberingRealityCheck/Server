package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** One large ruin of the after age: what it does to the ground, what is built, and the stone it is built of. */
abstract class Ruin {
    /** What the black makes of stone, from walling to trim. */
    protected static final BlockState[] BLACK = {Blocks.DEEPSLATE_BRICKS.defaultBlockState(), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()};
    protected static final BlockState BLACK_WORN = Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState(), BLACK_RUBBLE = Blocks.COBBLED_DEEPSLATE.defaultBlockState(), BLACK_TRIM = Blocks.POLISHED_DEEPSLATE.defaultBlockState();


    /** How far from the middle anything built or cleared can reach. */
    final int wide;
    final int x, z, base;
    /** What became of the place: faded and overgrown, 0, to black and lost, 1. */
    final double gloom;
    protected final long seed;
    protected final Noise noise;
    protected final Decay decay;
    /** Height of the natural ground. */
    protected final DoubleBinaryOperator land;
    protected GateHall.Stone stone;
    private volatile Masonry made;

    /** Whether people still live there, and keep it up. */
    final boolean lived;

    Ruin(int x, int z, int wide, long seed, double gloom, Noise noise, Decay decay, DoubleBinaryOperator land) { this(x, z, wide, seed, gloom, false, noise, decay, land); }

    Ruin(int x, int z, int wide, long seed, double gloom, boolean lived, Noise noise, Decay decay, DoubleBinaryOperator land) {
        this.lived = lived;
        this.x = x; this.z = z; this.wide = wide; this.seed = seed; this.gloom = gloom; this.noise = noise; this.decay = decay;
        this.land = remembered(x, z, wide + 80, land);
        base = (int) Math.round(this.land.applyAsDouble(x, z));
        GateHall.Stone[] of = GateHall.stones(decay);
        stone = of[RandomSource.create(seed).nextInt(of.length)];
    }

    /** Whose it was, and who else laid claim to that land; null where nobody's, or where people knew the place before there were kingdoms. */
    protected Kingdom kingdom, rival;
    /** Built by a kingdom, of its stone and under its flag. */
    <T extends Ruin> T of(Kingdom whose, Kingdom other) {
        if (whose != null) { kingdom = whose; rival = other; stone = whose.stones[RandomSource.create(seed).nextInt(whose.stones.length)]; }
        @SuppressWarnings("unchecked") T self = (T) this;
        return self;
    }
    /** Where its flags stand, by columns of the ground. */
    protected List<int[]> flagged() { return List.of(); }
    /** The kingdom's flags on their poles. Where the dark has come most are gone. Drawn apart, so that nothing else is reshuffled. */
    protected void flags(Masonry pile) {
        // Who holds a ruin flies their own flag over it; the long cloths on its walls stay as they were.
        Kingdom flies = lived ? kingdom : Kingdom.holder(kingdom, rival);
        if (flies == null) return;
        RandomSource r = RandomSource.create(seed ^ 0x464C4147L);
        for (int[] p : flagged()) {
            int pole = 3 + r.nextInt(2), turn = r.nextInt(16), foot = dug(p[0], p[1]);
            boolean gone = r.nextDouble() < (lived ? 0 : 0.15 + 0.7 * gloom);
            BlockState there = pile.get(p[0], foot + 1, p[1]);
            if (there != null) continue;
            if (gone) for (int k = 1; k <= 1 + pole / 2; k++) pile.put(p[0], foot + k, p[1], Blocks.SPRUCE_FENCE.defaultBlockState());
            else Guards.flag(pile, p[0], foot + 1, p[1], pole, flies.colors, turn);
        }
    }
    /**
     * A long cloth in the kingdom's colors, hung down a wall and torn at the hem: what tells from afar whose it was.
     * It hangs where one coming from far out toward the place first meets the wall.
     * @param out which way it looks, in radians @param half half its width
     */
    protected void hang(Masonry pile, RandomSource r, double cx, double cz, double out, int top, double half, int length) {
        boolean gone = r.nextDouble() < (lived ? 0 : 0.1 + 0.6 * gloom);
        double worn = lived ? 0.1 : 0.25 + 0.5 * r.nextDouble();
        if (kingdom == null || gone) return;
        double c = Math.cos(out), s = Math.sin(out), face = -99;
        // As far out as the wall comes anywhere behind its upper edge.
        for (double t = -half; t <= half; t += 0.5) for (double d = 16; d > -16; d -= 0.5)
            if (pile.solid((int) Math.floor(cx + d * c - t * s), top, (int) Math.floor(cz + d * s + t * c))) { face = Math.max(face, d); break; }
        if (face < -90) return;
        java.util.Set<Long> done = new java.util.HashSet<>();
        for (double t = -half; t <= half; t += 0.25) {
            double d = face + 1;
            int px = (int) Math.floor(cx + d * c - t * s), pz = (int) Math.floor(cz + d * s + t * c);
            if (!done.add((long) px << 32 | pz & 0xFFFFFFFFL)) continue;
            double hem = length * (1 - worn * noise.even(px, pz, 3, 781)) - 2 * noise.hash(px, pz, 782);
            for (int k = 0; k < hem; k++) {
                if (pile.get(px, top - k, pz) != null && !pile.get(px, top - k, pz).isAir()) break;
                if (top - k <= dug(px, pz) + 3) break;
                pile.put(px, top - k, pz, named(kingdom.colors.dyed(t / half, (k + 0.5) / length) + "_wool"));
            }
        }
    }
    /** Two to either side of the way up, so far from where one comes. */
    protected List<int[]> beside(double[] from, double[] to, double on, double off) {
        double dx = to[0] - from[0], dz = to[1] - from[1], n = Math.hypot(dx, dz);
        List<int[]> all = new java.util.ArrayList<>();
        for (int side = -1; side <= 1; side += 2) all.add(new int[]{(int) Math.floor(from[0] + (dx * on - side * dz * off) / n), (int) Math.floor(from[1] + (dz * on + side * dx * off) / n)});
        return all;
    }

    /** Built of the same stone as another, from the same quarry. */
    <T extends Ruin> T like(Ruin other) { stone = other.stone; kingdom = other.kingdom; rival = other.rival; @SuppressWarnings("unchecked") T self = (T) this; return self; }

    /** The ground once built on, at a column whose natural height is given. */
    abstract double ground(int px, int pz, double natural);
    /** What the ground is made of, or null where the region's own soil stays. */
    abstract BlockState cover(int px, int pz);
    /** The share of the region's own trees that stand here. */
    abstract double trees(int px, int pz);
    abstract boolean covers(int px, int pz);
    /** The highest it may reach, known without building it. */
    abstract int summit();
    /** What it is like, for those who picture it. */
    abstract String plan();
    /** A place outside from which one would walk up, as x and z, and where one should be able to get to from there: for the walking test. */
    /** How high the sea stands in a column, for one built in it. */
    int sea(int px, int pz) { return Integer.MIN_VALUE; }
    int[] approach() { return new int[]{x, z}; }
    java.util.Map<String, int[]> landmarks() { return java.util.Map.of(); }
    /** Whether something may be set down in the open at a column: off the ways, and in nobody's house. */
    boolean open(int px, int pz) { return true; }
    /** Whether it has shaped the ground of a column. */
    boolean claims(int px, int pz) { return Math.hypot(px - x, pz - z) < wide + 2 && ground(px, pz, 1e6) != 1e6; }
    /** Whether something else built at a place would stand in it or under its walls. */
    boolean within(int px, int pz, int margin) { return Math.hypot(x - px, z - pz) < wide + margin; }
    /** The highest it may reach over a stretch of ground. */
    int summit(int x0, int z0, int x1, int z1) { return summit(); }
    protected abstract Masonry build();
    /** Whether the black has a stone. */
    protected abstract boolean black(int px, int y, int pz);

    protected static BlockState named(String name) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(name)).defaultBlockState();
    }

    /** The natural ground, asked for once at each column: rules here come back to it many times over. */
    protected static DoubleBinaryOperator remembered(int x, int z, int reach, DoubleBinaryOperator land) {
        int side = 2 * reach + 1;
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

    /** What lies in the ground here to be brushed out: a few finds, drawn apart so that nothing else is reshuffled. */
    protected List<Buried> buried() { return List.of(); }
    private volatile List<Buried> finds;
    /** The same, or nothing in a place people knew before there was any of it. */
    final List<Buried> finds(EarthCastles.Free known) {
        List<Buried> all = finds;
        if (all != null) return all;
        all = buried();
        return finds = all.isEmpty() || known.at(x, z, wide) ? List.of() : List.copyOf(all);
    }
    /** Those that can be got at: in the ground or a floor, with nothing over them. */
    final List<Buried> uncovered(EarthCastles.Free known) {
        List<Buried> all = finds(known);
        return all.isEmpty() ? all : all.stream().filter(b -> {
            BlockState in = block(b.x(), b.y(), b.z()), over = block(b.x(), b.y() + 1, b.z());
            return (in == null || in.isSolidRender()) && (over == null || over.isAir() || over.is(Blocks.WATER));
        }).toList();
    }
    private volatile List<Buried> shown;
    /** Those that lie in the turf, where a patch of gravel gives them away. */
    final List<Buried> shown(EarthCastles.Free known) {
        List<Buried> all = shown;
        return all != null ? all : (shown = finds(known).stream().filter(b -> b.y() == dug(b.x(), b.z())).toList());
    }
    private volatile List<Buried> floors;
    /** Those in a floor or deeper down. */
    final List<Buried> floors(EarthCastles.Free known) {
        List<Buried> all = floors;
        return all != null ? all : (floors = uncovered(known).stream().filter(b -> b.y() != dug(b.x(), b.z())).toList());
    }
    /** A shaft or pit that finds lie in, dug and filled again; null where there is none. */
    protected Masonry fill() { return null; }
    private volatile java.util.Optional<Masonry> filled;
    /** The same, left out where there are no finds either. */
    final Masonry filled(EarthCastles.Free known) {
        var made = filled;
        if (made == null) filled = made = finds(known).isEmpty() ? java.util.Optional.empty() : java.util.Optional.ofNullable(fill());
        return made.orElse(null);
    }
    /** How a place ended, by what its finds say: taken by the dark, or left. */
    protected String fate() { return gloom > 0.5 ? "taken" : "left"; }
    /** A find in the ground as dug. */
    protected Buried find(double px, double pz, String table) { int bx = (int) Math.floor(px), bz = (int) Math.floor(pz); return new Buried(bx, dug(bx, bz), bz, table); }

    Masonry blocks() {
        Masonry known = made;
        if (known != null) return known;
        synchronized (this) { return made != null ? made : (made = build()); }
    }

    /** What is built at a place, or null where nothing is. */
    protected BlockState block(int px, int y, int pz) { return blocks().get(px, y, pz); }

    protected int dug(int px, int pz) { return (int) ground(px, pz, land.applyAsDouble(px + 0.5, pz + 0.5)); }

    // Stone --------------------------------------------------------------------------------------

    protected BlockState wall(int px, int y, int pz, int salt) {
        boolean black = black(px, y, pz);
        double streak = noise.hash(px * 3 + salt, pz, 407), speck = noise.hash(px * 17 + y, pz * 5 + y, 408);
        if (streak < 0.13 && noise.hash(px * 31 + y / 5, pz, 409) < 0.6 || speck < 0.05) return black ? BLACK_WORN : stone.worn();
        if (speck > 0.96) return black ? BLACK_RUBBLE : stone.rubble();
        // Blackstone lies in courses among the deepslate, not in specks.
        return black ? BLACK[noise.even(px + pz, y * 2.5, 9, 421) > 0.8 ? 2 : 0] : stone.wall()[(int) (speck * 97) % stone.wall().length];
    }
    protected BlockState worn(int px, int y, int pz) { return black(px, y, pz) ? BLACK_RUBBLE : stone.rubble(); }
    protected BlockState trim(int px, int y, int pz) { return black(px, y, pz) ? BLACK_TRIM : stone.trim(); }

    protected BlockState paving(int px, int pz) { return noise.hash(px, pz, 404) < 0.5 ? stone.rubble() : stone.worn(); }

    protected BlockState slab(int px, int y, int pz) { return (black(px, y, pz) ? Blocks.DEEPSLATE_BRICK_SLAB : Blocks.STONE_BRICK_SLAB).defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM); }

    /** Ivy down the walls and over their heads, as much as the climate allows and the dark has left. */
    protected void ivy(Masonry pile, RandomSource r) {
        double share = (lived ? 0.2 : 1) * (1 - gloom) * Math.clamp(0.35 + decay.climbers() * 0.5 + decay.green() * 0.4 - 0.8 * decay.dust(), 0, 1);
        if (share < 0.08) return;
        List<int[]> edges = new java.util.ArrayList<>();
        pile.each((px, y, pz, state) -> {
            if (!state.isSolidRender() || pile.solid(px, y + 1, pz) || y < base - 30 || noise.even(px + pz * 0.3, pz + y * 0.4, 12, 427) > 0.6 * share || state.is(Blocks.DEEPSLATE_TILES) || state.is(Blocks.CRACKED_DEEPSLATE_TILES) || black(px, y, pz)) return;
            for (Direction to : Direction.Plane.HORIZONTAL) if (!pile.solid(px + to.getStepX(), y, pz + to.getStepZ())) edges.add(new int[]{px, y, pz, to.get3DDataValue()});
        });
        edges.sort(java.util.Comparator.<int[]>comparingInt(e -> e[0]).thenComparingInt(e -> e[1]).thenComparingInt(e -> e[2]).thenComparingInt(e -> e[3]));
        BlockState leaf = (decay.climbers() > 0.4 ? Blocks.AZALEA_LEAVES : Blocks.OAK_LEAVES).defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
        for (int[] e : edges) {
            if (r.nextDouble() > 0.75) continue;
            Direction to = Direction.from3DDataValue(e[3]);
            int px = e[0] + to.getStepX(), pz = e[2] + to.getStepZ(), length = 3 + r.nextInt(6) + (r.nextInt(4) == 0 ? r.nextInt(16) : 0);
            BlockState vine = Blocks.VINE.defaultBlockState().setValue(net.minecraft.world.level.block.VineBlock.getPropertyForFace(to.getOpposite()), true);
            // A thick head of leaves where it has climbed over.
            boolean thick = r.nextInt(3) == 0;
            for (int k = 0; k < length; k++) {
                int y = e[1] - k;
                BlockState there = pile.get(px, y, pz);
                if (there != null && !there.isAir() || y <= dug(px, pz) || !pile.solid(e[0], y, e[2])) break;
                pile.put(px, y, pz, thick && k < 1 + length / 4 ? leaf : vine);
            }
        }
    }

    protected void chest(Masonry pile, RandomSource r, int px, int y, int pz, String table) { store(pile, r, px, y, pz, Blocks.CHEST.defaultBlockState(), "chest", "elysium_atlas:chests/court/" + table); }

    /** A chest or barrel with something in it. */
    protected void store(Masonry pile, RandomSource r, int px, int y, int pz, BlockState box, String kind, String table) {
        pile.put(px, y, pz, box);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:" + kind);
        tag.putString("LootTable", table);
        tag.putLong("LootTableSeed", r.nextLong());
        pile.tag(px, y, pz, tag);
    }

    protected void dead(Masonry pile, RandomSource r, int px, int y, int pz, String mob) {
        Kingdom holds = Kingdom.holder(kingdom, rival);
        if (holds != null) { holds.guards(pile, r, px, y, pz, mob.equals("skeleton")); return; }
        CompoundTag tag = dev.elysium.atlas.site.StationSpawners.tag(mob, 4 + r.nextInt(4), 2 + r.nextInt(2), "elysium_atlas:spawners/gate");
        tag.putString("id", "minecraft:trial_spawner");
        pile.put(px, y, pz, Blocks.TRIAL_SPAWNER.defaultBlockState());
        pile.tag(px, y, pz, tag);
    }

    /** Someone, or some animal, who lives there: set down when the place is first made, and from then on their own. */
    protected static CompoundTag being(String kind, RandomSource r) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:" + kind);
        net.minecraft.nbt.ListTag turn = new net.minecraft.nbt.ListTag();
        turn.add(net.minecraft.nbt.FloatTag.valueOf(360 * r.nextFloat())); turn.add(net.minecraft.nbt.FloatTag.valueOf(0));
        tag.put("Rotation", turn);
        return tag;
    }

    // Into the world -----------------------------------------------------------------------------

    int roof(int px, int pz) { return blocks().roof(px, pz); }
    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) { blocks().place(section, cx, cy, cz, blockEntities); }
    void beings(int cx, int cy, int cz, List<CompoundTag> entities) { if (lived) blocks().beings(cx, cy, cz, entities); }
    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) { blocks().far(level, x0, y0, z0, height, out); }
}
