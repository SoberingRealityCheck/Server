package dev.elysium.gear.mixin;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A carbon glider can't be upgraded again, so a second go can't eat a template for nothing. */
@Mixin(SmithingTransformRecipe.class)
public class SmithingMixin {
    @Inject(method = "assemble(Lnet/minecraft/world/item/crafting/SmithingRecipeInput;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("RETURN"), cancellable = true)
    private void elysium$onlyOnce(SmithingRecipeInput input, CallbackInfoReturnable<ItemStack> cir) {
        if (carbon(input.base()) && carbon(cir.getReturnValue())) cir.setReturnValue(ItemStack.EMPTY);
    }

    private static boolean carbon(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr("elysium_carbon", false);
    }
}
