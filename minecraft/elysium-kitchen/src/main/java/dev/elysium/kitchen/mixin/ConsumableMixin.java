package dev.elysium.kitchen.mixin;

import dev.elysium.kitchen.Palate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notes what a player eats or drinks up. */
@Mixin(Consumable.class)
abstract class ConsumableMixin {
    @Inject(method = "onConsume", at = @At("HEAD"))
    private void elysium$taste(Level level, LivingEntity eater, ItemStack stack, CallbackInfoReturnable<ItemStack> info) {
        if (eater instanceof ServerPlayer player) Palate.taste(player, stack);
    }
}
