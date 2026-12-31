package dev.elysium.gear.mixin;

import dev.elysium.gear.CarbonLeather;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraft.world.item.equipment.Equippable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A carbon item can't be upgraded again, so a second go can't eat a template for nothing; and only Tattered Leather becomes Carbon Leather. */
@Mixin(SmithingTransformRecipe.class)
public class SmithingMixin {
    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/SmithingRecipeInput;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"), cancellable = true)
    private void elysium$onlyOnce(SmithingRecipeInput input, CallbackInfoReturnable<ItemStack> cir) {
        ItemStack made = cir.getReturnValue();
        if (carbon(input.base()) && carbon(made) || CarbonLeather.is(made) && !tattered(input.base())) cir.setReturnValue(ItemStack.EMPTY);
    }

    /** Matcha's Sturdy Leather is the same item with another look. */
    private static boolean tattered(ItemStack stack) {
        Equippable worn = stack.get(DataComponents.EQUIPPABLE);
        return worn != null && worn.assetId().isPresent() && worn.assetId().get().identifier().equals(Identifier.withDefaultNamespace("leather"));
    }

    private static boolean carbon(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr("elysium_carbon", false);
    }
}
