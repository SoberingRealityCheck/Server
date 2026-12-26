package io.github.pirut.chunks3test.cubic;

import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import io.github.pirut.chunks3.gen.HighlandsGenerator;
import io.github.pirut.chunks3test.Engine;
import io.github.pirut.chunks3test.TestMod;
import java.nio.file.Files;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;

public final class CubicEngine implements Engine {
    @Override public void register() {
        // Elevation tiles in config/teton_tiles, or -Dteton.tiles=<folder>, swap the test terrain for the Grand Teton.
        // -Dchunks3test.generator=<class> takes another mod's generator, from its static create(ServerLevel, Path).
        Cubic.register(TestMod.DIMENSION, (level, folder) -> {
            String other = System.getProperty("chunks3test.generator");
            if (other != null) try {
                return (io.github.pirut.chunks3.gen.CubeGenerator) Class.forName(other)
                        .getMethod("create", ServerLevel.class, java.nio.file.Path.class).invoke(null, level, folder);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("cannot make generator " + other, failure);
            }
            var biomes = level.registryAccess().lookupOrThrow(Registries.BIOME);
            return System.getProperty("teton.tiles") != null
                    || Files.isDirectory(FabricLoader.getInstance().getConfigDir().resolve("teton_tiles")) ? new TetonGenerator(level.getSeed(), biomes)
                    : new HighlandsGenerator(level.getSeed(), biomes);
        });
    }

    private static ServerCubeWorld world(ServerLevel level) {
        if (CubicLevel.of(level) instanceof ServerCubeWorld cubes) return cubes;
        throw new IllegalStateException(level.dimension().identifier() + " has no cube world");
    }

    @Override public boolean active() { return true; }
    @Override public int surfaceY(ServerLevel level, int x, int z) { return world(level).generator().surfaceY(x, z); }
    @Override public void loadAround(ServerLevel level, BlockPos pos) { world(level).loadAround(pos); }
    @Override public String describe(ServerLevel level) { return world(level).describe(); }
    @Override public int loadedCubes(ServerLevel level) { return world(level).loadedCubes(); }

    @Override public boolean clientHasCube(BlockPos pos) {
        ClientCubeWorld world = ClientCubeWorld.current();
        return world != null && world.cubeAtBlock(pos.getX(), pos.getY(), pos.getZ()) != null;
    }

    @Override public int clientPending() {
        ClientCubeWorld world = ClientCubeWorld.current();
        return world == null ? 1 : world.renderer().pendingCount();
    }

    @Override public String clientProgress() {
        ClientCubeWorld world = ClientCubeWorld.current();
        if (world == null) return "no client cube world";
        return "cubes " + world.loadedCubes() + " meshes " + world.renderer().meshCount()
                + " far " + world.far().drawnCount() + "/" + world.far().columnCount();
    }
}
