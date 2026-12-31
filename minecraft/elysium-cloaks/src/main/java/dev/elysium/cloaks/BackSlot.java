package dev.elysium.cloaks;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ArmorSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;

/**
 * The slot on a player's back. It is the game's own BODY slot, where horses and wolves wear armour: every player already
 * has one, which is saved, sent to others and dropped on death, but no screen shows it. So nothing new is stored in a
 * world, and what is worn there is still there if this mod is ever taken out.
 */
public final class BackSlot {
    public static final EquipmentSlot SLOT = EquipmentSlot.BODY;
    /** What may be worn there. Elytra and gliders still work in the chest slot as well. */
    public static final TagKey<Item> WORN = TagKey.create(Registries.ITEM, ElysiumCloaks.id("back"));
    public static final Identifier EMPTY = ElysiumCloaks.id("container/slot/back");

    private BackSlot() {}

    public static ItemStack get(LivingEntity wearer) { return wearer.getItemBySlot(SLOT); }

    public static boolean fits(ItemStack stack) { return stack.is(WORN); }

    /** An elytra or glider: made for the chest slot, and wearable here too. */
    public static boolean borrowed(ItemStack stack) {
        if (!fits(stack)) return false;
        Equippable e = stack.get(DataComponents.EQUIPPABLE);
        return e != null && e.slot() == EquipmentSlot.CHEST;
    }

    /** Gliders can't be put on by the game itself, so using one while standing does it here. In the air it stays in the hand. */
    static InteractionResult sling(Player player, Level level, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!fits(held) || held.has(DataComponents.EQUIPPABLE) || !player.onGround() || player.isSpectator()) return InteractionResult.PASS;
        ItemStack worn = get(player);
        player.setItemSlot(SLOT, held.copyAndClear());
        player.setItemInHand(hand, worn);
        player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1, 1);
        return InteractionResult.SUCCESS;
    }

    /** The slot in the inventory screen, above the off hand. */
    public static final class InMenu extends ArmorSlot {
        public InMenu(Inventory inventory, Player owner) {
            super(inventory, owner, SLOT, Inventory.SLOT_BODY_ARMOR, 77, 44, EMPTY);
        }

        @Override
        public boolean mayPlace(ItemStack stack) { return fits(stack); }
    }
}
