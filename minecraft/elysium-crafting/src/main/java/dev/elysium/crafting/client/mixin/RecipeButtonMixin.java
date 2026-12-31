package dev.elysium.crafting.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.gui.screens.recipebook.RecipeBookPage;
import net.minecraft.client.gui.screens.recipebook.RecipeButton;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.util.context.ContextMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A button for a family of recipes flips through all of them, and a click makes whichever is showing. Once the player can
 * make any, it flips through those alone, as vanilla does only with the "craftable" filter on.
 */
@Mixin(RecipeButton.class)
abstract class RecipeButtonMixin {
    @ModifyVariable(method = "init", at = @At("HEAD"), argsOnly = true)
    private boolean elysium_crafting$craftableOnly(boolean filtering, @Local(argsOnly = true) RecipeCollection family) {
        return filtering || family.hasCraftable();
    }

    /** The ones left out count as seen, or the page's tab would go on bouncing for them. */
    @Inject(method = "init", at = @At("TAIL"))
    private void elysium_crafting$seen(RecipeCollection family, boolean filtering, RecipeBookPage page, ContextMap context, CallbackInfo info) {
        if (!family.hasCraftable()) return;
        for (var recipe : family.getSelectedRecipes(RecipeCollection.CraftableStatus.NOT_CRAFTABLE)) {
            if (page.getRecipeBook().willHighlight(recipe.id())) page.recipeShown(recipe.id());
        }
    }
}
