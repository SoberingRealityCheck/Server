package dev.elysium.earth.mixin;

import dev.elysium.earth.client.NoMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.CreateWorldCallback;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Making a world without the map crashed the game, and left the folder of a world that never was. */
@Mixin(CreateWorldScreen.class)
abstract class NewWorldMixin {
    @Inject(method = "openFresh(Lnet/minecraft/client/Minecraft;Ljava/lang/Runnable;Lnet/minecraft/client/gui/screens/worldselection/CreateWorldCallback;)V", at = @At("HEAD"), cancellable = true)
    private static void earth$needsMap(Minecraft game, Runnable back, CreateWorldCallback create, CallbackInfo info) {
        if (NoMap.tell(game, back)) info.cancel();
    }

    /** Making a copy of a world comes this way. */
    @Inject(method = "onCreate()V", at = @At("HEAD"), cancellable = true)
    private void earth$copyNeedsMap(CallbackInfo info) {
        CreateWorldScreen self = (CreateWorldScreen) (Object) this;
        if (NoMap.tell(Minecraft.getInstance(), self::popScreen)) info.cancel();
    }
}
