package dev.elysium.routes.client;

import dev.elysium.routes.ElysiumRoutes;
import dev.elysium.routes.WarTableBlock;
import dev.elysium.routes.WarTableEntity;
import folk.sisby.antique_atlas.gui.AtlasOverlay;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;

public final class RoutesClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        BlockEntityRendererRegistry.register(ElysiumRoutes.TABLE_ENTITY, TableRenderer::new);
        AtlasRenderer.registerOverlay(ElysiumRoutes.id("routes"), new AtlasOverlay() {
            @Override public void onScreenRender(RenderContext c) { if (c.screen() instanceof RouteScreen screen) screen.draw(c); }
        });
        WarTableBlock.open = (level, pos) -> {
            WarTableEntity head = WarTableEntity.head(level, pos);
            if (head != null) Minecraft.getInstance().execute(() -> RouteScreen.open(head));
        };
    }
}
