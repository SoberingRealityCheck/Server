package dev.elysium.routes.mixin;

import dev.elysium.routes.client.RouteScreen;
import folk.sisby.antique_atlas.gui.AtlasRenderer;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import folk.sisby.antique_atlas.util.DrawUtil;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A table's own frame goes over the book's, and under the buttons. */
@Mixin(value = AtlasScreen.class, remap = false)
public abstract class AtlasScreenMixin {
    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lfolk/sisby/antique_atlas/WorldAtlasData;isLoading()Z"))
    private void elysium$frame(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial, CallbackInfo done) { if ((Object) this instanceof RouteScreen table) table.frame(g); }

    /** No book on a table: where it would lay its pages, one sheet, and nowhere else its edges or the fold down its middle. */
    private boolean elysium$sheet(GuiGraphicsExtractor g, Identifier book) {
        if (!((Object) this instanceof RouteScreen table)) return false;
        if (book.equals(AtlasRenderer.BOOK) || book.equals(AtlasRenderer.BOOK_FULLSCREEN)) table.sheet(g);
        else if (book.equals(AtlasRenderer.BOOK_FRAME) || book.equals(AtlasRenderer.BOOK_FRAME_FULLSCREEN)) table.folds(g);
        return true;
    }
    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private void elysium$wide(GuiGraphicsExtractor g, RenderPipeline how, Identifier book, int x, int y, int w, int h) { if (!elysium$sheet(g, book)) g.blitSprite(how, book, x, y, w, h); }
    @Redirect(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lfolk/sisby/antique_atlas/util/DrawUtil;texture(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIIIIII)V"))
    private void elysium$small(GuiGraphicsExtractor g, Identifier book, int x, int y, int u, int v, int w, int h, int tw, int th) { if (!elysium$sheet(g, book)) DrawUtil.texture(g, book, x, y, u, v, w, h, tw, th); }

    /** The name of the place stands beside a table's tabs, not behind them. */
    @ModifyArg(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"), index = 2)
    private int elysium$head(int x) { return (Object) this instanceof RouteScreen table ? table.headX() : x; }
}
