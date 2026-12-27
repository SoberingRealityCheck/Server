package dev.elysium.pigeons;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * Where a level's ruined cities are. The atlas world marks them by biome. The 1:1 world has no such biome: its generator
 * knows its towns and the ground under them, and is asked by reflection, so that this mod runs without it.
 */
final class City {
    static final int UNKNOWN = Integer.MIN_VALUE;
    private static final Map<?, ?> LANDS = lands();

    private final ServerLevel level;
    private final Object land, towns;
    private final Method covers, ground, water;

    private City(ServerLevel level, Object land, Object towns) throws ReflectiveOperationException {
        this.level = level;
        this.land = land;
        this.towns = towns;
        covers = towns == null ? null : towns.getClass().getMethod("covers", int.class, int.class);
        ground = towns == null ? null : land.getClass().getMethod("surfaceY", int.class, int.class);
        water = towns == null ? null : land.getClass().getMethod("waterY", int.class, int.class);
    }

    static City of(ServerLevel level) {
        Object land = LANDS.get(level);
        try {
            return new City(level, land, land == null ? null : land.getClass().getMethod("towns").invoke(land));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("elysium_pigeons: the 1:1 generator has changed shape", e);
        }
    }

    boolean at(BlockPos pos) {
        if (towns != null) return ask(covers, towns, pos, false);
        return level.getBiome(pos).unwrapKey().map(k -> {
            String id = k.identifier().toString();
            return id.equals("elysium_atlas:ruined_city") || id.equals("elysium_atlas:drowned_city");
        }).orElse(false);
    }

    /** The natural ground or water under a place, or {@link #UNKNOWN} where only the blocks can tell. */
    int street(BlockPos pos) {
        return towns == null ? UNKNOWN : Math.max(ask(ground, land, pos, UNKNOWN), ask(water, land, pos, UNKNOWN));
    }

    /** A map tile still on its way throws; the place then counts as unknown until the next try. */
    @SuppressWarnings("unchecked")
    private static <T> T ask(Method m, Object of, BlockPos pos, T otherwise) {
        try {
            return (T) m.invoke(of, pos.getX(), pos.getZ());
        } catch (InvocationTargetException e) {
            return otherwise;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<?, ?> lands() {
        try {
            return (Map<?, ?>) Class.forName("dev.elysium.atlas.flora.Ground").getField("LEVELS").get(null);
        } catch (ReflectiveOperationException e) {
            return Map.of();
        }
    }
}
