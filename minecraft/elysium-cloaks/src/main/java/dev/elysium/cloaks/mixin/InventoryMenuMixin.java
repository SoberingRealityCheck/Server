package dev.elysium.cloaks.mixin;

import dev.elysium.cloaks.BackSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds the slot to the player's inventory screen, after the game's own, and shift-clicking in and out of it. */
@Mixin(InventoryMenu.class)
public abstract class InventoryMenuMixin extends AbstractContainerMenu {
    @Unique private Slot elysium$back;

    private InventoryMenuMixin(MenuType<?> type, int id) { super(type, id); }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void elysium$add(Inventory inventory, boolean active, Player owner, CallbackInfo ci) {
        elysium$back = addSlot(new BackSlot.InMenu(inventory, owner));
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void elysium$move(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        Slot from = slots.get(index);
        if (!from.hasItem()) return;
        boolean off = from == elysium$back;
        boolean on = index >= InventoryMenu.INV_SLOT_START && index <= InventoryMenu.SHIELD_SLOT
                && !elysium$back.hasItem() && BackSlot.fits(from.getItem());
        if (!off && !on) return;
        ItemStack stack = from.getItem(), before = stack.copy();
        int to = off ? InventoryMenu.INV_SLOT_START : elysium$back.index;
        if (off && !from.mayPickup(player) || !moveItemStackTo(stack, to, off ? InventoryMenu.USE_ROW_SLOT_END : to + 1, false)) {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }
        if (stack.isEmpty()) from.setByPlayer(ItemStack.EMPTY, before);
        else from.setChanged();
        from.onTake(player, stack);
        cir.setReturnValue(before);
    }
}
