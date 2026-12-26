package dev.elysium.thermal.mixin;

import dev.elysium.thermal.Columns;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Reliable Gliders already lifts a glider over fire. A vent counts too, so the glider opens while rising. */
@Pseudo
@Mixin(targets = "com.evandev.reliable_gliders.item.GliderItem", remap = false)
public class GliderMixin {
    @Inject(method = "hasUpdraft", at = @At("HEAD"), cancellable = true, remap = false)
    private static void elysium$vent(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (Columns.at(player) != null) cir.setReturnValue(true);
    }
}
