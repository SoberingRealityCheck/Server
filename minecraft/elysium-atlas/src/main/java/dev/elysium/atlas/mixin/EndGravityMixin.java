package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The End is an orbit: everything in it weighs three quarters of what it does on the ground. */
@Mixin(Entity.class)
abstract class EndGravityMixin {
    @ModifyReturnValue(method = "getGravity", at = @At("RETURN"))
    private double elysium$endGravity(double gravity) {
        return ((Entity) (Object) this).level().dimension() == Level.END ? gravity * 0.75 : gravity;
    }
}
