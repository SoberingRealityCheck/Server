package dev.elysium.routes.mixin;

import dev.elysium.routes.client.Frames;
import folk.sisby.antique_atlas.gui.TextBookmarkButton;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** The scale of the map, in blue ink on the book's ruler, is light on the sky table. */
@Mixin(value = TextBookmarkButton.class, remap = false)
public abstract class RulerMixin {
    @Redirect(method = "renderTooltip", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V"))
    private void elysium$scale(GuiGraphicsExtractor g, Font font, Component label, int x, int y, int color, boolean shadow) { Frames.scale(g, font, label, x, y, color, shadow); }
}
