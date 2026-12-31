package dev.elysium.fences;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.registry.FabricRegistry;
import net.fabricmc.fabric.api.event.registry.RegistryEntryAddedCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;

/**
 * With Diagonal Fences in the pack, sees to it that every fence joins diagonally ({@link Joining}). Without it, saved diagonal fences load as the ordinary fence
 * of the same wood instead of as air, so that mod can be taken out of a world that has used it as long as this one stays.
 */
public final class ElysiumFences implements ModInitializer {
    @Override public void onInitialize() {
        if (FabricLoader.getInstance().isModLoaded("diagonalfences")) {
            Joining.init();
            return;
        }
        for (Block block : List.copyOf(BuiltInRegistries.BLOCK.stream().toList())) alias(BuiltInRegistries.BLOCK.getKey(block), block);
        RegistryEntryAddedCallback.event(BuiltInRegistries.BLOCK).register((raw, id, block) -> alias(id, block));
    }

    private static void alias(Identifier id, Block block) {
        if (block instanceof FenceBlock)
            ((FabricRegistry) BuiltInRegistries.BLOCK).addAlias(Identifier.fromNamespaceAndPath("diagonalfences", id.getNamespace() + "/" + id.getPath()), id);
    }
}
