package dev.elysium.cloaks.mixin;

import dev.elysium.cloaks.BackSlot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reliable Gliders asks other mods whether a glider is worn in an accessory slot. Ours is one. */
@Pseudo
@Mixin(targets = "com.evandev.reliable_gliders.platform.Services", remap = false)
public class GliderSlotMixin {
    @Inject(method = "findGliderInAccessorySlot", at = @At("HEAD"), cancellable = true, remap = false)
    private void elysium$find(Player player, CallbackInfoReturnable<ItemStack> cir) {
        ItemStack back = BackSlot.get(player);
        if (elysium$glider(back)) cir.setReturnValue(back);
    }

    @Inject(method = "damageGliderInAccessorySlot", at = @At("HEAD"), cancellable = true, remap = false)
    private void elysium$wear(ServerPlayer player, CallbackInfo ci) {
        ItemStack back = BackSlot.get(player);
        if (!elysium$glider(back)) return;
        back.hurtAndBreak(1, player, BackSlot.SLOT);
        ci.cancel();
    }

    @Unique
    private static boolean elysium$glider(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals("reliable_gliders:glider");
    }
}
