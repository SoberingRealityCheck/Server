package dev.elysium.crafting.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.crafting.Engineering;
import dev.elysium.crafting.EngineeringMenu;
import java.util.Optional;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Every grid a player crafts in by hand comes through here: ours takes only listed recipes, the others all the rest. */
@Mixin(CraftingMenu.class)
abstract class CraftingMenuMixin {
    @WrapOperation(method = "slotChangedCraftingGrid", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/crafting/RecipeManager;getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/crafting/RecipeHolder;)Ljava/util/Optional;"))
    private static Optional<RecipeHolder<CraftingRecipe>> elysium_crafting$ofThisTable(RecipeManager recipes, RecipeType<CraftingRecipe> type, RecipeInput grid,
            Level level, RecipeHolder<CraftingRecipe> hint, Operation<Optional<RecipeHolder<CraftingRecipe>>> find, @Local(argsOnly = true) AbstractContainerMenu menu) {
        boolean ours = menu instanceof EngineeringMenu;
        Optional<RecipeHolder<CraftingRecipe>> first = find.call(recipes, type, grid, level, hint != null && Engineering.fits(hint, ours) ? hint : null);
        if (first.isEmpty() || Engineering.fits(first.get(), ours)) return first;
        return ((RecipesAccessor) recipes).elysium_crafting$recipes().getRecipesFor(type, (CraftingInput) grid, level).filter(r -> Engineering.fits(r, ours)).findFirst();
    }
}
