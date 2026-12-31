package dev.elysium.crafting.client.mixin;

import dev.elysium.crafting.StationMenu;
import dev.elysium.crafting.client.ElysiumCraftingClient;
import java.util.List;
import net.minecraft.client.gui.screens.recipebook.CraftingRecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent.TabInfo;
import net.minecraft.world.inventory.RecipeBookMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The same book with our pages in it, when it lies on one of our tables. */
@Mixin(CraftingRecipeBookComponent.class)
abstract class CraftingRecipeBookMixin {
    @ModifyArg(method = "<init>", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/recipebook/RecipeBookComponent;<init>(Lnet/minecraft/world/inventory/RecipeBookMenu;Ljava/util/List;)V"))
    private static List<TabInfo> elysium_crafting$pages(RecipeBookMenu menu, List<TabInfo> tabs) {
        return menu instanceof StationMenu ours ? ElysiumCraftingClient.tabs(ours.station) : tabs;
    }
}
