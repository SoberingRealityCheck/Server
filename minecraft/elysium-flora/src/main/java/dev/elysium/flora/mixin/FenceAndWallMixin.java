package dev.elysium.flora.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.flora.ThinLogBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fences and walls meet a thin log that already reaches out to them, and leave tree trunks alone. */
@Mixin({FenceBlock.class, WallBlock.class})
abstract class FenceAndWallMixin {
    @ModifyReturnValue(method = "connectsTo", at = @At("RETURN"))
    private boolean elysium$thinLog(boolean connects, BlockState neighbour, boolean sturdy, Direction face) {
        return connects || ThinLogBlock.reaches(neighbour, face);
    }
}
