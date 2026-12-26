package dev.elysium.earth.compat;

import com.teamtea.eclipticseasons.api.EclipticSeasonsApi;
import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import dev.elysium.earth.WorldFrame;
import io.github.pirut.chunks3.CubicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * The height above which snow lies on a real-height world, by the day of Ecliptic Seasons' year
 * and the latitude. Below it a biome's own snow terms decide, as anywhere. The numbers are the Tetons' (43.7 N): bare up
 * to about 3,700 m in late August, white from 2,300 m in winter, just above the valley floor. The line falls northwards.
 */
public final class SnowLine {
    public static final int NONE = Integer.MAX_VALUE;
    private static final double MIDDLE = 2700, SWING = 1000, LOWEST = 2300;
    /** The term the line is highest at, End of Heat (about 23 August). */
    private static final double HIGHEST_TERM = 13;
    /** Blocks the line falls for each degree further north, and the lowest and highest it is moved to. */
    private static final double HOME = 43.7, PER_DEGREE = 110, FLOOR = 100, CEILING = 5300;
    /** Blocks along the side of a square that shares one latitude. */
    private static final int SQUARE = 9;
    /** Blocks the edge wanders up and down, so it is no contour line. */
    private static final int EDGE = 60;

    private static volatile int server = NONE, client = NONE;

    private SnowLine() {}

    /** The line at the Tetons' latitude. */
    public static int get(boolean isServer) { return isServer ? server : client; }

    /** The line at a place. */
    public static int get(boolean isServer, int x, int z) {
        int line = get(isServer);
        return line == NONE ? NONE : (int) Math.clamp(line + fall(x, z), FLOOR, CEILING);
    }

    private static final class Last { long square = Long.MIN_VALUE; double fall; }
    private static final ThreadLocal<Last> LAST = ThreadLocal.withInitial(Last::new);

    private static double fall(int x, int z) {
        long square = (long) (x >> SQUARE) << 32 | (z >> SQUARE) & 0xFFFFFFFFL;
        Last last = LAST.get();
        if (last.square != square) {
            last.square = square;
            last.fall = (HOME - WorldFrame.toLonLat(((x >> SQUARE) + 0.5) * (1 << SQUARE), ((z >> SQUARE) + 0.5) * (1 << SQUARE))[1]) * PER_DEGREE;
        }
        return last.fall;
    }

    public static void update(Level level) {
        if (level.dimension() != Level.OVERWORLD) return;
        int line = CubicLevel.of(level) == null ? NONE : at(level);
        if (level.isClientSide()) client = line; else server = line;
    }

    private static int at(Level level) {
        EclipticSeasonsApi seasons = EclipticSeasonsApi.getInstance();
        SolarTerm term = seasons.getSolarTerm(level);
        if (term == SolarTerm.NONE) return NONE;
        return at(term.ordinal() + seasons.getDayInTerm(level) / (double) Math.max(1, seasons.getLastingDaysOfEachTerm(level)));
    }

    /** The line at a time of the year in solar terms, 0 to 24. */
    public static int at(double term) {
        return (int) Math.max(LOWEST, MIDDLE + SWING * Math.cos((term - HIGHEST_TERM) / 24 * Math.PI * 2));
    }

    public static boolean above(BlockPos pos, boolean isServer) {
        int line = get(isServer, pos.getX(), pos.getZ());
        if (line == NONE || pos.getY() < line - EDGE) return false;
        return pos.getY() > line + Math.floorMod(Mth.getSeed(pos.getX(), 0, pos.getZ()), 2 * EDGE + 1) - EDGE;
    }
}
