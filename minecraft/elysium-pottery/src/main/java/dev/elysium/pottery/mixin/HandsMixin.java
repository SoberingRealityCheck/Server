package dev.elysium.pottery.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.pottery.client.ThrowScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class HandsMixin {
    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void elysium$busy(float partial, PoseStack pose, SubmitNodeCollector to, LocalPlayer player, int light, CallbackInfo ci) { if (ThrowScreen.open != null) ci.cancel(); }
}
