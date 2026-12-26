package io.github.pirut.chunks3.fabric.mixin;

import io.github.pirut.chunks3.client.CubicClient;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The cube and far terrain lines in the debug screen's left column. */
@Mixin(DebugScreenOverlay.class)
abstract class DebugScreenMixin {
    @Shadow public abstract boolean showDebugScreen();

    @Inject(method = "extractLines", at = @At("HEAD"))
    private void chunks3$cubicLines(GuiGraphicsExtractor graphics, List<String> lines, boolean left, CallbackInfo info) {
        if (left && showDebugScreen()) CubicClient.debugText(lines);
    }
}
