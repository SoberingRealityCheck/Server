package dev.elysium.pigeons.mixin;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import dev.elysium.pigeons.ElysiumPigeons;
import dev.elysium.pigeons.PigeonSounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Birds and Flocks gives every bird a parrot's cries. */
@Mixin(value = SmallBird.class, remap = false)
abstract class SmallBirdMixin {
    private boolean elysium$pigeon() { return ((SmallBird) (Object) this).getType() == ElysiumPigeons.PIGEON; }

    @Inject(method = "getHurtSound", at = @At("HEAD"), cancellable = true)
    private void elysium$hurt(DamageSource source, CallbackInfoReturnable<SoundEvent> cir) { if (elysium$pigeon()) cir.setReturnValue(PigeonSounds.HURT); }

    @Inject(method = "getDeathSound", at = @At("HEAD"), cancellable = true)
    private void elysium$death(CallbackInfoReturnable<SoundEvent> cir) { if (elysium$pigeon()) cir.setReturnValue(PigeonSounds.DEATH); }
}
