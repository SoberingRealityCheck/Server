package dev.elysium.combat.mixin;

import dev.elysium.combat.Sweep;
import dev.elysium.combat.client.Sweeping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.component.PiercingWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
    /** Your own sweep starts at the click; the server judges it by the same rule. */
    @Inject(method = "piercingAttack", at = @At("HEAD"))
    private void elysium$sweep(PiercingWeapon weapon, CallbackInfo ci) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || !Sweep.next(p)) return;
        Sweep.spend(p);
        Sweeping.begin(p.getId());
        p.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1, 0.8F);
    }
}
