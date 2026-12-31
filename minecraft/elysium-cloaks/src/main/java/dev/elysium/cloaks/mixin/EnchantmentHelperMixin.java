package dev.elysium.cloaks.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.cloaks.Effects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The cape counts as Feather Falling I. */
@Mixin(EnchantmentHelper.class)
abstract class EnchantmentHelperMixin {
    @ModifyReturnValue(method = "getDamageProtection", at = @At("RETURN"))
    private static float elysium$cape(float points, ServerLevel level, LivingEntity wearer, DamageSource source) {
        return Effects.protection(level, wearer, source, points);
    }
}
