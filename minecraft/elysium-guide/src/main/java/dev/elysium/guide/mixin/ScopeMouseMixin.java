package dev.elysium.guide.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.guide.client.Scope;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Through the spyglass the wheel zooms and leaves the hotbar alone, and the view turns as slowly as it is close. */
@Mixin(MouseHandler.class)
public abstract class ScopeMouseMixin {
    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void elysium_guide$zoom(long window, double x, double y, CallbackInfo ci) {
        if (Scope.scrolled(y)) ci.cancel();
    }

    @WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
    private void elysium_guide$turn(LocalPlayer player, double x, double y, Operation<Void> turn) {
        double k = Scope.turning();
        turn.call(player, x * k, y * k);
    }
}
