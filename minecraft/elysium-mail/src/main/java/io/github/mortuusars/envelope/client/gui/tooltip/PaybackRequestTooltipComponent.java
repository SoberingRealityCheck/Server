package io.github.mortuusars.envelope.client.gui.tooltip;

import net.minecraft.client.renderer.RenderPipelines;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.util.Colors;
import io.github.mortuusars.envelope.world.inventory.StackIngredient;
import io.github.mortuusars.envelope.world.item.component.PaybackDuration;
import io.github.mortuusars.envelope.world.item.component.PaybackRequest;
import net.minecraft.util.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public record PaybackRequestTooltipComponent(PaybackRequest paybackRequest) implements ClientTooltipComponent {
    public static final Identifier SLOT_SPRITE = Envelope.resource("tooltip/payback/slot");

    @Override
    public int getWidth(Font font) {
        return 18 + (18 * paybackRequest().items().size()) + 5;
    }

    @Override
    public int getHeight(Font font) {
        return 26;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor guiGraphics) {
        ItemStack tagPreview = new ItemStack(Envelope.Items.PAYBACK_TAG.get());
        tagPreview.set(Envelope.DataComponents.PAYBACK_TAG_CONTENTS, PaybackRequest.createDefault(paybackRequest().duration()));
        guiGraphics.fakeItem(tagPreview, x - 1, y + 4, 0);

        int slots = paybackRequest().items().size();

        for (int i = 0; i < slots; i++) {
            StackIngredient ingredient = paybackRequest().items().get(i);
            ItemStack stack = ingredient.getRollingDisplayedStack();

            int slotX = x + 17 + 3 + (i * 18);
            int slotY = y + 3;

            if (i == 0) {
                guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, 24, 24, 0, 0, slotX - 3, y, 3, 24);
            }

            if (i == slots - 1) {
                guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, 24, 24, 21, 0, slotX + 18, y, 3, 24);
            }

            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, 24, 24, 3, 0, slotX, y, 18, 24);
            guiGraphics.fakeItem(stack, slotX + 1, slotY + 1, 0);
            guiGraphics.itemDecorations(font, stack, slotX + 1, slotY + 1);

            if (ingredient.items().unwrapKey().isPresent()) {
                guiGraphics.text(font, "#", slotX + 1 + 19 - 2 - font.width("#"), y + 1, Colors.WHITE, true);
            }
        }
    }
}
