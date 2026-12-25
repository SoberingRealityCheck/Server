package dev.elysium.atlas.nether;

import dev.elysium.atlas.Atlas;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Registers the star bird and keeps a few flocks in the air near players in a star cavern. */
public final class StarBirds {
    private StarBirds() {}

    public static final Identifier ID = Identifier.fromNamespaceAndPath("elysium_atlas", "star_bird");
    public static EntityType<StarBird> TYPE;

    private static final int INTERVAL = 40, CAP = 18, COUNT_RADIUS = 112, FLOCK_MIN = 4, FLOCK_MAX = 7;

    public static void register() {
        // MISC, so they take no room in any mob cap; this class is their only source
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, ID, EntityType.Builder.<StarBird>of(StarBird::new, MobCategory.MISC)
                .sized(0.6f, 0.4f).clientTrackingRange(8).updateInterval(2).build(ResourceKey.create(Registries.ENTITY_TYPE, ID)));
        FabricDefaultAttributeRegistry.register(TYPE, StarBird.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(StarBirds::tick);
    }

    private static void tick(ServerLevel level) {
        if (level.dimension() != Level.NETHER || level.getGameTime() % INTERVAL != 0 || !Atlas.active()) return;
        for (ServerPlayer player : level.players()) {
            StarCaverns.Cavern c = StarCaverns.get().at(player.getBlockX(), player.getBlockZ());
            AABB around = player.getBoundingBox().inflate(COUNT_RADIUS);
            var birds = level.getEntitiesOfClass(StarBird.class, around);
            if (c != null && birds.size() < CAP) flock(level, c, player);
        }
        // birds left behind by everyone (spectators count: getNearestPlayer would skip them)
        for (var bird : level.getEntities(TYPE, b -> level.players().stream()
                .noneMatch(pl -> pl.distanceToSqr(b) < 2.25 * COUNT_RADIUS * COUNT_RADIUS))) bird.discard();
    }

    private static void flock(ServerLevel level, StarCaverns.Cavern c, ServerPlayer player) {
        RandomSource random = level.getRandom();
        double angle = random.nextDouble() * Math.PI * 2, dist = 10 + random.nextDouble() * 55, radius = 9 + random.nextDouble() * 14;
        int x = (int) (player.getX() + dist * Math.cos(angle)), z = (int) (player.getZ() + dist * Math.sin(angle));
        // the whole circle stays under the sky and off the tower
        if (c.depth(x, z) > 0.62 || Math.hypot(x - c.towerX(), z - c.towerZ()) < radius + 9 || !level.hasChunk(x >> 4, z >> 4)) return;
        int low = StarCaverns.WATER + 12, high = c.ceiling(x, z) - 16;
        if (high <= low) return;
        Vec3 home = new Vec3(x, low + random.nextInt(high - low), z);
        double phase = random.nextDouble() * Math.PI * 2;
        int size = FLOCK_MIN + random.nextInt(FLOCK_MAX - FLOCK_MIN + 1);
        for (int i = 0; i < size; i++) {
            StarBird bird = TYPE.create(level, EntitySpawnReason.EVENT);
            if (bird == null) return;
            // a loose skein: each a little behind and to the side of the one ahead
            bird.orbit(home, radius + ((i & 1) == 0 ? 1 : -1) * i * 1.1, phase, i * 3.6 / radius, random.nextDouble() * 2 - 1);
            level.addFreshEntity(bird);
        }
    }
}
