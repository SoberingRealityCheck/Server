package dev.elysium.menu.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LogoRenderer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LogoRenderer.class)
abstract class LogoRendererMixin {
    // Cancelling also drops the edition line ("Java Edition", or Matcha's "Matcha Flavoured" over it).
    // One texture pixel is one GUI pixel, so every GUI scale enlarges it by a whole number.
    private static final Identifier TITLE =
            Identifier.fromNamespaceAndPath("elysium_menu", "textures/gui/title/elysium.png");
    private static final int WIDTH = 256;
    private static final int HEIGHT = 80;
    private static final int ABOVE = 26;    // the arc starts this far above the vanilla logo's top

    @Shadow @Final private boolean keepLogoThroughFade;

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IFI)V",
            at = @At("HEAD"), cancellable = true)
    private void elysium$title(GuiGraphicsExtractor graphics, int width, float alpha, int y, CallbackInfo info) {
        int color = ARGB.white(keepLogoThroughFade ? 1.0F : alpha);
        graphics.blit(RenderPipelines.GUI_TEXTURED, TITLE, width / 2 - WIDTH / 2, y - ABOVE,
                0.0F, 0.0F, WIDTH, HEIGHT, WIDTH, HEIGHT, color);
        info.cancel();
    }
}
