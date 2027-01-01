package dev.elysium.guide.mixin;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The spyglass's brass rim eases to its size by half the way per tick of the last frame. In a frame longer than two ticks
 * the game overshoots, and below five frames a second it swings ever wider: the view goes all black, or loses its rim.
 */
@Mixin(Hud.class)
public abstract class RimMixin {
    @ModifyArg(method = "extractCameraOverlays", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F", ordinal = 0), index = 0)
    private float elysium_guide$steady(float way) { return Math.min(way, 1); }
}
