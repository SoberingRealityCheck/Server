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
 * to about 3,700 m in late August, white from 2,300 m in winter, just above the valley floor. The line falls northwards,
 * but Arctic lowlands have a melt season and a bare high summer of their own.
 */
public final class SnowLine {
    public static final int NONE = Integer.MAX_VALUE;
    private static final double MIDDLE = 2700, SWING = 1000, LOWEST = 2300;
    /** The term the line is highest at, End of Heat (about 23 August). */
    private static final double HIGHEST_TERM = 13;
    /** Blocks the line falls for each degree further north, and the highest it is moved to. */
    private static final double HOME = 43.7, PER_DEGREE = 110, CEILING = 5300;
    /**
     * The lowest the line is moved to at each solar term, from 0 (early February). The fall per degree is too steep for
     * the far north in summer, when the Brooks Range is bare to its ridges, so from late June to August the line stays
     * high. Arctic lowland, such as Resolute, is under snow from early October to early June.
     */
    private static final int[] FLOOR = {-200, -200, -200, -200, -200, -200, -200, -200, -20, 1500, 1700, 1900,
            1900, 1900, 1200, 400, -200, -200, -200, -200, -200, -200, -200, -200};
    /** Blocks along the side of a square that shares one latitude. */
    private static final int SQUARE = 9;
    /** Blocks the edge wanders up and down, so it is no contour line. */
    private static final int EDGE = 60;
    /** Blocks between the points the edge wanders by: large patches, and small ones on their rims. */
    private static final int PATCH = 37, RIM = 11;

    /** The year in solar terms, 0 to 24, or not a number where there is no line. */
    private static volatile double server = Double.NaN, client = Double.NaN;

    private SnowLine() {}

    /** The line at a place. */
    public static int get(boolean isServer, int x, int z) {
        double term = isServer ? server : client;
        return Double.isNaN(term) ? NONE : (int) Math.clamp(line(summer(term)) + fall(x, z), floorAt(term), CEILING);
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
        double term = CubicLevel.of(level) == null ? Double.NaN : now(level);
        if (level.isClientSide()) client = term; else server = term;
    }

    private static double now(Level level) {
        EclipticSeasonsApi seasons = EclipticSeasonsApi.getInstance();
        SolarTerm term = seasons.getSolarTerm(level);
        if (term == SolarTerm.NONE) return Double.NaN;
        return term.ordinal() + seasons.getDayInTerm(level) / (double) Math.max(1, seasons.getLastingDaysOfEachTerm(level));
    }

    private static double summer(double term) { return Math.cos((term - HIGHEST_TERM) / 24 * Math.PI * 2); }

    private static double line(double summer) { return Math.max(LOWEST, MIDDLE + SWING * summer); }

    /** The line at the Tetons at a time of the year in solar terms, 0 to 24. */
    public static int at(double term) { return (int) line(summer(term)); }

    /** The floor at a time of the year in solar terms, 0 to 24. */
    public static int floorAt(double term) {
        int i = (int) Math.floor(term);
        double t = term - i;
        return (int) Math.round(FLOOR[Math.floorMod(i, 24)] * (1 - t) + FLOOR[Math.floorMod(i + 1, 24)] * t);
    }

    public static boolean above(BlockPos pos, boolean isServer) {
        int line = get(isServer, pos.getX(), pos.getZ());
        if (line == NONE || pos.getY() < line - EDGE) return false;
        if (pos.getY() > line + EDGE) return true;
        return pos.getY() > line + EDGE * (0.75 * wander(pos.getX(), pos.getZ(), PATCH) + 0.25 * wander(pos.getX(), pos.getZ(), RIM));
    }

    /** The part of the ground under snow by height alone, 0 to 100: none well below the line, half at it. */
    public static float share(BlockPos pos, boolean isServer) {
        int line = get(isServer, pos.getX(), pos.getZ());
        return line == NONE ? 0 : Mth.clamp(50 + 50F * (pos.getY() - line) / EDGE, 0, 100);
    }

    /** Smooth noise from -1 to 1. One value a block made a checkerboard of flat ground near the line. */
    private static double wander(int x, int z, int size) {
        int cx = Math.floorDiv(x, size), cz = Math.floorDiv(z, size);
        double u = Mth.smoothstep((x - cx * size) / (double) size), v = Mth.smoothstep((z - cz * size) / (double) size);
        return Mth.lerp2(u, v, corner(cx, cz, size), corner(cx + 1, cz, size), corner(cx, cz + 1, size), corner(cx + 1, cz + 1, size));
    }

    private static double corner(int cx, int cz, int size) { return Math.floorMod(Mth.getSeed(cx, size, cz), 2001) / 1000.0 - 1; }
}
