package dev.elysium.fauna.client;

import dev.elysium.fauna.ElysiumFauna;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class ElysiumFaunaClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(Identifier.fromNamespaceAndPath("elysium_fauna", "coats"),
                (ResourceManagerReloadListener) manager -> Coats.forget());
        EntityRendererRegistry.register(ElysiumFauna.PASSAGE, PassageRenderer::new);
        ClientTickEvents.END_LEVEL_TICK.register(Coats::season);
    }
}
