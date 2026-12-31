package dev.elysium.gear.client;

import dev.elysium.gear.ElysiumGear;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;

public final class ElysiumGearClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ResourceLoader.registerBuiltinPack(ElysiumGear.id("carbon_glider"),
                FabricLoader.getInstance().getModContainer(ElysiumGear.ID).orElseThrow(), PackActivationType.ALWAYS_ENABLED);
        EntityRendererRegistry.register(ElysiumGear.HOOK, RopeRenderer::new);
        AimDots.register();
        ClientTickEvents.START_CLIENT_TICK.register(Reel::tick);
        ClientTickEvents.START_CLIENT_TICK.register(Walls::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Lean::tick);
    }
}
