package dev.elysium.mounts.mixin;

import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.TackSlots;
import dev.elysium.mounts.client.Gauge;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** Frames for our slots, drawn as the saddle's is so that they follow any resource pack. */
@Mixin(HorseInventoryScreen.class)
abstract class HorseInventoryScreenMixin extends AbstractMountInventoryScreen<HorseInventoryMenu> {
    private HorseInventoryScreenMixin(HorseInventoryMenu menu, Inventory inventory, Component title, int columns, LivingEntity mount) { super(menu, inventory, title, columns, mount); }

    /** The nine are ours to draw, further right and only with bags on. */
    @Inject(method = "getChestSlotsSpriteLocation", at = @At("HEAD"), cancellable = true)
    private void elysium$noChest(CallbackInfoReturnable<Identifier> cir) { if (ElysiumMounts.takesBags(mount)) cir.setReturnValue(null); }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        for (Slot slot : menu.slots)
            if ((slot instanceof TackSlots.Shoes || slot instanceof TackSlots.Bags || slot instanceof TackSlots.Held) && slot.isActive())
                extractSlot(graphics, leftPos + slot.x - 1, topPos + slot.y - 1);
        if (!(mount instanceof AbstractHorse m) || m instanceof net.minecraft.world.entity.animal.camel.Camel || !m.isTamed()) return;
        int x = leftPos + imageWidth - 8 - 45, y = topPos + 5;
        Gauge.trust(graphics, x, y, ElysiumMounts.trust(m), 1, 0.35f);
        if (mouseX >= x && mouseX < x + 45 && mouseY >= y && mouseY < y + 9) graphics.setTooltipForNextFrame(font, Component.translatable("elysium_mounts.trust"), mouseX, mouseY);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = super.getTooltipFromContainerItem(stack);
        if (!(hoveredSlot instanceof TackSlots.Bags) || minecraft.player == null || hoveredSlot.mayPickup(minecraft.player)) return lines;
        lines = new ArrayList<>(lines);
        lines.add(Component.translatable("elysium_mounts.bags_full").withStyle(ChatFormatting.GRAY));
        return lines;
    }
}
