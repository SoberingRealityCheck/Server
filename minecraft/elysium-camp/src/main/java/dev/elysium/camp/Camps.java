package dev.elysium.camp;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Sees to it that the world's spawn point has its camp, including one an operator moves later. */
final class Camps {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_camp");
    /** A camp this close to a spawn point serves it. */
    private static final int SERVES = 48;
    /** Ground about the spawn point that must be loaded before a site is chosen: sites, and the trees to match. */
    private static final int REACH = 32;
    private static final boolean CUBIC = FabricLoader.getInstance().isModLoaded("chunks3");
    private static int failures;

    private Camps() {}

    static void tick(MinecraftServer server) {
        if (server.getTickCount() % 10 != 0 || failures >= 5) return;
        ServerLevel level = server.overworld();
        BlockPos spawn = level.getRespawnData().pos();
        Record record = Record.of(server);
        if (record.covered(spawn, SERVES)) return;
        try {
            if (!loaded(level, spawn)) return;
            // The same world and spawn point always get the same camp.
            RandomSource random = RandomSource.create(level.getSeed() * 31 + spawn.asLong() * 0x9E3779B97F4A7C15L);
            BlockPos at = Camp.build(level, spawn, random);
            record.built(spawn, at);
            if (at == null) LOG.warn("No dry ground for a camp about the spawn point {}", spawn.toShortString());
            else LOG.info("Surveyor's camp at {} for the spawn point {}", at.toShortString(), spawn.toShortString());
        } catch (RuntimeException failure) {
            failures++;
            LOG.error("Could not build the camp at {}", spawn.toShortString(), failure);
        }
    }

    /** Asks for the land about a place without stopping the server; true once all of it is here. */
    private static boolean loaded(ServerLevel level, BlockPos spawn) {
        boolean ready = true;
        for (int dx = -REACH; dx <= REACH; dx += REACH)
            for (int dz = -REACH; dz <= REACH; dz += REACH) {
                if (CUBIC) ready &= Cubes.ready(level, spawn.offset(dx, 0, dz));
                else level.getChunk((spawn.getX() + dx) >> 4, (spawn.getZ() + dz) >> 4);
            }
        return ready;
    }
}
