package dev.elysium.pigeons.client;

import dev.elysium.pigeons.ElysiumPigeons;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumPigeonsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() { EntityRendererRegistry.register(ElysiumPigeons.PIGEON, PigeonRenderer::new); }
}
