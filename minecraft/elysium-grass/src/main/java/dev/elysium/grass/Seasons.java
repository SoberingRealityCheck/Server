package dev.elysium.grass;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;

/** The time of year from Ecliptic Seasons, in its 24 solar terms. Without that mod it is always mid summer. */
final class Seasons {
    static final int TERMS = 24;
    /** The middle of summer, which the ranges in regions.json describe. */
    private static final int SUMMER = 9;
    private static final Method TERM;

    static {
        Method term = null;
        if (FabricLoader.getInstance().isModLoaded("eclipticseasons")) {
            try {
                term = Class.forName("com.teamtea.eclipticseasons.api.util.EclipticUtil").getMethod("getNowSolarTerm", Level.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                ElysiumGrass.LOG.warn("Ecliptic Seasons could not be read; the grass stays as in summer", e);
            }
        }
        TERM = term;
    }

    private record Now(ClientLevel level, long tick, int term) {}

    private static volatile Now now;
    private static int drawn = -1;

    private Seasons() {}

    /** 0 is the beginning of spring. Asked afresh every tick, as others may redraw the land before our own tick. */
    static int term() {
        ClientLevel level = Minecraft.getInstance().level;
        if (TERM == null || level == null) return SUMMER;
        Now n = now;
        long tick = level.getGameTime();
        if (n != null && n.level == level && n.tick == tick) return n.term;
        int term = SUMMER;
        try {
            int at = ((Enum<?>) TERM.invoke(null, level)).ordinal();
            if (at < TERMS) term = at; // the last one stands for a world without seasons
        } catch (ReflectiveOperationException | RuntimeException e) {
            return n == null ? SUMMER : n.term;
        }
        now = new Now(level, tick, term);
        return term;
    }

    /** True when the term has changed since the last call. */
    static boolean changed() {
        int term = term();
        boolean changed = term != drawn;
        drawn = term;
        return changed;
    }
}
