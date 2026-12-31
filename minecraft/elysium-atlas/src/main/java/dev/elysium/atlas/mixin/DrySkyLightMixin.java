package dev.elysium.atlas.mixin;

import dev.elysium.atlas.DrySky;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Undead burn and monsters keep away by day where the weather leaves the region alone, see {@link DrySky}. */
@Mixin(LevelReader.class)
interface DrySkyLightMixin {
    @Inject(method = "getMaxLocalRawBrightness(Lnet/minecraft/core/BlockPos;)I", at = @At("RETURN"), cancellable = true)
    private void elysium$drySky(BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if ((Object) this instanceof ServerLevel level && level.isRaining()) cir.setReturnValue(DrySky.brightness(level, pos, cir.getReturnValueI()));
    }
}
