package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.atlas.nether.HangingRoof;
import dev.elysium.atlas.nether.NetherMap;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 200:1 Nether on worlds with a map. Done here and not with a dimension_type file, because Matcha ships its own
 * the_nether type (fog, light, water) that a copy of ours would have to shadow.
 */
@Mixin(DimensionType.class)
public class DimensionTypeMixin {
    @ModifyReturnValue(method = "coordinateScale", at = @At("RETURN"))
    private double elysium$netherScale(double scale) {
        return scale == 8.0 && NetherMap.active() ? NetherMap.SCALE : scale;
    }

    /** And as tall as its roof is high. */
    @ModifyReturnValue(method = "logicalHeight", at = @At("RETURN"))
    private int elysium$netherHeight(int height) {
        return height == 128 && ((DimensionType) (Object) this).hasCeiling() && NetherMap.active() ? HangingRoof.HEIGHT : height;
    }
}
