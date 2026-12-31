package dev.elysium.armor;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.HashSet;
import java.util.Set;

/**
 * Item icons that follow the armor. Matcha's pack comes from the server and lies above every other, so its icons can't be
 * replaced by a pack: `items/worn/&lt;namespace&gt;/&lt;path&gt;` here stands in for an icon, `items/dyed/...` is laid over it once the item is dyed.
 */
public final class ItemLooks {
    private static final Set<Identifier> KNOWN = new HashSet<>();

    private ItemLooks() {}

    static void load(ResourceManager manager) {
        KNOWN.clear();
        for (Identifier file : manager.listResources("items", i -> i.getNamespace().equals(ElysiumArmor.id("").getNamespace()) && i.getPath().endsWith(".json")).keySet())
            KNOWN.add(file.withPath(p -> p.substring("items/".length(), p.length() - ".json".length())));
    }

    /** Our icon instead of this one, or the same. */
    public static Identifier worn(Identifier model) {
        Identifier ours = in("worn", model);
        return ours == null ? model : ours;
    }

    /** The cloth to lay over this icon, or null. */
    public static Identifier cloth(Identifier model) { return in("dyed", model); }

    private static Identifier in(String kind, Identifier model) {
        if (!model.getNamespace().equals("minecraft") && !model.getNamespace().equals("matcha")) return null;
        Identifier ours = ElysiumArmor.id(kind + "/" + model.getNamespace() + "/" + model.getPath());
        return KNOWN.contains(ours) ? ours : null;
    }
}
