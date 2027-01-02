package dev.elysium.striders;

import dev.elysium.striders.mixin.EntityTypeAccess;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;

public final class ElysiumStriders implements ModInitializer {
    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath("elysium_striders", path); }

    @Override
    public void onInitialize() {
        // What the game looks for room for when one spawns: the largest there is.
        ((EntityTypeAccess) EntityTypes.STRIDER).elysium$setDimensions(Giant.size(Giant.BUILD_MAX, Giant.STAND));
    }
}
