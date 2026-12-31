package io.github.mortuusars.envelope.client.gui.tooltip;

import net.minecraft.util.ARGB;
import io.github.mortuusars.envelope.EnvelopeClient;
import io.github.mortuusars.envelope.world.item.component.seal.Seal;
import io.github.mortuusars.mortaar.client.Minecrft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;

public class SealTooltipComponent implements ClientTooltipComponent {
    protected final Seal seal;

    public SealTooltipComponent(Seal seal) {
        this.seal = seal;
    }

    @Override
    public int getWidth(Font font) {
        return 37 + font.width(seal.signature());
    }

    @Override
    public int getHeight(Font font) {
        return seal.lock()
              .map(lock -> lock.isLocked(Minecrft.level()) ? 35 : 34) // +1 pixel to make some room for lock tentacles
              .orElse(34);
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor guiGraphics) {
        EnvelopeClient.getSealRenderer().render(seal, guiGraphics, x, y);
    }

    @Override
    public void extractText(GuiGraphicsExtractor guiGraphics, Font font, int x, int y) {
        x += 36;
        y += 12;
        int mainColor = ARGB.srgbLerp(0.25f, seal.material().value().impressionPalette().highlight().tint(), 0xFFFFFFFF);
        int outlineColor = ARGB.srgbLerp(0.25f, seal.material().value().impressionPalette().side().tint(), 0xFF7F7F7F);
        int shadowColor = ARGB.srgbLerp(0.25f, seal.material().value().impressionPalette().shadow().tint(), 0xFF333333);
        guiGraphics.text(font, seal.signature(), x - 1, y, outlineColor, false);
        guiGraphics.text(font, seal.signature(), x - 1, y - 1, outlineColor, false);
        guiGraphics.text(font, seal.signature(), x, y - 1, outlineColor, false);
        guiGraphics.text(font, seal.signature(), x + 1, y - 1, outlineColor, false);
        guiGraphics.text(font, seal.signature(), x + 1, y, outlineColor, false);
        guiGraphics.text(font, seal.signature(), x, y + 1, outlineColor, false);
        guiGraphics.text(font, seal.signature(), x - 1, y + 1, outlineColor, false);

        guiGraphics.text(font, seal.signature(), x + 1, y + 1, shadowColor, false);

        guiGraphics.text(font, seal.signature(), x, y, mainColor, false);
    }
}
