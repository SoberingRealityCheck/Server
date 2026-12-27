package dev.elysium.camp;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

/** What each player's satchel holds. One per player, however many camps a world has. */
final class Satchels {
    private static final int SIZE = 9;
    /** What a satchel holds the first time, and the slot of each. Mods that are absent are skipped. */
    private static final String[] FIRST = {"elysium_map:atlas", "elysium_guide:guidebook"};
    private static final int[] SLOTS = {3, 5};

    private Satchels() {}

    static void open(ServerPlayer player, BlockPos pos) {
        Record record = Record.of(player.level().getServer());
        SimpleContainer bag = new SimpleContainer(SIZE) {
            @Override public boolean stillValid(Player who) {
                return who.level().getBlockState(pos).is(ElysiumCamp.satchel) && who.isWithinBlockInteractionRange(pos, 4.0);
            }

            @Override public void setChanged() {
                super.setChanged();
                List<ItemStack> now = new ArrayList<>(SIZE);
                for (int i = 0; i < SIZE; i++) now.add(getItem(i).copy());
                record.keep(player.getUUID(), now);
            }
        };
        List<ItemStack> held = record.held(player.getUUID());
        if (held == null) held = first();
        for (int i = 0; i < Math.min(SIZE, held.size()); i++) bag.setItem(i, held.get(i).copy());
        player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new ChestMenu(MenuType.GENERIC_9x1, id, inventory, bag, 1),
                Component.translatable("block.elysium_camp.satchel")));
    }

    private static List<ItemStack> first() {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < SIZE; i++) items.add(ItemStack.EMPTY);
        for (int i = 0; i < FIRST.length; i++) {
            int slot = SLOTS[i];
            BuiltInRegistries.ITEM.getOptional(Identifier.parse(FIRST[i])).ifPresent(item -> items.set(slot, new ItemStack(item)));
        }
        return items;
    }
}
