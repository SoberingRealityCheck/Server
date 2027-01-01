package dev.elysium.routes.mixin;

import dev.elysium.routes.client.RouteScreen;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A table's own frame goes over the book's, and under the buttons. */
@Mixin(value = AtlasScreen.class, remap = false)
public abstract class AtlasScreenMixin {
    @Inject(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lfolk/sisby/antique_atlas/WorldAtlasData;isLoading()Z"))
    private void elysium$frame(GuiGraphicsExtractor g, int mouseX, int mouseY, float partial, CallbackInfo done) { if ((Object) this instanceof RouteScreen table) table.frame(g); }
}
