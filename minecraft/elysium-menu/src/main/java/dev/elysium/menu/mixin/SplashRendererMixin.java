package dev.elysium.menu.mixin;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.SplashRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

// Vanilla pivots the splash text at (width/2 + 123, 69), which is across the M of ELYSIUM.
// Keep it just above the right end of the title, moving with it, and inside narrow windows.
@Mixin(SplashRenderer.class)
abstract class SplashRendererMixin {
    private static final float X = 138.0F;          // right of centre
    private static final float BELOW_TITLE = 18.0F; // below the title texture's top edge
    private static final float SIZE = 68.0F;        // vanilla 100
    private static final float HALF = 57.5F;        // half the longest splash's width at SIZE

    // In a narrow window the pivot comes inwards first, then the text shrinks.
    private static float elysium$pivot(int width) {
        return Math.min(X, width / 2.0F - 40.0F);
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(floatValue = 123.0F))
    private float elysium$splashX(float vanilla, GuiGraphicsExtractor graphics, int width, Font font, float alpha) {
        return elysium$pivot(width);
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(floatValue = 69.0F))
    private float elysium$splashY(float vanilla, GuiGraphicsExtractor graphics, int width, Font font, float alpha) {
        // Same rule as the logo in LogoRendererMixin.
        return (graphics.guiHeight() / 4 + 48 - 80) / 2 + BELOW_TITLE;
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(floatValue = 100.0F))
    private float elysium$splashSize(float vanilla, GuiGraphicsExtractor graphics, int width, Font font, float alpha) {
        float room = width / 2.0F - elysium$pivot(width) - 2.0F;
        return SIZE * Math.min(1.0F, room / HALF);
    }
}
