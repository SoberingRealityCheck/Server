package io.github.pirut.chunks3.gen;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.mc.Nbt;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * The plants, boulders and snow each biome lists as features, placed by the game's own code. A chunk column's features
 * run once, on the bare terrain, in a {@link StructureLevel} whose ground stands near Y 64, and what they write is kept
 * per cube. A cube then takes what its own column and the eight around it wrote, so the order cubes are made in does not
 * matter. Trees a generator places itself are already in the cube, and nothing here cuts into them.
 *
 * <p>Features placed at a range of heights are left out: those are ores, cave growth and springs, which
 * {@link Underground} makes.
 */
final class FeaturePlants {
    /** Room kept above the ground for what features grow. */
    static final int TALLEST = 24;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState();
    private static final GenerationStep.Decoration[] STEPS = {GenerationStep.Decoration.LOCAL_MODIFICATIONS,
            GenerationStep.Decoration.VEGETAL_DECORATION, GenerationStep.Decoration.TOP_LAYER_MODIFICATION};
    private static final int KEPT = 4096;

    private record Patch(short[] at, BlockState[] states, List<CompoundTag> blockEntities, List<CompoundTag> entities) {}

    private final ServerLevel level;
    private final VanillaStructures.Host host;
    private final long seed;
    private final FlatGenerator generator;
    private final ConcurrentHashMap<Holder<Biome>, List<List<Holder<PlacedFeature>>>> lists = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, CompletableFuture<Long2ObjectOpenHashMap<Patch>>> columns = new ConcurrentHashMap<>();
    private final Set<PlacedFeature> failed = ConcurrentHashMap.newKeySet();

    FeaturePlants(ServerLevel level, VanillaStructures.Host host, Holder<Biome> anywhere, long seed) {
        this.level = level;
        this.host = host;
        this.seed = seed;
        generator = new FlatGenerator(anywhere);
    }

    /** Adds to a cube, already holding its terrain and trees, whatever features wrote in it. */
    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int y0 = cy << 4, ground = host.ground((cx << 4) + 8, (cz << 4) + 8);
        // Far from any ground these columns could have; cliffs of 200 blocks within a column are allowed for.
        if (y0 > ground + 256 || y0 + 15 < ground - 256) return;
        long key = SectionPos.asLong(cx, cy, cz);
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Patch patch = column(cx + dx, cz + dz).get(key);
            if (patch == null) continue;
            Set<Integer> skipped = new java.util.HashSet<>();
            for (int i = 0; i < patch.at.length; i++) {
                int at = patch.at[i], x = at & 15, y = at >> 8 & 15, z = at >> 4 & 15;
                BlockState old = section.getBlockState(x, y, z), state = patch.states[i];
                if (keeps(old, state)) skipped.add(at);
                else section.setBlockState(x, y, z, state, false);
            }
            for (CompoundTag tag : patch.blockEntities)
                if (!skipped.contains((Nbt.getInt(tag, "y") & 15) << 8 | (Nbt.getInt(tag, "z") & 15) << 4 | Nbt.getInt(tag, "x") & 15)) blockEntities.add(tag.copy());
            for (CompoundTag tag : patch.entities) entities.add(tag.copy());
        }
    }

    /** Trees stay whole, and small plants and leaves only fill open space: of two plants in one place the first stays. */
    private static boolean keeps(BlockState old, BlockState state) {
        if (old.isAir()) return false;
        if (old.is(BlockTags.LOGS) || old.getBlock() instanceof LeavesBlock) return true;
        boolean solid = state.isSolidRender() || state.is(BlockTags.LOGS);
        if (solid || state.isAir()) return false;
        // Leaves and cacti push grass aside. What is only water, or thin snow, is open space for all.
        return state.blocksMotion() ? old.isSolidRender() : !old.liquid() && !old.is(Blocks.SNOW);
    }

    private Long2ObjectOpenHashMap<Patch> column(int cx, int cz) {
        long key = HashCommon.mix((long) cx << 32 | cz & 0xFFFFFFFFL);
        CompletableFuture<Long2ObjectOpenHashMap<Patch>> future = columns.get(key);
        if (future == null) {
            CompletableFuture<Long2ObjectOpenHashMap<Patch>> mine = new CompletableFuture<>();
            if (columns.size() > KEPT) columns.values().removeIf(CompletableFuture::isDone);
            future = columns.putIfAbsent(key, mine);
            if (future == null) {
                future = mine;
                try {
                    mine.complete(build(cx, cz));
                } catch (Throwable failure) {
                    // Missing elevation, say: the cube is asked for again later, so this column must be too.
                    columns.remove(key, mine);
                    mine.completeExceptionally(failure);
                    throw failure;
                }
            }
        }
        return future.join();
    }

    /** What a biome's features are in each of {@link #STEPS}, less those placed at a range of heights. */
    private List<List<Holder<PlacedFeature>>> features(Holder<Biome> biome) {
        return lists.computeIfAbsent(biome, b -> {
            var steps = b.value().getGenerationSettings().features();
            List<List<Holder<PlacedFeature>>> kept = new ArrayList<>();
            for (GenerationStep.Decoration step : STEPS) {
                List<Holder<PlacedFeature>> of = new ArrayList<>();
                if (steps.size() > step.ordinal()) for (Holder<PlacedFeature> feature : steps.get(step.ordinal()))
                    if (feature.value().placement().stream().noneMatch(HeightRangePlacement.class::isInstance) && !host.plantsItself(feature)) of.add(feature);
                kept.add(of);
            }
            return kept;
        });
    }

    private Long2ObjectOpenHashMap<Patch> build(int cx, int cz) {
        int x0 = cx << 4, z0 = cz << 4, middle = host.ground(x0 + 8, z0 + 8);
        int shift = (middle & ~15) - 64;
        long base = HashCommon.mix(seed ^ x0 * 0x9E3779B97F4A7C15L ^ z0 * 0xC2B2AE3D27D4EB4FL);
        StructureLevel world = new StructureLevel(level, new Bare(), shift, FlatGenerator.MIN_Y, FlatGenerator.HEIGHT, FlatGenerator.SEA,
                new BlockPos(x0, middle, z0), CubeWorld.MIN_Y, seed, RandomSource.create(base));
        Set<Holder<Biome>> biomes = new LinkedHashSet<>();
        for (int i = 0; i < 16; i++) {
            int x = x0 + (i & 3) * 4 + 1, z = z0 + (i >> 2) * 4 + 1;
            biomes.add(host.biome(x, host.ground(x, z), z));
        }
        for (int step = 0; step < STEPS.length; step++) {
            Set<Holder<PlacedFeature>> run = new LinkedHashSet<>();
            for (Holder<Biome> biome : biomes) run.addAll(features(biome).get(step));
            for (Holder<PlacedFeature> feature : run) {
                if (!host.allows(feature, cx, cz)) continue;
                int name = feature.unwrapKey().map(k -> k.identifier().hashCode()).orElse(0);
                RandomSource random = new XoroshiroRandomSource(HashCommon.mix(base + name * 0x632BE59BD9B4E019L + step));
                try {
                    feature.value().placeWithBiomeCheck(world, generator, random, new BlockPos(x0, FlatGenerator.MIN_Y, z0));
                } catch (RuntimeException failure) {
                    if (host.missingData(failure)) throw failure;
                    if (failed.add(feature.value())) Cubic.LOGGER.warn("Feature {} failed at column {}, {}", feature.unwrapKey().orElse(null), cx, cz, failure);
                }
            }
        }
        world.postProcessAll();
        return patches(world, cx, cz);
    }

    /** What was written, by cube; writes past the neighbouring columns are dropped, as no cube there would look. */
    private Long2ObjectOpenHashMap<Patch> patches(StructureLevel world, int cx, int cz) {
        Long2ObjectOpenHashMap<Patch> made = new Long2ObjectOpenHashMap<>();
        Long2ObjectOpenHashMap<ShortArrayList> at = new Long2ObjectOpenHashMap<>();
        Long2ObjectOpenHashMap<List<BlockState>> states = new Long2ObjectOpenHashMap<>();
        LongOpenHashSet uprooted = uprooted(world);
        for (var entry : world.blocks.long2ObjectEntrySet()) {
            if (!host.grows(entry.getValue()) || uprooted.contains(entry.getLongKey())) continue;
            BlockPos real = world.at(entry.getLongKey());
            int x = real.getX(), y = real.getY(), z = real.getZ();
            if (!CubeWorld.inRange(y) || Math.abs((x >> 4) - cx) > 1 || Math.abs((z >> 4) - cz) > 1) continue;
            long cube = SectionPos.asLong(x >> 4, y >> 4, z >> 4);
            at.computeIfAbsent(cube, k -> new ShortArrayList()).add((short) ((y & 15) << 8 | (z & 15) << 4 | x & 15));
            states.computeIfAbsent(cube, k -> new ArrayList<>()).add(entry.getValue());
        }
        for (var entry : at.long2ObjectEntrySet())
            made.put(entry.getLongKey(), new Patch(entry.getValue().toShortArray(), states.get(entry.getLongKey()).toArray(BlockState[]::new), new ArrayList<>(), new ArrayList<>()));
        for (CompoundTag tag : world.blockEntityTags()) {
            Patch patch = made.get(SectionPos.asLong(Nbt.getInt(tag, "x") >> 4, Nbt.getInt(tag, "y") >> 4, Nbt.getInt(tag, "z") >> 4));
            if (patch != null) patch.blockEntities.add(tag);
        }
        return made;
    }

    private static boolean woody(BlockState state) { return state.is(BlockTags.LOGS) || state.getBlock() instanceof LeavesBlock; }

    /** The shrubs with wood where a structure cuts the ground away, whole: they would be left in the air. {@link Trees#place} leaves trees out there too. */
    private LongOpenHashSet uprooted(StructureLevel world) {
        LongOpenHashSet out = new LongOpenHashSet();
        LongArrayList open = new LongArrayList();
        for (var entry : world.blocks.long2ObjectEntrySet()) {
            if (!entry.getValue().is(BlockTags.LOGS)) continue;
            BlockPos real = world.at(entry.getLongKey());
            if (host.cleared(real.getX(), real.getZ()) && out.add(entry.getLongKey())) open.add(entry.getLongKey());
        }
        while (!open.isEmpty()) {
            BlockPos at = world.at(open.removeLong(open.size() - 1));
            for (int i = 0; i < 27; i++) {
                long next = world.key(at.getX() + i % 3 - 1, at.getY() + i / 3 % 3 - 1, at.getZ() + i / 9 - 1);
                BlockState state = world.blocks.get(next);
                if (state != null && woody(state) && out.add(next)) open.add(next);
            }
        }
        return out;
    }

    /** The terrain without caves, which open only under bare rock. */
    private final class Bare implements StructureLevel.Terrain {
        @Override public BlockState block(int x, int y, int z) {
            int ground = host.ground(x, z);
            if (y <= ground) return host.fill(x, y, z, ground - y);
            return y <= host.water(x, z) ? WATER : AIR;
        }
        @Override public int ground(int x, int z) { return host.ground(x, z); }
        @Override public int water(int x, int z) { return host.water(x, z); }
        @Override public Holder<Biome> biome(int x, int y, int z) { return host.biome(x, Math.max(y, host.ground(x, z)), z); }
    }
}
