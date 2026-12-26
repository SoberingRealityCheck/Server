package dev.elysium.grass;

import java.lang.reflect.Method;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;

/** The season from Ecliptic Seasons. Without that mod it is always summer. */
final class Seasons {
    private static final Object API;
    private static final Method SEASON;
    private static volatile Region.Season now = Region.Season.SUMMER;

    static {
        Object api = null;
        Method season = null;
        if (FabricLoader.getInstance().isModLoaded("eclipticseasons")) {
            try {
                Class<?> type = Class.forName("com.teamtea.eclipticseasons.api.EclipticSeasonsApi");
                api = type.getMethod("getInstance").invoke(null);
                season = type.getMethod("getSeason", Level.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                ElysiumGrass.LOG.warn("Ecliptic Seasons could not be read; the grass stays as in summer", e);
            }
        }
        API = api;
        SEASON = season;
    }

    private Seasons() {}

    static Region.Season now() {
        return now;
    }

    /** True when the season has just changed. */
    static boolean tick(ClientLevel level) {
        if (SEASON == null) return false;
        Region.Season next = Region.Season.SUMMER;
        try {
            String name = ((Enum<?>) SEASON.invoke(API, level)).name().toUpperCase(Locale.ROOT);
            if (!name.equals("NONE")) next = Region.Season.valueOf(name);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
        boolean changed = next != now;
        now = next;
        return changed;
    }
}
