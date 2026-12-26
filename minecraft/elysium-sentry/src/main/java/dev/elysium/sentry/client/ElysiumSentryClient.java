package dev.elysium.sentry.client;

import dev.elysium.sentry.ElysiumSentry;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumSentryClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ElysiumSentry.DRONE, DroneRenderer::new);
        EntityRendererRegistry.register(ElysiumSentry.SLUG, SlugRenderer::new);
        EntityRendererRegistry.register(ElysiumSentry.PET, PetDroneRenderer::new);
    }
}
