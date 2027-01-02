package dev.elysium.fauna.mixin;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * Otters and dragonflies never left once they had appeared, so every stretch of river anyone walked kept its share for good: 377 and
 * 580 of them in the live world after two days. They come and go now like other small wildlife, unless tamed, named or led.
 */
@Mixin(Animal.class)
abstract class AnimalMixin {
    private static final Set<String> elysium$LEAVE = Set.of("crittersandcompanions:otter", "crittersandcompanions:dragonfly");

    @Inject(method = "removeWhenFarAway", at = @At("HEAD"), cancellable = true)
    private void elysium$leave(double distance, CallbackInfoReturnable<Boolean> cir) {
        Animal self = (Animal) (Object) this;
        if (!elysium$LEAVE.contains(BuiltInRegistries.ENTITY_TYPE.getKey(self.getType()).toString())) return;
        cir.setReturnValue(!self.hasCustomName() && !self.isLeashed() && !self.isInLove() && !(self instanceof TamableAnimal t && t.isTame()));
    }
}
