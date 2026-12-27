package dev.elysium.earth.mixin;

import dev.elysium.earth.client.NoMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opening a world without the map crashed the game. */
@Mixin(WorldOpenFlows.class)
abstract class OpenWorldMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "openWorld(Ljava/lang/String;Ljava/lang/Runnable;)V", at = @At("HEAD"), cancellable = true)
    private void earth$needsMap(String name, Runnable back, CallbackInfo info) {
        if (NoMap.tell(minecraft, back)) info.cancel();
    }
}
