package dev.elysium.cloaks.client;

import dev.elysium.cloaks.ElysiumCloaks;
import dev.elysium.cloaks.client.mixin.SelectPropertiesAccessor;
import dev.elysium.cloaks.client.mixin.TintSourcesAccessor;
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
        TintSourcesAccessor.elysium$byName().put(ElysiumCloaks.id("cloth"), ClothTint.CODEC);
        SelectPropertiesAccessor.elysium$byName().put(ElysiumCloaks.id("weave"), WeaveProperty.TYPE);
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
