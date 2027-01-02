package dev.elysium.north.client;

import dev.elysium.guide.Almanac;
import dev.elysium.north.ElysiumNorth;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public final class ElysiumNorthClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (FabricLoader.getInstance().isModLoaded("entity_texture_features")) TermRule.register();
        EntityRendererRegistry.register(ElysiumNorth.CARIBOU, c -> {
            Shape s = new Shape("caribou", 1.75f);
            return new GrazerRenderer<>(c, s, s, 0.55f, 0.6f, e -> e.isBaby() ? "caribou_calf" : "caribou");
        });
        EntityRendererRegistry.register(ElysiumNorth.MUSK_OX, c -> {
            Shape s = new Shape("musk_ox", 0.45f);
            return new GrazerRenderer<>(c, s, s, 0.5f, 0.9f, e -> e.shedding(Almanac.term(e.level())) ? "musk_ox_shedding" : "musk_ox");
        });
        EntityRendererRegistry.register(ElysiumNorth.MOOSE, c ->
                new GrazerRenderer<>(c, new Shape("moose", 0.7f), new Shape("moose_calf", 0.6f), 1, 0.9f, e -> e.isBaby() ? "moose_calf" : "moose"));
    }
}
