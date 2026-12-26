package dev.elysium.atlas.mixin.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.permissions.Permissions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * JEI gives every recipe away, so only operators get it (in singleplayer: worlds with cheats); everyone else learns
 * recipes from the vanilla book, see {@link dev.elysium.atlas.RecipeUnlocks}. JEI starts when a server's recipes arrive,
 * before the client hears whether the player is an operator, and tries again whenever a screen opens: so it comes with
 * the first screen after joining or being made one, and goes with the first after being demoted.
 */
@Pseudo
@Mixin(targets = "mezz.jei.fabric.startup.ClientLifecycleHandler", remap = false)
abstract class JeiOperatorMixin {
    @Shadow private boolean running;
    @Shadow private void stopJei() {}

    private static boolean elysium_atlas$operator() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    @Inject(method = "startJei", at = @At("HEAD"), cancellable = true, require = 1)
    private void elysium_atlas$operatorsOnly(CallbackInfo ci) {
        if (!elysium_atlas$operator()) ci.cancel();
    }

    /** What runs after each screen opens. */
    @Inject(method = "lambda$registerEvents$1", at = @At("HEAD"), cancellable = true, require = 1)
    private void elysium_atlas$screenOpened(CallbackInfo ci) {
        if (elysium_atlas$operator()) return;
        if (running) stopJei();
        ci.cancel();
    }
}
