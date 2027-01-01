package dev.elysium.fauna.mixin;

import dev.elysium.fauna.ElysiumFauna;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ServerLevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fish want three blocks of water, and most streams are shallower. A region's own fish make do with two. */
@Mixin(SpawnPlacements.class)
abstract class SpawnPlacementsMixin {
    @Inject(method = "checkSpawnRules", at = @At("RETURN"), cancellable = true)
    private static <T extends Entity> void elysium$shallows(EntityType<T> type, ServerLevelAccessor level, EntitySpawnReason reason,
                                                            BlockPos pos, RandomSource random, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && reason == EntitySpawnReason.NATURAL && ElysiumFauna.shallows(type, level, pos)) cir.setReturnValue(true);
    }
}
