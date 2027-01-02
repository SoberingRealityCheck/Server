package dev.elysium.striders.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.Strider;

public final class ElysiumStridersClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(EntityTypes.STRIDER, GiantRenderer::new);
        ClientTickEvents.END_LEVEL_TICK.register(level -> {
            if (level.tickRateManager().runsNormally()) for (var e : level.entitiesForRendering()) if (e instanceof Strider s && !s.isRemoved()) GiantRenderer.gait(s).tick(s);
        });
    }
}
