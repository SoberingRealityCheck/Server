package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.earth.compat.Limits;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * AmbientSounds looks for the ground from the level's top down to its bottom, and by how far the player is above it decides
 * between surface, sky and cave. Within the empty carrier it found none, took everybody to be flying, and played no birds,
 * crickets or woods. Look from the highest block of the column instead.
 */
@Pseudo
@Mixin(targets = "team.creative.ambientsounds.environment.TerrainEnvironment", remap = false)
abstract class AmbienceMixin {
    /** Tall enough to pass through a fence or a pane of glass on the ground's top. */
    private static final int SEARCH = 64;

    @WrapOperation(method = "getHeightBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMaxY()I"))
    private static int earth$top(Level level, Operation<Integer> original, @Local(argsOnly = true) BlockPos.MutableBlockPos pos) {
        return Limits.cubic(level) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) : original.call(level);
    }

    @WrapOperation(method = "getHeightBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getMinY()I"))
    private static int earth$bottom(Level level, Operation<Integer> original, @Local(argsOnly = true) BlockPos.MutableBlockPos pos) {
        return Limits.cubic(level) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) - SEARCH : original.call(level);
    }
}
