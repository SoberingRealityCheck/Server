package dev.elysium.camp.mixin;

import dev.elysium.camp.SleepingBag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts a sleeper down in the bag, not in the air at the height of a bed. */
@Mixin(LivingEntity.class)
abstract class LieLowMixin {
    @Inject(method = "setPosToBed", at = @At("TAIL"))
    private void elysium$lieLow(BlockPos bed, CallbackInfo info) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (SleepingBag.at(self.level(), bed)) self.setPos(bed.getX() + 0.5, bed.getY() + SleepingBag.LIES_AT, bed.getZ() + 0.5);
    }
}
