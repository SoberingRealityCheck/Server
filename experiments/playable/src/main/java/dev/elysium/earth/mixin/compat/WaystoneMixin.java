package dev.elysium.earth.mixin.compat;

import dev.elysium.earth.compat.Limits;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Waystones loads the target's chunks, then looks whether its waystone still stands and which side is free. The blocks
 * are in cubes, so load those; a far waystone counted as missing without.
 */
@Pseudo
@Mixin(targets = "net.blay09.mods.waystones.core.WaystoneImpl", remap = false)
abstract class WaystoneMixin {
    @Shadow private BlockPos pos;

    @Inject(method = "isValidInLevel", at = @At("HEAD"))
    private void earth$load(ServerLevel level, CallbackInfoReturnable<Boolean> ci) { Limits.load(level, pos); }
}
