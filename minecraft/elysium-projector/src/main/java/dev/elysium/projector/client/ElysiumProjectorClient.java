package dev.elysium.projector.client;

import dev.elysium.projector.ElysiumProjector;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;

public final class ElysiumProjectorClient implements ClientModInitializer {
    @Override public void onInitializeClient() { BlockEntityRendererRegistry.register(ElysiumProjector.TYPE, ProjectorRenderer::new); }
}
