package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.atlas.orbit.Station;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A taller End, for the station. In code, because Nullscape ships its own dimension type for the End. */
@Mixin(DimensionType.class)
public class StationHeightMixin {
    @ModifyReturnValue(method = {"height", "logicalHeight"}, at = @At("RETURN"))
    private int elysium$tallEnd(int height) {
        return ((DimensionType) (Object) this).hasEnderDragonFight() ? Math.max(height, Station.END_HEIGHT) : height;
    }
}
