package dev.elysium.robots.client;

import dev.elysium.robots.NextRobots;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.NoopRenderer;

public final class NextRobotsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(NextRobots.CLIMBER, ClimberRenderer::new);
        EntityRendererRegistry.register(NextRobots.DREDGER, DredgerRenderer::new);
        EntityRendererRegistry.register(NextRobots.GARDENER, GardenerRenderer::new);
        EntityRendererRegistry.register(NextRobots.LINEMAN, LinemanRenderer::new);
        EntityRendererRegistry.register(NextRobots.COLOSSUS, ColossusRenderer::new);
        EntityRendererRegistry.register(NextRobots.PART, NoopRenderer::new);
    }
}
