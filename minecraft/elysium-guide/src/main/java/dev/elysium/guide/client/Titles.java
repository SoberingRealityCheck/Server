package dev.elysium.guide.client;

import dev.elysium.guide.Regions;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;

/**
 * What the title mod (Liminalia) announces. Left to itself it names every biome the player walks into; here it waits for
 * the server to say that this player has come to a place for the first time. The dimensions keep its own timing, and get
 * our words from the lang file.
 */
public final class Titles {
    /** Stands in for a biome while there is nothing to announce. */
    private static final Identifier NOTHING = Identifier.fromNamespaceAndPath("elysium_guide", "nothing");
    private static Identifier arrived;

    static void arrived(Identifier place) { arrived = place; }
    static void forget() { arrived = null; }

    /** The place to look at instead of the biome. */
    public static Identifier place() { return arrived == null ? NOTHING : arrived; }

    /** Whether to announce {@link #place} now; true once for each. */
    public static boolean announce() {
        boolean now = arrived != null && Regions.name(arrived) != null;
        arrived = null;
        return now;
    }

    /** Our text for one of the title mod's keys, "liminalia.biome.elysium.eco.367" or "….subtitle", or null for its own. */
    public static String text(String key) {
        Language language = Language.getInstance();
        String ours = "elysium_guide." + key;
        if (language.has(ours)) return language.getOrDefault(ours);
        String eco = "liminalia.biome.elysium.eco.";
        if (!key.startsWith(eco)) return null;
        return key.endsWith(".subtitle") || key.endsWith(".color") ? null
                : Regions.name(Identifier.fromNamespaceAndPath("elysium", "eco/" + key.substring(eco.length())));
    }

    private Titles() {}
}
