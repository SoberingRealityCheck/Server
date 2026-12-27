package elysium.seasonalspawns;

import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gives a whole herd one look. Naturalist draws a skin for each animal alone, so a herd in the
 * Rockies would be elk and mule deer mixed. Found by name, so the mod runs without Naturalist.
 */
final class Looks {

    private record Skin(Method get, Method set) {}

    private static final Map<Class<?>, Optional<Skin>> SKINS = new ConcurrentHashMap<>();

    private Looks() {}

    /** Dresses the animal like the herd so far. Returns the herd's look: this animal's own if it is the first. */
    static String match(Entity animal, String herd) {
        Skin skin = SKINS.computeIfAbsent(animal.getClass(), Looks::find).orElse(null);
        if (skin == null) {
            return herd;
        }
        try {
            if (herd != null) {
                skin.set.invoke(animal, herd);
                return herd;
            }
            return (String) skin.get.invoke(animal);
        } catch (ReflectiveOperationException e) {
            SeasonalSpawns.LOGGER.warn("Could not match the look of {}: {}", animal, e.toString());
            SKINS.put(animal.getClass(), Optional.empty());
            return herd;
        }
    }

    private static Optional<Skin> find(Class<?> type) {
        try {
            return Optional.of(new Skin(type.getMethod("getVariantString"), type.getMethod("setVariantString", String.class)));
        } catch (NoSuchMethodException none) {
            return Optional.empty();
        }
    }
}
