package dev.elysium.gear.mixin;

import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractArrow.class)
public interface ArrowAccessor {
    @Accessor("baseDamage")
    double elysium$baseDamage();
}
