package dev.elysium.moments.client;

import dev.elysium.moments.ElysiumMoments;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumMomentsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ElysiumMoments.ELK, ElkRenderer::new);
        EntityRendererRegistry.register(ElysiumMoments.PRONGHORN, PronghornRenderer::new);
        EntityRendererRegistry.register(ElysiumMoments.CRANE, CraneRenderer::new);
        EntityRendererRegistry.register(ElysiumMoments.CRANE_FLOCK, FlockRenderer::new);
    }
}
