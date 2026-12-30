package dev.elysium.crafting.client;

import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingMenu;

/** The crafting table's screen. Matcha paints over where its title goes, so ours stands on the right, above the result. */
public class EngineeringScreen extends CraftingScreen {
    public EngineeringScreen(CraftingMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    @Override protected void init() {
        super.init();
        titleLabelX = imageWidth - 8 - font.width(title);
    }
}
