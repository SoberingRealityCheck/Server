package dev.elysium.routes.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a screen draws into, for shapes that are not rectangles. */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiLayersMixin {
    @Accessor("guiRenderState") GuiRenderState elysium$layers();
}
