package io.github.mortuusars.envelope.client.gui.screen;

import net.minecraft.client.renderer.RenderPipelines;
import io.github.mortuusars.envelope.world.inventory.AbstractInHandContainerMenu;
import io.github.mortuusars.envelope.world.inventory.slot.DisabledSlot;
import io.github.mortuusars.envelope.world.inventory.slot.PickupOnlySlot;
import io.github.mortuusars.envelope.world.inventory.slot.PreviewSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public class AbstractInHandContainerScreen<T extends AbstractInHandContainerMenu> extends AbstractContainerScreen<T> {
    private final Identifier texture;

    public AbstractInHandContainerScreen(T menu, Inventory playerInventory, Component title, Identifier texture, int imageWidth, int imageHeight) {
        super(menu, playerInventory, title, imageWidth, imageHeight);
        this.texture = texture;
    }

    @Override
    public void init() {
        super.init();
        inventoryLabelY = imageHeight - 94;
    }

    public int getLeftPos() {
        return leftPos;
    }

    public int getTopPos() {
        return topPos;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        updateButtons();
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
    }

    protected void updateButtons() {

    }

    @Override
    public void extractBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(guiGraphics, mouseX, mouseY, partialTick);
        renderBg(guiGraphics, partialTick, mouseX, mouseY);
    }

    protected void renderBg(GuiGraphicsExtractor guiGraphics, float partialTick, int mouseX, int mouseY) {
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, leftPos, topPos, 0, 0, imageWidth, imageHeight, 256, 256);
    }

    @Override
    public void extractSlot(GuiGraphicsExtractor guiGraphics, Slot slot, int mouseX, int mouseY) {
        super.extractSlot(guiGraphics, slot, mouseX, mouseY);
        renderSlotOverlays(guiGraphics, slot);
    }

    protected void renderSlotOverlays(GuiGraphicsExtractor guiGraphics, Slot slot) {
        if (slot instanceof PreviewSlot) {
            guiGraphics.pose().pushMatrix();
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, PreviewSlot.OVERLAY_SPRITE, slot.x - 1, slot.y - 1, 18, 18);
            guiGraphics.pose().popMatrix();
        } else if (shouldRenderDisabledOverlayOver(slot)) {
            guiGraphics.pose().pushMatrix();
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, DisabledSlot.OVERLAY_SPRITE, slot.x - 1, slot.y - 1, 18, 18);
            guiGraphics.pose().popMatrix();
        }
    }

    protected boolean shouldRenderDisabledOverlayOver(Slot slot) {
        return slot instanceof DisabledSlot
              || slot instanceof PickupOnlySlot && !slot.hasItem()
              || (!slot.hasItem() && !slot.mayPickup(getMenu().getPlayer()));
    }
}
