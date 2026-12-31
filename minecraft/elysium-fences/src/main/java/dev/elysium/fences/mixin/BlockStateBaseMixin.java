package dev.elysium.fences.mixin;

import dev.elysium.fences.SnowShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets diagonal fences share shapes while the game starts, see {@link SnowShapes}. Goes on after Wilder Wild's (1000), to hold what that made. */
@Mixin(value = BlockBehaviour.BlockStateBase.class, priority = 1500)
abstract class BlockStateBaseMixin {
    @Shadow protected abstract BlockState asState();

    @Inject(method = "initCache", at = @At("HEAD"))
    private void elysium$begin(CallbackInfo info) {
        // by name: Diagonal Fences may be missing
        if (asState().getBlock() instanceof FenceBlock block && block.getClass().getSimpleName().equals("DiagonalFenceBlock")) SnowShapes.begin(asState());
    }

    @Inject(method = "initCache", at = @At("RETURN"))
    private void elysium$end(CallbackInfo info) { SnowShapes.end(); }

    @Inject(method = "getBlockSupportShape", at = @At("HEAD"), cancellable = true)
    private void elysium$support(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> info) {
        VoxelShape known = SnowShapes.known(asState(), "support ");
        if (known != null) info.setReturnValue(known);
    }

    @Inject(method = "getBlockSupportShape", at = @At("RETURN"))
    private void elysium$supported(BlockGetter level, BlockPos pos, CallbackInfoReturnable<VoxelShape> info) {
        SnowShapes.learn(asState(), "support ", info.getReturnValue());
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;", at = @At("HEAD"), cancellable = true)
    private void elysium$collision(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> info) {
        VoxelShape known = SnowShapes.known(asState(), "collision ");
        if (known != null) info.setReturnValue(known);
    }

    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;", at = @At("RETURN"))
    private void elysium$collided(BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> info) {
        SnowShapes.learn(asState(), "collision ", info.getReturnValue());
    }
}
