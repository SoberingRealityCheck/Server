package dev.elysium.cloaks.client.mixin;

import dev.elysium.cloaks.BackSlot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Creative's own inventory page puts every slot it does not know under the hotbar: ours goes right of the armour. */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativeScreenMixin extends AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu> {
    @Unique private static final int X = 127, Y = 20;
    @Unique private static final Identifier elysium$PAGE = Identifier.withDefaultNamespace("textures/gui/container/creative_inventory/tab_inventory.png");

    private CreativeScreenMixin(CreativeModeInventoryScreen.ItemPickerMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    @Inject(method = "selectTab", at = @At("TAIL"))
    private void elysium$place(CreativeModeTab tab, CallbackInfo ci) {
        if (tab.getType() != CreativeModeTab.Type.INVENTORY) return;
        var real = minecraft.player.inventoryMenu.slots;
        for (int i = 0; i < real.size() && i < menu.slots.size(); i++) {
            if (!(real.get(i) instanceof BackSlot.InMenu)) continue;
            Slot shown = menu.slots.get(i);
            ((SlotPlace) shown).elysium$x(X);
            ((SlotPlace) shown).elysium$y(Y);
        }
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void elysium$frame(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        if (((CreativeModeInventoryScreen) (Object) this).isInventoryOpen()) {
            graphics.blit(RenderPipelines.GUI_TEXTURED, elysium$PAGE, leftPos + X - 1, topPos + Y - 1, 34, 19, 18, 18, 256, 256); // the off hand's frame
        }
    }
}
