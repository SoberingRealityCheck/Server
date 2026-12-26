package dev.elysium.grass;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ElysiumGrass implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("elysium_grass");
    static Settings settings;

    @Override
    public void onInitializeClient() {
        settings = Settings.load();
        if (settings.density <= 0F) return;
        ModelLoadingPlugin.register(plugin -> plugin.modifyBlockModelAfterBake().register((model, context) -> {
            if (!context.state().is(Blocks.GRASS_BLOCK) || context.state().getValue(BlockStateProperties.SNOWY)) return model;
            Material.Baked[] blades = new Material.Baked[4];
            for (int i = 0; i < blades.length; i++) blades[i] = sprite(context, "blades_" + i);
            return new GrassModel(model, blades, sprite(context, "hanging"), sprite(context, "thatch"));
        }));
        ClientTickEvents.END_CLIENT_TICK.register(Rings::tick);
    }

    private static Material.Baked sprite(ModelModifier.AfterBakeBlock.Context context, String name) {
        return context.baker().materials().get(new Material(Identifier.fromNamespaceAndPath("elysium_grass", "block/" + name)), () -> "elysium_grass");
    }
}
