package dev.elysium.menu.mixin;

import net.minecraft.client.renderer.CubeMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(CubeMap.class)
abstract class CubeMapMixin {
    // Vanilla shows 85 degrees top to bottom. A narrower view leaves room to sway
    // inside the screenshot, which only covers about 130 degrees across.
    @ModifyConstant(method = "render", constant = @Constant(floatValue = 85.0F))
    private float elysium$fov(float vanilla) {
        return 75.0F;
    }
}
