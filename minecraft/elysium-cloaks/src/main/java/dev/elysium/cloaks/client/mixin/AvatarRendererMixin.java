package dev.elysium.cloaks.client.mixin;

import dev.elysium.cloaks.client.Wardrobe;
import dev.elysium.cloaks.client.Worn;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void elysium$read(Avatar avatar, AvatarRenderState state, float partial, CallbackInfo ci) {
        Wardrobe.read(avatar, ((Worn) state).elysium$back(), partial, Minecraft.getInstance().getItemModelResolver());
    }
}
