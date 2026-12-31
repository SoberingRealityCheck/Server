package io.github.pirut.chunks3.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.pirut.chunks3.compat.SableCarrier;
import io.github.pirut.chunks3.compat.SableCompat;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The build range a level reports, widened for the cubic carrier when Sable needs room for ships. Every biome lookup asks
 * for it, so it must cost next to nothing: a cancellable callback, made anew for each call, took a tenth of a server tick.
 */
@Mixin(LevelReader.class)
interface SableCarrierHeightMixin {
    @ModifyReturnValue(method = "getMinY()I", at = @At("RETURN"))
    private int chunks3$carrierBottom(int bottom) {
        return this instanceof SableCarrier carrier && carrier.chunks3$tallCarrier() ? SableCompat.CARRIER_MIN_Y : bottom;
    }

    @ModifyReturnValue(method = "getHeight()I", at = @At("RETURN"))
    private int chunks3$carrierHeight(int height) {
        return this instanceof SableCarrier carrier && carrier.chunks3$tallCarrier() ? SableCompat.CARRIER_HEIGHT : height;
    }
}
