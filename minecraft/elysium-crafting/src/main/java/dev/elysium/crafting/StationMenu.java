package dev.elysium.crafting;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.MenuType;

/** The crafting table's grid; {@link dev.elysium.crafting.mixin.CraftingMenuMixin} picks which recipes work in it. */
public class StationMenu extends CraftingMenu {
    public final Station station;
    private final ContainerLevelAccess table;

    public StationMenu(Station station, int id, Inventory inventory) { this(station, id, inventory, ContainerLevelAccess.NULL); }

    public StationMenu(Station station, int id, Inventory inventory, ContainerLevelAccess table) {
        super(id, inventory, table);
        this.station = station;
        this.table = table;
    }

    @Override public MenuType<?> getType() { return station.menu; }

    @Override public boolean stillValid(Player player) { return stillValid(table, player, station.block()); }
}
