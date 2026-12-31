package dev.elysium.armor;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class ElysiumArmorClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(ElysiumArmor.id("shapes"), (ResourceManagerReloadListener) manager -> {
            ArmorModels.load(manager);
            ItemLooks.load(manager);
        });
    }
}
