package elysium.seasonalspawns;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Where land animals are met. No Minecraft in here.
 *
 * The land is cut into cells. For a while a cell holds either nothing or one sighting: one
 * kind of animal, placed close together at one spot. Then it draws again: whether there is a
 * sighting, where, what and how many. So herds stay dense, and are something to come across.
 *
 * How likely a cell is to hold a sighting depends on the country around it, so there are
 * rich valleys and long empty stretches.
 *
 * Everything comes from the world seed, the place and the game time.
 */
public final class Herds {

    /** One sighting. The draws (0 to 1) decide the animal and the numbers once the biome's list is known. */
    public record Sighting(long key, int x, int z, double kind, double alone, double size, double growth) {}

    private final int blocks;
    private final int country;
    private final double shareMin;
    private final double shareMax;
    private final double growthMin;
    private final double growthMax;
    private final int largest;
    private final Density.Range minutes;
    private final Map<String, Double> alone;
    private final Set<String> free;

    private Herds(Settings file, Density.Range minutes) {
        this.blocks = file.whole("herd.blocks");
        this.country = file.whole("herd.country");
        double[] share = file.span("herd.share", 1);
        double[] growth = file.span("herd.growth", 10);
        this.shareMin = share[0];
        this.shareMax = share[1];
        this.growthMin = growth[0];
        this.growthMax = growth[1];
        this.largest = file.whole("herd.largest");
        this.minutes = minutes;
        this.alone = file.shares("herd.alone");
        this.free = Set.of(file.text("herd.free").split("\\s+"));
    }

    /** Null, with nothing reported, when the file has no herd settings at all. */
    static Herds parse(Settings file, Density.Range minutes) {
        return file.hasAny("herd.") ? new Herds(file, minutes) : null;
    }

    /** Animals of these mods keep to the quiet patches instead: birds come in flocks of their own. */
    public boolean covers(String animal) {
        return !free.contains(animal.substring(0, animal.indexOf(':')));
    }

    /** A sighting whose spot lies in this box, or null. */
    public Sighting in(long seed, int minX, int minZ, int maxX, int maxZ, long gameTime) {
        List<Sighting> all = within(seed, minX, minZ, maxX, maxZ, gameTime);
        return all.isEmpty() ? null : all.getFirst();
    }

    /** Every sighting whose spot lies in this box. */
    public List<Sighting> within(long seed, int minX, int minZ, int maxX, int maxZ, long gameTime) {
        List<Sighting> found = new ArrayList<>(1);
        long salt = Density.mix(seed ^ 0x48455244L);
        for (int gx = Math.floorDiv(minX, blocks); gx <= Math.floorDiv(maxX, blocks); gx++) {
            for (int gz = Math.floorDiv(minZ, blocks); gz <= Math.floorDiv(maxZ, blocks); gz++) {
                long cell = Density.cell(salt, gx, gz);
                long now = Density.stretch(cell, minutes, gameTime);
                int x = gx * blocks + (int) (Density.unit(now, 1) * blocks);
                int z = gz * blocks + (int) (Density.unit(now, 2) * blocks);
                if (x < minX || x > maxX || z < minZ || z > maxZ) {
                    continue;
                }
                double rich = Density.unit(Density.nearest(~salt, x, z, country), 5);
                if (Density.unit(now, 3) < shareMin + rich * (shareMax - shareMin)) {
                    found.add(new Sighting(now, x, z, Density.unit(now, 4), Density.unit(now, 5),
                            Density.unit(now, 6), Density.unit(now, 7)));
                }
            }
        }
        return found;
    }

    /** How many animals: often one for a kind that likes to be alone, else a herd grown from the listed group. */
    public int size(Sighting at, String animal, int listedMin, int listedMax) {
        if (at.alone() < alone.getOrDefault(animal, 0.0)) {
            return 1;
        }
        int listed = new Density.Range(listedMin, Math.max(listedMin, listedMax)).pick(at.size());
        if (listedMax < 3) {
            return listed; // a bear or a snake does not herd
        }
        double growth = growthMin + at.growth() * (growthMax - growthMin);
        return (int) Math.clamp(Math.round(listed * growth), 1, Math.max(largest, listedMin));
    }
}
