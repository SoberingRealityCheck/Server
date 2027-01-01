package dev.elysium.mounts.mixin;

import dev.elysium.mounts.ElysiumMounts;
import dev.elysium.mounts.TackSlots;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractMountInventoryMenu;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Slots for horseshoes and saddlebags. They come after the player's own, so the game's numbering of the others holds. */
@Mixin(HorseInventoryMenu.class)
abstract class HorseInventoryMenuMixin extends AbstractMountInventoryMenu {
    @Unique private int elysium$shoes = -1, elysium$bags = -1;

    private HorseInventoryMenuMixin(int id, Inventory inventory, Container held, LivingEntity mount) { super(id, inventory, held, mount); }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/HorseInventoryMenu;addSlot(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;"))
    private Slot elysium$held(Slot slot) {
        return slot.container == mountContainer && ElysiumMounts.takesBags(mount) ? new TackSlots.Held((AbstractHorse) mount, slot) : slot;
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void elysium$tack(int id, Inventory inventory, Container held, AbstractHorse horse, int columns, CallbackInfo ci) {
        elysium$shoes = addSlot(new TackSlots.Shoes(horse)).index;
        if (ElysiumMounts.takesBags(horse)) elysium$bags = addSlot(new TackSlots.Bags(horse, held)).index;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot from = getSlot(index);
        if (!from.hasItem()) return ItemStack.EMPTY;
        int own = 2 + mountContainer.getContainerSize(), end = own + 36;                                   // the player's slots
        int to = index < own || index >= end ? -1 : elysium$free(elysium$shoes, from.getItem()) ? elysium$shoes : elysium$free(elysium$bags, from.getItem()) ? elysium$bags : -2;
        if (to == -2) return super.quickMoveStack(player, index);
        ItemStack stack = from.getItem(), was = stack.copy();
        // Off the animal: to the player, and not by way of another of the animal's slots.
        if (!(to == -1 ? moveItemStackTo(stack, own, end, true) : moveItemStackTo(stack, to, to + 1, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) from.setByPlayer(ItemStack.EMPTY);
        else from.setChanged();
        return was;
    }

    @Unique
    private boolean elysium$free(int index, ItemStack stack) {
        return index >= 0 && getSlot(index).isActive() && !getSlot(index).hasItem() && getSlot(index).mayPlace(stack);
    }
}
