package dev.elysium.mounts;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** What HorseInventoryMenuMixin adds to an animal's inventory: a slot for horseshoes, one for saddlebags, and the nine the bags hold. */
public final class TackSlots {
    private static final Identifier SHOE = ElysiumMounts.id("container/slot/horseshoes"), BAG = ElysiumMounts.id("container/slot/saddlebags");
    /** Under the saddle and the armor; and beside the picture of the animal, with what the bags hold to its right. */
    public static final int SHOE_X = 8, SHOE_Y = 54, BAG_X = 80, BAG_Y = 18, HELD_RIGHT = 22;

    private TackSlots() {}

    public static final class Shoes extends ArmorSlot {
        private final AbstractHorse mount;

        public Shoes(AbstractHorse mount) {
            super(mount.createEquipmentSlotContainer(EquipmentSlot.FEET), mount, EquipmentSlot.FEET, 0, SHOE_X, SHOE_Y, SHOE);
            this.mount = mount;
        }

        /** Only on animals that can wear them: an elk has no use for the slot. */
        @Override public boolean isActive() { return mount.isEquippableInSlot(new ItemStack(ElysiumMounts.IRON_SHOES), EquipmentSlot.FEET); }
    }

    public static final class Bags extends Slot {
        private final AbstractHorse mount;
        private final Container held;

        public Bags(AbstractHorse mount, Container held) {
            super(new Worn(mount), 0, BAG_X, BAG_Y);
            this.mount = mount;
            this.held = held;
        }

        @Override public boolean mayPlace(ItemStack stack) { return stack.is(ElysiumMounts.SADDLEBAGS) && mount.isTamed() && !mount.isBaby(); }
        /** They come off empty, so that nothing in them can be lost. */
        @Override public boolean mayPickup(Player player) { return held.isEmpty(); }
        @Override public int getMaxStackSize() { return 1; }
        @Override public Identifier getNoItemIcon() { return BAG; }

        @Override
        public void setByPlayer(ItemStack stack, ItemStack previous) {
            if (!stack.isEmpty() && previous.isEmpty() && !mount.level().isClientSide()) mount.playSound(SoundEvents.DONKEY_CHEST, 1, 1.1f);
            super.setByPlayer(stack, previous);
        }
    }

    /** One of the nine: there while the animal wears bags. */
    public static final class Held extends Slot {
        private final AbstractHorse mount;

        public Held(AbstractHorse mount, Slot usual) {
            super(usual.container, usual.getContainerSlot(), usual.x + HELD_RIGHT, usual.y);
            this.mount = mount;
        }

        @Override public boolean isActive() { return ElysiumMounts.hasBags(mount); }
        @Override public boolean mayPlace(ItemStack stack) { return isActive() && super.mayPlace(stack); }
    }

    /** The bags on the animal, asked for anew each time: two players may have it open at once. */
    private record Worn(AbstractHorse mount) implements Container {
        @Override public int getContainerSize() { return 1; }
        @Override public boolean isEmpty() { return !ElysiumMounts.hasBags(mount); }
        @Override public ItemStack getItem(int slot) { return isEmpty() ? ItemStack.EMPTY : new ItemStack(ElysiumMounts.SADDLEBAGS); }
        @Override public ItemStack removeItem(int slot, int count) { return count > 0 ? removeItemNoUpdate(slot) : ItemStack.EMPTY; }
        @Override public ItemStack removeItemNoUpdate(int slot) { ItemStack was = getItem(slot); setItem(slot, ItemStack.EMPTY); return was; }
        @Override public void setItem(int slot, ItemStack stack) {
            if (stack.isEmpty() != isEmpty()) ((AttachmentTarget) mount).setAttached(ElysiumMounts.BAGS, stack.isEmpty() ? null : true);
        }
        @Override public void setChanged() {}
        @Override public boolean stillValid(Player player) { return true; }
        @Override public void clearContent() { setItem(0, ItemStack.EMPTY); }
    }
}
