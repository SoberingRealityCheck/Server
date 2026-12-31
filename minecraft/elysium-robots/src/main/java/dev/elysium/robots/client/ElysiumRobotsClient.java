package dev.elysium.robots.client;

import dev.elysium.robots.Body;
import dev.elysium.robots.ElysiumRobots;
import dev.elysium.robots.Walker;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumRobotsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ElysiumRobots.WALKER, WalkerRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.SENTINEL, SentinelRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.MITE, MiteRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.SHELL, c -> new ShellRenderer<>(c, "bomb", 1.5f));
        EntityRendererRegistry.register(ElysiumRobots.ROUND, RoundRenderer::new);
        EntityRendererRegistry.register(ElysiumRobots.MISSILE, c -> new ShellRenderer<>(c, "missile", 1.9f));
        EntityRendererRegistry.register(ElysiumRobots.MARK, MarkRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(Body.TYPE, (body, context) -> {
            if (context.client().level != null) Walker.told(context.client().level.getEntity(body.id()), body);
        });
    }
}
