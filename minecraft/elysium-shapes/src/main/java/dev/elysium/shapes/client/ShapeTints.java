package dev.elysium.shapes.client;

import dev.elysium.shapes.ElysiumShapes;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.world.level.block.Block;

/** Shapes of a block that is coloured by region (the regional moss) take the same colour. */
public final class ShapeTints implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> ElysiumShapes.SHAPES.forEach((base, shapes) -> {
            var tints = mc.getBlockColors().getTintSources(base.defaultBlockState());
            if (!tints.isEmpty()) mc.getBlockColors().register(tints, shapes.toArray(Block[]::new));
        }));
    }
}
