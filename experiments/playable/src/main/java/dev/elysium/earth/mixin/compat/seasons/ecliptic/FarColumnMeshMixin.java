package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.pirut.chunks3.client.FarSeasons;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Tops of far ground and trees, unless under water, get a look that snow can cover. */
@Mixin(targets = "io.github.pirut.chunks3.client.FarColumnMesh")
abstract class FarColumnMeshMixin {
    @WrapOperation(method = "look", at = @At(value = "INVOKE",
            target = "Lio/github/pirut/chunks3/client/FarLooks$Recent;id(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/Direction;Lnet/minecraft/core/Holder;Z)I"))
    private int elysium$snowy(@Coerce Object recent, BlockState state, Direction side, Holder<Biome> biome, boolean textured, Operation<Integer> original,
                              @Local(argsOnly = true, ordinal = 0) int sky, @Local(argsOnly = true, ordinal = 1) int cell) {
        boolean top = side == Direction.UP;
        int look = sky == 15 && (top || side != Direction.DOWN && state.getBlock() instanceof LeavesBlock) ? FarSeasons.topLook(this, state, biome, cell, top) : -1;
        return look >= 0 ? look : original.call(recent, state, side, biome, textured);
    }
}
