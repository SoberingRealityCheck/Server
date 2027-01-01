package io.github.pirut.chunks3;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;

/**
 * Makes one entity of every kind and throws it away, before any cube is generated. The first of a kind numbers the fields it
 * shares with clients, in maps that only one thread may write: vanilla when the class is loaded, Create in the constructor. In
 * vanilla that is the server thread. Here structures make theirs on workers, several at once, and two chest minecarts that were
 * both the first lost a whole mineshaft, which the cubes around it then kept as solid rock.
 */
final class EntityClasses {
    private static boolean done;

    /** Server thread. */
    static void prepare(ServerLevel level) {
        if (done) return;
        done = true;
        long from = System.nanoTime();
        int made = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            try {
                Entity entity = type.create(level, EntitySpawnReason.LOAD);
                if (entity != null) made++;
            } catch (RuntimeException | LinkageError failure) {
                Cubic.LOGGER.warn("Could not make a {} ahead of time", EntityType.getKey(type), failure);
            }
        }
        Cubic.LOGGER.info("Cubic world: {} kinds of entity readied in {} ms", made, (System.nanoTime() - from) / 1_000_000);
    }

    private EntityClasses() {}
}
