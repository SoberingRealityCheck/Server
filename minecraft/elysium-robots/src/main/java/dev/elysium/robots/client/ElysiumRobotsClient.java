package dev.elysium.robots.client;

import dev.elysium.robots.ElysiumRobots;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumRobotsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ElysiumRobots.WALKER, WalkerRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.SENTINEL, SentinelRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.MITE, MiteRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.SHELL, ShellRenderer::new);
    }
}
