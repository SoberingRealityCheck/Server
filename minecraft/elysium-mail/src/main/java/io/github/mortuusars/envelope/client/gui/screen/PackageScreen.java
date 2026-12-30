package io.github.mortuusars.envelope.client.gui.screen;

import net.minecraft.client.renderer.RenderPipelines;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.inventory.PackageMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class PackageScreen extends AbstractInHandContainerScreen<PackageMenu> {
    public static final Identifier TEXTURE = Envelope.resource("textures/gui/package.png");

    public PackageScreen(PackageMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, TEXTURE, 176, 178);
    }

    @Override
    public void init() {
        super.init();
    }

    @Override
    protected void renderBg(GuiGraphicsExtractor guiGraphics, float partialTick, int mouseX, int mouseY) {
        super.renderBg(guiGraphics, partialTick, mouseX, mouseY);

        if (getMenu().isDestroyedOnClose()) {
            guiGraphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, leftPos + 45, topPos + 17, 0, 178, 86, 64, 256, 256);
        }
    }
}