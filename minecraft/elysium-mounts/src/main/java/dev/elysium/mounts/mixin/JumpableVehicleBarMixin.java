package dev.elysium.mounts.mixin;

import dev.elysium.mounts.client.Bags;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.contextualbar.JumpableVehicleBar;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The jump bar shows the mount's wind, pale, while there is no jump to show and some of it is spent. */
@Mixin(JumpableVehicleBar.class)
abstract class JumpableVehicleBarMixin {
    @Shadow private Minecraft minecraft;

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void elysium$wind(GuiGraphicsExtractor g, DeltaTracker delta, CallbackInfo ci) {
        float wind = Bags.wind();
        if (wind >= 1 || minecraft.player.getJumpRidingScale() > 0) return;
        var bar = (net.minecraft.client.gui.contextualbar.ContextualBar) this;
        g.enableScissor(bar.left(minecraft.getWindow()), bar.top(minecraft.getWindow()), bar.left(minecraft.getWindow()) + Math.round(182 * wind), bar.top(minecraft.getWindow()) + 5);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/experience_bar_progress"), bar.left(minecraft.getWindow()), bar.top(minecraft.getWindow()), 182, 5,
                wind < 0.3f ? 0xFFE0906A : 0xFFE8E2C8);
        g.disableScissor();
    }
}
