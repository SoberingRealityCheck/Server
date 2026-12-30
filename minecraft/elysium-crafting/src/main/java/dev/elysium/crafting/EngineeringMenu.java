package dev.elysium.crafting;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;

/** The crafting table's grid; {@link dev.elysium.crafting.mixin.CraftingMenuMixin} picks which recipes work in it. */
public class EngineeringMenu extends CraftingMenu {
    private final ContainerLevelAccess table;

    public EngineeringMenu(int id, Inventory inventory) { this(id, inventory, ContainerLevelAccess.NULL); }

    public EngineeringMenu(int id, Inventory inventory, ContainerLevelAccess table) {
        super(id, inventory, table);
        this.table = table;
    }

    @Override public MenuType<?> getType() { return ElysiumCrafting.MENU; }

    @Override public boolean stillValid(Player player) { return stillValid(table, player, ElysiumCrafting.TABLE); }
}
