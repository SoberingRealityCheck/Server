package dev.elysium.cloaks.client.mixin;

import dev.elysium.cloaks.BackSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The frame round the back slot, copied from the off hand's in the picture of the screen, so that it follows any resource pack. */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractContainerScreen<InventoryMenu> {
    private InventoryScreenMixin(InventoryMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void elysium$frame(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        for (Slot slot : menu.slots) {
            if (slot instanceof BackSlot.InMenu) {
                graphics.blit(RenderPipelines.GUI_TEXTURED, INVENTORY_LOCATION, leftPos + slot.x - 1, topPos + slot.y - 1, 76, 61, 18, 18, 256, 256);
            }
        }
    }
}
