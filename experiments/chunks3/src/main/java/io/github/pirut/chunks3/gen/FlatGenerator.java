package io.github.pirut.chunks3.gen;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

/**
 * The chunk generator that features placed outside a vanilla chunk are handed. Placement asks it for the build limits
 * and for each biome's list of features; it makes no terrain.
 */
final class FlatGenerator extends ChunkGenerator {
    static final int MIN_Y = -1024, HEIGHT = 2048, SEA = 63;

    FlatGenerator(Holder<Biome> biome) {
        super(new BiomeSource() {
            @Override protected MapCodec<? extends BiomeSource> codec() { throw new UnsupportedOperationException("feature frame"); }
            @Override protected Stream<Holder<Biome>> collectPossibleBiomes() { return Stream.of(biome); }
            @Override public Holder<Biome> getNoiseBiome(int qx, int qy, int qz, Climate.Sampler sampler) { return biome; }
        });
    }

    @Override public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heights, RandomState random) { return 0; }
    @Override public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heights, RandomState random) { return new NoiseColumn(MIN_Y, new BlockState[0]); }
    @Override public int getSeaLevel() { return SEA; }
    @Override public int getMinY() { return MIN_Y; }
    @Override public int getGenDepth() { return HEIGHT; }
    @Override protected MapCodec<? extends ChunkGenerator> codec() { throw new UnsupportedOperationException("feature frame"); }
    @Override public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes, StructureManager structures, ChunkAccess chunk) {}
    @Override public void buildSurface(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk) {}
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk) {
        return CompletableFuture.completedFuture(chunk);
    }
    @Override public void addDebugScreenInfo(List<String> info, RandomState random, BlockPos pos) {}
}
