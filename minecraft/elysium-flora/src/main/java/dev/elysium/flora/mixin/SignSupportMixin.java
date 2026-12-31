package dev.elysium.flora.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.flora.ThinLogBlock;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Signs and banners need a solid block, which a lying thin log is not by its shape. */
@Mixin({StandingSignBlock.class, WallSignBlock.class, BannerBlock.class, WallBannerBlock.class})
abstract class SignSupportMixin {
    @WrapOperation(method = "canSurvive", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;isSolid()Z"))
    private boolean elysium$thinLog(BlockState on, Operation<Boolean> original) {
        return ThinLogBlock.is(on) || original.call(on);
    }
}
