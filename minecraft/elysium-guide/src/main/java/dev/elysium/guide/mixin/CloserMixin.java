package dev.elysium.guide.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** The game allows no view narrower than its own spyglass's. */
@Mixin(Camera.class)
public abstract class CloserMixin {
    @ModifyConstant(method = "tickFov", constant = @Constant(floatValue = 0.1f))
    private float elysium_guide$closer(float least) { return Math.min(least, 0.04f); }
}
