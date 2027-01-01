package dev.elysium.fauna;

import dev.elysium.atlas.flora.Ground;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * The kinds of ground animals live on (habitats.yaml), as bits. A place can be of several kinds, such as a thin wood over
 * grass, and a species can live on several.
 */
final class Home {
    /** In the order of build.py's HABITATS. */
    static final int WOOD = 1, GRASS = 2, SCRUB = 4, ROCK = 8, MARSH = 16, STREAM = 32, DEEP = 64;
    /** What is left of a species' share away from its own ground: enough to be met there now and then. */
    static final double STRAY = 0.12;
    private static final double THIN = 0.25, DENSE = 0.5, STEEP = 0.6, NARROW = -7;

    private Home() {}

    /** What the land cover map says of a place, or 0 where it says nothing, which suits everyone. */
    static int at(Level level, int x, int z, ElysiumFauna.Spot spot) {
        Ground ground = Ground.of(level);
        if (ground == null) return 0;
        try {
            if (spot == ElysiumFauna.Spot.WATER) {
                double bank = ground.bank(x, z);
                return Double.isNaN(bank) ? 0 : MARSH | (bank > NARROW ? STREAM : DEEP);
            }
            int place = spot == ElysiumFauna.Spot.SHORE ? MARSH : 0;
            if (ground.slope(x, z) > STEEP) return place | ROCK;
            double woods = ground.woods(x, z);
            if (Double.isNaN(woods)) return 0;
            if (woods > THIN) place |= WOOD;
            if (woods < DENSE) place |= switch (ground.cover(x, z)) {
                case 20 -> SCRUB;
                case 30, 40, 50, 100 -> GRASS;
                case 60, 70 -> ROCK;
                case 90, 95 -> MARSH;
                default -> 0;
            };
            return place;
        } catch (RuntimeException late) {       // its tiles are still on their way
            return 0;
        }
    }

    /** How much of its usual share a species has on such ground. */
    static double share(int home, int place) { return home == 0 || place == 0 || (home & place) != 0 ? 1 : STRAY; }

    /** How many of these species are here at this time of year, those off their own ground counting for little. */
    static double present(List<Forms.Form> forms, int place) {
        return forms == null ? 0 : forms.stream().mapToDouble(f -> Calendar.here(f, Calendar.now) * share(f.home(), place)).sum();
    }
}
