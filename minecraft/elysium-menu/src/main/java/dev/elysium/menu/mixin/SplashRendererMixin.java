package dev.elysium.menu.mixin;

import net.minecraft.client.gui.components.SplashRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

// Vanilla pivots the splash text at (width/2 + 123, 69), which is across the M of ELYSIUM.
// Move it up and to the right, and draw it smaller so long splashes stay off the letters.
@Mixin(SplashRenderer.class)
abstract class SplashRendererMixin {
    @ModifyConstant(method = "extractRenderState", constant = @Constant(floatValue = 123.0F))
    private float elysium$splashX(float vanilla) {
        return 138.0F;
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(floatValue = 69.0F))
    private float elysium$splashY(float vanilla) {
        return 22.0F;
    }

    @ModifyConstant(method = "extractRenderState", constant = @Constant(floatValue = 100.0F))
    private float elysium$splashSize(float vanilla) {
        return 68.0F;
    }
}
