package dev.elysium.forage.mixin;

import dev.elysium.forage.Thorns;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sweet berry bushes, by the same rules as prickly pears. Foxes and bees have been let through by here, and a seedling has no thorns. */
@Mixin(SweetBerryBushBlock.class)
abstract class SweetBerryBushMixin {
    @Inject(method = "entityInside", cancellable = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;makeStuckInBlock(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)V"))
    private void elysium$touch(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean precise, CallbackInfo ci) {
        Thorns.touch(state, pos, entity, state.getValue(SweetBerryBushBlock.AGE) > 0 ? level.damageSources().sweetBerryBush() : null);
        ci.cancel();
    }
}
