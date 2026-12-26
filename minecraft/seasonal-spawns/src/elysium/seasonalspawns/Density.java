package elysium.seasonalspawns;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * How crowded the peaceful creatures are. No Minecraft in here.
 *
 * Two levers, both from density.properties:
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

    private Density(int spacing, Range minutes, Range group, Map<String, Category> categories) {
        this.spacing = spacing;
        this.minutes = minutes;
        this.group = group;
        this.categories = categories;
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
        long salt = mix(seed ^ category.hashCode());
        int gx = Math.floorDiv(x, spacing);
        int gz = Math.floorDiv(z, spacing);
        long best = 0;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                long cell = mix(salt ^ mix((((long) (gx + dx)) << 32) ^ ((gz + dz) & 0xffffffffL)));
                double px = (gx + dx + unit(cell, 1)) * spacing;
                double pz = (gz + dz + unit(cell, 2)) * spacing;
                double distance = (px - x) * (px - x) + (pz - z) * (pz - z);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = cell;
                }
            }
        }
        long period = (long) minutes.pick(unit(best, 3)) * TICKS_PER_MINUTE;
        long offset = (long) (unit(best, 4) * period); // patches do not all change at once
        long stretch = mix(best ^ Math.floorDiv(gameTime + offset, period));
        return new Patch(unit(stretch, 5) < category(category).quiet(), group.pick(unit(stretch, 6)));
    }

    /** A number in [0, 1) that depends on the key and on which draw this is. */
    private static double unit(long key, int draw) {
        return (mix(key + draw * 0x9E3779B97F4A7C15L) >>> 11) * 0x1.0p-53;
    }

    /** SplitMix64's finisher. Scrambles a key well. */
    private static long mix(long v) {
        v = (v ^ (v >>> 30)) * 0xBF58476D1CE4E5B9L;
        v = (v ^ (v >>> 27)) * 0x94D049BB133111EBL;
        return v ^ (v >>> 31);
    }

    // ---- loading -------------------------------------------------------

    public record Result(Density density, List<String> errors) {}

    /** Reads density.properties. Every mistake is collected; density is null if there is one. */
    public static Result parse(Properties file) {
        List<String> errors = new ArrayList<>();
        int spacing = whole(file, "patch.blocks", errors);
        Range minutes = range(file, "patch.minutes", errors);
        Range group = range(file, "group.max", errors);
        Map<String, Category> categories = new HashMap<>();
        for (String key : file.stringPropertyNames()) {
            if (key.endsWith(".scale")) {
                String name = key.substring(0, key.length() - ".scale".length());
                categories.put(name, new Category(
                        share(file, name + ".scale", errors), share(file, name + ".quiet", errors)));
            } else if (key.endsWith(".quiet")) {
                String name = key.substring(0, key.length() - ".quiet".length());
                if (file.getProperty(name + ".scale") == null) {
                    errors.add(key + " has no " + name + ".scale beside it");
                }
            } else if (!key.equals("patch.blocks") && !key.equals("patch.minutes") && !key.equals("group.max")) {
                errors.add("unknown setting " + key);
            }
        }
        if (!categories.containsKey(DEFAULT)) {
            errors.add("default.scale and default.quiet are needed");
        }
        Density density = errors.isEmpty() ? new Density(spacing, minutes, group, categories) : null;
        return new Result(density, errors);
    }

    private static int whole(Properties file, String key, List<String> errors) {
        try {
            int value = Integer.parseInt(file.getProperty(key, "").strip());
            if (value >= 1) {
                return value;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        errors.add(key + " must be a whole number, 1 or more");
        return 1;
    }

    private static Range range(Properties file, String key, List<String> errors) {
        String[] parts = file.getProperty(key, "").strip().split("-");
        try {
            int min = Integer.parseInt(parts[0].strip());
            int max = Integer.parseInt(parts[parts.length - 1].strip());
            if (parts.length <= 2 && min >= 1 && max >= min) {
                return new Range(min, max);
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        errors.add(key + " must be a range like 2-4");
        return new Range(1, 1);
    }

    private static double share(Properties file, String key, List<String> errors) {
        try {
            double value = Double.parseDouble(file.getProperty(key, "").strip());
            if (value >= 0 && value <= 1) {
                return value;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        errors.add(key + " must be a number from 0 to 1");
        return 1;
    }
}
