package dev.elysium.longlegs.client;

import dev.elysium.longlegs.ElysiumLonglegs;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumLonglegsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ElysiumLonglegs.LONGLEGS, LonglegsRenderer::new);
    }
}
