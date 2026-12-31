package dev.elysium.cloaks.client;

import dev.elysium.cloaks.ElysiumCloaks;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class ElysiumCloaksClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> players) helper.register(new CloakLayer(players));
        });
        ClientTickEvents.END_CLIENT_TICK.register(Wardrobe::tick);
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(ElysiumCloaks.id("woven"),
                (ResourceManagerReloadListener) manager -> {
                    HoodFit.forget();
                    CloakLayer.repaint();
                });
    }
}
