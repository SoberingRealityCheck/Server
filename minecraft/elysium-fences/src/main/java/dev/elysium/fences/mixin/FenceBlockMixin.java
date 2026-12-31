package dev.elysium.fences.mixin;

import dev.elysium.fences.Touched;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notes every fence that is set, or has a block beside it change, in the live world (not while land is generated). */
@Mixin(FenceBlock.class)
abstract class FenceBlockMixin extends CrossCollisionBlock {
    private FenceBlockMixin() { super(0, 0, 0, 0, 0, null); }

    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (level instanceof ServerLevel server) Touched.add(server, pos);
    }

    @Inject(method = "updateShape", at = @At("HEAD"))
    private void elysium$neighbourChanged(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction side,
                                          BlockPos beside, BlockState neighbour, RandomSource random, CallbackInfoReturnable<BlockState> info) {
        if (level instanceof ServerLevel server) Touched.add(server, pos);
    }
}
