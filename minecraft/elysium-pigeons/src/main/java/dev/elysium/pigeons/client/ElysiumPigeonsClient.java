package dev.elysium.pigeons.client;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.BirdKind;
import dev.birdsandflocks.variant.fabric.mc26_2.client.SmallBirdRenderer;
import dev.elysium.pigeons.ElysiumPigeons;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;

public final class ElysiumPigeonsClient implements ClientModInitializer {
    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(ElysiumPigeons.ID, "textures/entity/pigeon.png");

    @Override
    public void onInitializeClient() {
        // SmallBirdRenderer is final and fixes its texture from the species, so swap the field after building it.
        EntityRendererRegistry.register(ElysiumPigeons.PIGEON, context -> {
            SmallBirdRenderer renderer = new SmallBirdRenderer(context, BirdKind.CLOUD_DOVE);
            try {
                Field texture = SmallBirdRenderer.class.getDeclaredField("texture");
                texture.setAccessible(true);
                texture.set(renderer, TEXTURE);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Birds and Flocks renderer layout changed", e);
            }
            return renderer;
        });
    }
}
