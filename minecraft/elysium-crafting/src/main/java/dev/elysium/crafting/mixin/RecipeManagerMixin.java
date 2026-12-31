package dev.elysium.crafting.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.crafting.Engineering;
import java.util.List;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Files our recipes under our own pages of the recipe book. */
@Mixin(RecipeManager.class)
abstract class RecipeManagerMixin {
    @ModifyExpressionValue(method = "unpackRecipeInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/Recipe;recipeBookCategory()Lnet/minecraft/world/item/crafting/RecipeBookCategory;"))
    private static RecipeBookCategory elysium_crafting$page(RecipeBookCategory vanilla, @Local RecipeHolder<?> recipe) {
        return Engineering.only(recipe) ? Engineering.station(recipe).pages.get(Engineering.page(recipe)) : vanilla;
    }

    @ModifyExpressionValue(method = "unpackRecipeInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/Recipe;display()Ljava/util/List;"))
    private static List<RecipeDisplay> elysium_crafting$madeHere(List<RecipeDisplay> displays, @Local RecipeHolder<?> recipe) {
        return Engineering.only(recipe) ? displays.stream().map(d -> Engineering.at(Engineering.station(recipe), d)).toList() : displays;
    }

    @ModifyExpressionValue(method = "unpackRecipeInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/Recipe;group()Ljava/lang/String;"))
    private static String elysium_crafting$family(String group, @Local RecipeHolder<?> recipe) {
        return Engineering.only(recipe) ? Engineering.group(recipe.id().identifier(), group) : group;
    }
}
