package dev.elysium.guide;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;

/** The hour and the season as a naturalist would note them: by where the sun stands and which solar term it is. */
public final class Almanac {
    private static final String[] SEASONS = {"spring", "summer", "autumn", "winter"};
    private static Method now;
    private static boolean looked;

    /** Degrees the sun stands above the horizon; below it, negative. */
    public static float sun(Level level, BlockPos pos) { return 90 - Math.abs(angle(level, pos)); }

    /** Whether the sun is on its way up. */
    public static boolean morning(Level level, BlockPos pos) { return angle(level, pos) < 0; }

    private static float angle(Level level, BlockPos pos) {
        return Mth.wrapDegrees(level.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, pos));
    }

    /** "dawn", "day", "dusk" or "night". The low sun counts as dawn and dusk for a while on either side of the horizon. */
    public static String hour(Level level, BlockPos pos) {
        float sun = sun(level, pos);
        if (sun > 16) return "day";
        if (sun < -10) return "night";
        return morning(level, pos) ? "dawn" : "dusk";
    }

    /** The solar term, 0 to 23 from the start of spring (4 February), or -1 where there is no calendar. */
    public static int term(Level level) {
        try {
            if (!looked) {
                looked = true;
                now = Class.forName("com.teamtea.eclipticseasons.api.util.EclipticUtil").getMethod("getNowSolarTerm", Level.class);
            }
            if (now == null) return -1;
            int term = ((Enum<?>) now.invoke(null, level)).ordinal();
            return term < 24 ? term : -1;
        } catch (ReflectiveOperationException | LinkageError e) {
            return -1;                                     // Ecliptic Seasons is not installed
        }
    }

    /** The day of the year, 0 to 365 from 1 January, or -1 without a calendar. A season may be shorter than a real one: the year always has 365 days here. */
    public static double day(Level level) {
        int term = term(level);
        if (term < 0) return -1;
        try {
            Object data = data(level);
            int lasts = (int) data.getClass().getMethod("getSolarTermLastingDays").invoke(data), into = (int) data.getClass().getMethod("getSolarTermDaysInPeriod").invoke(data);
            return (35 + (term + (into + 0.5) / lasts) * 365 / 24) % 365;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return (35 + (term + 0.5) * 365 / 24) % 365;
        }
    }

    /** How many years the world is old, by its calendar. */
    public static int year(Level level) {
        try {
            Object data = data(level);
            return (int) data.getClass().getMethod("getSolarYear").invoke(data);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            return 0;
        }
    }

    private static Object data(Level level) throws ReflectiveOperationException {
        return Class.forName("com.teamtea.eclipticseasons.common.core.SolarHolders").getMethod("getSaveData", Level.class).invoke(null, level);
    }

    /** "spring" to "winter", or "" without a calendar. */
    public static String season(Level level) {
        int term = term(level);
        return term < 0 ? "" : SEASONS[term / 6];
    }

    private Almanac() {}
}
