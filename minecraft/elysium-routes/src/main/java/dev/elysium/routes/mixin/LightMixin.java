package dev.elysium.routes.mixin;

import dev.elysium.routes.client.Lights;
import folk.sisby.antique_atlas.util.DrawUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** All the atlas's icons are drawn here, whatever they are: on the sky table, as light. */
@Mixin(value = DrawUtil.class, remap = false)
public abstract class LightMixin {
    @Inject(method = "texture(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIIIIIII)V", at = @At("HEAD"), cancellable = true)
    private static void elysium$light(GuiGraphicsExtractor g, Identifier picture, int x, int y, int u, int v, int w, int h, int tw, int th, int tint, CallbackInfo done) {
        if (!Lights.on()) return;
        g.blit(RenderPipelines.GUI_TEXTURED, Lights.of(picture, tint), x, y, u, v, w, h, tw, th, Lights.tint(tint));
        done.cancel();
    }
}
