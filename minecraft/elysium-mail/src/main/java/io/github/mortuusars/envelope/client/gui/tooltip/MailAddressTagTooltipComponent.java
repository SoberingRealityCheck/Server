package io.github.mortuusars.envelope.client.gui.tooltip;

import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.util.Colors;
import io.github.mortuusars.envelope.world.mail.address.Address;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class MailAddressTagTooltipComponent implements ClientTooltipComponent {


    private final @NotNull Component component;

    public MailAddressTagTooltipComponent(Address address) {
        component = address.format().withIcon()
              .withIconColor(Colors.ADDRESS_NEUTRAL)
              .withColor(Colors.ADDRESS_NEUTRAL).toComponent();
    }

    @Override
    public int getWidth(Font font) {
        return 19 + font.width(component);
    }

    @Override
    public int getHeight(Font font) {
        return 16;
    }

    @Override
    public void extractImage(Font font, int x, int y, int width, int height, GuiGraphicsExtractor guiGraphics) {
        guiGraphics.fakeItem(new ItemStack(Envelope.Items.ADDRESS_TAG.get()), x - 1, y - 1, 0);
    }

    @Override
    public void extractText(GuiGraphicsExtractor guiGraphics, Font font, int x, int y) {
        guiGraphics.text(font, component, x + 18, y + 3, 0xFFFFFFFF, true);
    }
}
