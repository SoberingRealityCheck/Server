package dev.elysium.walkers.mixin;

import dev.elysium.walkers.Soft;
import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderBakery;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Sable asks a block once what should happen when something touches it: soft ones let walkers through. */
@Mixin(value = RapierVoxelColliderBakery.class, remap = false)
abstract class SoftMixin {
    @Redirect(method = "buildPhysicsDataForBlock", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/block/BlockWithSubLevelCollisionCallback;sable$getCallback(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/api/physics/callback/BlockSubLevelCollisionCallback;"), remap = false)
    private BlockSubLevelCollisionCallback elysium_walkers$soft(BlockState state) {
        return Soft.of(state, BlockWithSubLevelCollisionCallback.sable$getCallback(state));
    }
}
