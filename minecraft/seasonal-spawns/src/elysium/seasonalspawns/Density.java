package elysium.seasonalspawns;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * How crowded the peaceful creatures are. No Minecraft in here.
 *
 * Land animals follow Herds, from the same file. The rest have two levers in density.properties:
 *
 *   - scale: multiplies the per-player cap of a mob category.
 *   - patches: the world is cut into irregular patches. Each patch is either quiet
 *     (nothing peaceful spawns) or lively (spawns go ahead, in groups no bigger
 *     than the patch's group size). A patch redraws both after a while, so no
 *     place stays empty for good.
 *
 * Everything comes from the world seed, the position and the game time, so the same
 * world gives the same patches and two worlds give different ones. Nothing is stored.
 */
public final class Density {

    public record Range(int min, int max) {
        int pick(double unit) {
            return min + (int) Math.min(max - min, Math.floor(unit * (max - min + 1)));
        }
    }

    public record Category(double scale, double quiet) {}

    /** One patch during one stretch of time. */
    public record Patch(boolean quiet, int groupLimit) {}

    private static final String DEFAULT = "default";
    private static final int TICKS_PER_MINUTE = 20 * 60;

    private final int spacing;
    private final Range minutes;
    private final Range group;
    private final Map<String, Category> categories;
    private final Herds herds;

    private Density(int spacing, Range minutes, Range group, Map<String, Category> categories, Herds herds) {
        this.spacing = spacing;
        this.minutes = minutes;
        this.group = group;
        this.categories = categories;
        this.herds = herds;
    }

    /** How land animals are met, or null when the file has no herd settings. */
    public Herds herds() {
        return herds;
    }

    /** The settings for a category by the game's name for it, such as "creature". */
    public Category category(String name) {
        return categories.getOrDefault(name, categories.get(DEFAULT));
    }

    /**
     * The patch that holds a block, at a time. category is part of the draw, so quiet
     * patches for fish do not line up with quiet patches for deer.
     *
     * Patches are the cells around one jittered point per grid square. That gives
     * irregular shapes and sizes, and no visible grid.
     */
    public Patch patch(long seed, String category, int x, int z, long gameTime) {
        long best = nearest(mix(seed ^ category.hashCode()), x, z, spacing);
        long stretch = stretch(best, minutes, gameTime);
        return new Patch(unit(stretch, 5) < category(category).quiet(), group.pick(unit(stretch, 6)));
    }

    /** The key of the patch that holds a block: the nearest of one jittered point per grid square. */
    static long nearest(long salt, int x, int z, int spacing) {
        int gx = Math.floorDiv(x, spacing);
        int gz = Math.floorDiv(z, spacing);
        long best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                long cell = cell(salt, gx + dx, gz + dz);
                double px = (gx + dx + unit(cell, 1)) * spacing;
                double pz = (gz + dz + unit(cell, 2)) * spacing;
                double distance = (px - x) * (px - x) + (pz - z) * (pz - z);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = cell;
                }
            }
        }
        return best;
    }

    static long cell(long salt, int gx, int gz) {
        return mix(salt ^ mix((((long) gx) << 32) ^ (gz & 0xffffffffL)));
    }

    /** A key that stays the same for a while and then changes, not at the same moment for all cells. */
    static long stretch(long cell, Range minutes, long gameTime) {
        long period = (long) minutes.pick(unit(cell, 3)) * TICKS_PER_MINUTE;
        long offset = (long) (unit(cell, 4) * period);
        return mix(cell ^ Math.floorDiv(gameTime + offset, period));
    }

    /** A number in [0, 1) that depends on the key and on which draw this is. */
    static double unit(long key, int draw) {
        return (mix(key + draw * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    /** SplitMix64's finisher. Scrambles a key well. */
    static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xBF58476D1CE4E5B9L;
        v = (v ^ (v >>> 27)) * 0x94D049BB133111EBL;
        return v ^ (v >>> 31);
    }

    // ---- loading -------------------------------------------------------

    public record Result(Density density, List<String> errors) {}

    /** Reads density.properties. Every mistake is collected; density is null if there is one. */
    public static Result parse(Properties file) {
        Settings settings = new Settings(file);
        int spacing = settings.whole("patch.blocks");
        Range minutes = settings.range("patch.minutes");
        Range group = settings.range("group.max");
        Herds herds = Herds.parse(settings, minutes);
        Map<String, Category> categories = new HashMap<>();
        for (String name : settings.namesEnding(".scale")) {
            categories.put(name, new Category(settings.share(name + ".scale"), settings.share(name + ".quiet")));
        }
        if (!categories.containsKey(DEFAULT)) {
            settings.wrong("default.scale and default.quiet are needed");
        }
        settings.unused();
        List<String> errors = settings.errors();
        return new Result(errors.isEmpty() ? new Density(spacing, minutes, group, categories, herds) : null, errors);
    }
}
