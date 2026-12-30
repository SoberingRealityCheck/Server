package dev.elysium.crafting.client.mixin;

import dev.elysium.crafting.ElysiumCrafting;
import dev.elysium.crafting.client.ElysiumCraftingClient;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.world.item.crafting.ExtendedRecipeBookCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla's "everything" pages are a fixed list, so ours is added after them. */
@Mixin(ClientRecipeBook.class)
abstract class ClientRecipeBookMixin {
    @Shadow private Map<ExtendedRecipeBookCategory, List<RecipeCollection>> collectionsByTab;

    @Inject(method = "rebuildCollections", at = @At("TAIL"))
    private void elysium_crafting$everything(CallbackInfo info) {
        Map<ExtendedRecipeBookCategory, List<RecipeCollection>> pages = new HashMap<>(collectionsByTab);
        pages.put(ElysiumCraftingClient.ALL, ElysiumCrafting.TABS.values().stream().flatMap(tab -> pages.getOrDefault(tab, List.of()).stream()).toList());
        collectionsByTab = Map.copyOf(pages);
    }
}
