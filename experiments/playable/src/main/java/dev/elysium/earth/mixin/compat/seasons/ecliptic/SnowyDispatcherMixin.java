package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.teamtea.eclipticseasons.api.misc.client.IMapSlice;
import com.teamtea.eclipticseasons.client.core.ExtraRenderDispatcher;
import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import dev.elysium.earth.compat.SnowCover;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Snow on the ground and on the leaves above it by {@link SnowCover} instead of a number rolled for each block. */
@Mixin(ExtraRenderDispatcher.class)
abstract class SnowyDispatcherMixin {
    @Unique private static final float SCATTER = 15;

    @Inject(method = "maySnowyAt", at = @At("HEAD"), cancellable = true)
    private static void elysium$drifts(Level level, IMapSlice slice, BlockState state, BlockPos pos, RandomSource random, long seed, CallbackInfoReturnable<Boolean> info) {
        float depth = SnowCover.depth(level, slice, pos);
        // each leaf block is all snowy or not at all, so the edge of a patch is scattered over a bush instead of cutting it straight
        if (state.getBlock() instanceof LeavesBlock) depth += SCATTER * ((Math.floorMod(seed, 101L) - 50) / 50F);
        // a crown is white on top and dark below: leaves under other leaves carry none, and leafless twigs are whitened by elysium_grass
        if (depth > 0 && state.getBlock() instanceof LeavesBlock && (slice.getSolidBlockHeight(pos) > pos.getY() || SnowCover.leafless(level, slice, state, pos) > 0)) depth = 0;
        if (!Float.isNaN(depth)) info.setReturnValue(depth > 0 && MapChecker.notLightAbove(level, pos, 4));
    }
}
