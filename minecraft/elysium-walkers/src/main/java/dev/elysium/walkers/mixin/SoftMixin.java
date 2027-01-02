package dev.elysium.walkers.mixin;

import dev.elysium.walkers.Soft;
import dev.ryanhcode.sable.api.block.BlockWithSubLevelCollisionCallback;
import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.physics.impl.rapier.collider.RapierVoxelColliderBakery;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

/** Sable asks a block once what should happen when something touches it: soft ones let walkers through. */
@Mixin(value = RapierVoxelColliderBakery.class, remap = false)
abstract class SoftMixin {
    @Redirect(method = "buildPhysicsDataForBlock", at = @At(value = "INVOKE", target = "Ldev/ryanhcode/sable/api/block/BlockWithSubLevelCollisionCallback;sable$getCallback(Lnet/minecraft/world/level/block/state/BlockState;)Ldev/ryanhcode/sable/api/physics/callback/BlockSubLevelCollisionCallback;"), remap = false)
    private BlockSubLevelCollisionCallback elysium_walkers$soft(BlockState state) {
        return Soft.of(state, BlockWithSubLevelCollisionCallback.sable$getCallback(state));
    }

    /**
     * The physics drops a touch whose spot is covered by another block, and it asks by shape alone: a trunk would stop being solid wherever leaves lie
     * against it. So soft blocks end a little short of their neighbours.
     */
    @Redirect(method = "buildPhysicsDataForBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"), remap = false)
    private VoxelShape elysium_walkers$apart(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = state.getCollisionShape(level, pos, context);
        return Soft.is(state) ? Soft.apart(shape) : shape;
    }
}
