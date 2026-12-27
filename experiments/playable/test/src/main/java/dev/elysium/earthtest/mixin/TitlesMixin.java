package dev.elysium.earthtest.mixin;

import dev.elysium.earthtest.JoinClient;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notes the place titles the client is told of and really puts up, for JoinTest. */
@Pseudo
@Mixin(targets = "dev.elysium.guide.client.Titles", remap = false)
public class TitlesMixin {
    @Inject(method = "arrived", at = @At("HEAD"))
    private static void earthtest$told(Identifier place, CallbackInfo ci) { JoinClient.told = place.toString(); }

    @Inject(method = "announce", at = @At("RETURN"))
    private static void earthtest$shown(CallbackInfoReturnable<Boolean> shown) { if (shown.getReturnValue()) JoinClient.titles.add(JoinClient.told); }
}
