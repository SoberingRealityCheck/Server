package io.github.mortuusars.envelope.client.gui.tooltip;

import net.minecraft.client.renderer.RenderPipelines;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.component.PackageContents;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public class PackageTooltipComponent implements ClientTooltipComponent {
    public static final Identifier BACKGROUND_SPRITE = Envelope.resource("tooltip/package/background");
    protected static final int BG_WIDTH = 58;
    protected static final int BG_HEIGHT = 40;

    protected final PackageContents packageContents;

    public PackageTooltipComponent(PackageContents packageContents) {
        this.packageContents = packageContents;
    }

    @Override
    public int getWidth(Font font) {
        return BG_WIDTH;
    }

    @Override
    public int getHeight(Font font) {
        return BG_HEIGHT + 3;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor guiGraphics) {
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND_SPRITE, x, y, BG_WIDTH, BG_HEIGHT);

        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 3; column++) {
                int slotIndex = (column + row * 3);
                int slotX = x + column * 18 + 3;
                int slotY = y + row * 18 + 3;
                ItemStack stack = packageContents.getItem(slotIndex);
                guiGraphics.item(stack, slotX, slotY, slotIndex);
                guiGraphics.itemDecorations(font, stack, slotX, slotY);
            }
        }
    }
}
