package dev.elysium.flora;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.object.boat.BoatModel;
import net.minecraft.client.renderer.entity.BoatRenderer;
import net.minecraft.resources.Identifier;

/** Draws the boats of our own woods: vanilla's hull, our pictures (textures/entity/boat, chest_boat). */
public final class FloraClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        OwnWood.BOATS.forEach((wood, type) -> {
            ModelLayerLocation layer = layer("boat/" + wood);
            ModelLayerRegistry.registerModelLayer(layer, BoatModel::createBoatModel);
            EntityRendererRegistry.register(type, context -> new BoatRenderer(context, layer));
        });
        OwnWood.CHEST_BOATS.forEach((wood, type) -> {
            ModelLayerLocation layer = layer("chest_boat/" + wood);
            ModelLayerRegistry.registerModelLayer(layer, BoatModel::createChestBoatModel);
            EntityRendererRegistry.register(type, context -> new BoatRenderer(context, layer));
        });
    }

    private static ModelLayerLocation layer(String path) {
        return new ModelLayerLocation(Identifier.fromNamespaceAndPath(ElysiumFlora.MOD_ID, path), "main");
    }
}
