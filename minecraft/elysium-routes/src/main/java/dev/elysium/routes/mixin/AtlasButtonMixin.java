package dev.elysium.routes.mixin;

import dev.elysium.routes.client.Frames;
import folk.sisby.antique_atlas.gui.BookmarkButton;
import folk.sisby.antique_atlas.util.DrawUtil;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** On a table the atlas's bookmarks are made of what the table is made of. */
@Mixin(value = BookmarkButton.class, remap = false)
public abstract class AtlasButtonMixin {
    private static final String TEXTURE = "Lfolk/sisby/antique_atlas/util/DrawUtil;texture(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIIIIIII)V";

    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = TEXTURE))
    private void elysium$tag(GuiGraphicsExtractor g, Identifier texture, int x, int y, int u, int v, int w, int h, int tw, int th, int tint) { Frames.texture(g, texture, x, y, u, v, w, h, tw, th, tint); }

    @Redirect(method = "drawIcon", at = @At(value = "INVOKE", target = TEXTURE))
    private void elysium$icon(GuiGraphicsExtractor g, Identifier texture, int x, int y, int u, int v, int w, int h, int tw, int th, int tint) { DrawUtil.texture(g, texture, x, y, u, v, w, h, tw, th, Frames.icon(tint)); }
}
