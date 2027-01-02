package dev.elysium.screens.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Screen titles are a dark grey made for light grey panels, and can't be read on brown. Matcha turns a few of them black
 * in its language file; this does it for the rest, mods' screens and animals' own names included. Every kind of text ends up here.
 * 404040 is the game's own and most mods', 505050 and 303030 are Create's on its plain title bars,
 * 606060 is the mailbox's "Empty".
 */
@Mixin(GuiGraphicsExtractor.class)
abstract class LabelMixin {
    @ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int elysium$blackLabels(int colour) {
        return switch (colour) {
            case 0xFF404040, 0xFF505050, 0xFF303030, 0xFF606060 -> 0xFF000000;
            case 0xFF767676 -> 0xFFE2D3BA;   // the worldshaper's small captions: too light for black, too dark to read
            default -> colour;
        };
    }
}
