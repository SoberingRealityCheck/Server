package io.github.mortuusars.envelope.world.item.crafting;

import net.minecraft.world.item.DyeColor;
import net.minecraft.core.component.DataComponents;
import java.util.Optional;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.SealStampItem;
import io.github.mortuusars.envelope.world.item.component.seal.SealMaterial;
import io.github.mortuusars.mortaar.resources.Resource;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.DyeItem;
import io.github.mortuusars.envelope.util.compat.EitherHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public class SealStampDyeingRecipe extends CustomRecipe {
    public boolean matches(CraftingInput input, Level level) {
        @Nullable SealStampItem stamp = null;
        ItemStack stampStack = ItemStack.EMPTY;
        @Nullable DyeColor dye = null;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof SealStampItem sealStampItem) {
                if (stamp != null) {
                    return false;
                }

                stamp = sealStampItem;
                stampStack = stack;
            } else if (stack.get(DataComponents.DYE) instanceof DyeColor dyeColor) {
                if (dye != null || !SealMaterial.WAX_COLORS.containsKey(dyeColor)) {
                    return false;
                }

                dye = dyeColor;
            }
        }

        return stamp != null && dye != null
              && stamp.canDyeWith(stampStack, dye);
    }

    public @NotNull ItemStack assemble(CraftingInput input) {
        @Nullable SealStampItem stamp = null;
        ItemStack stampStack = ItemStack.EMPTY;
        @Nullable DyeColor dye = null;

        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (stack.getItem() instanceof SealStampItem sealStampItem) {
                if (stamp != null) {
                    return ItemStack.EMPTY;
                }

                stamp = sealStampItem;
                stampStack = stack;
            } else if (stack.get(DataComponents.DYE) instanceof DyeColor dyeColor) {
                if (dye != null || !SealMaterial.WAX_COLORS.containsKey(dyeColor)) {
                    return ItemStack.EMPTY;
                }

                dye = dyeColor;
            }
        }

        if (stamp == null || dye == null || !stamp.canDyeWith(stampStack, dye)) {
            return ItemStack.EMPTY;
        }

        ItemStack finalStampStack = stampStack;
        @Nullable DyeColor finalDye = dye;

        @Nullable ResourceKey<SealMaterial> dyedMaterialKey = SealMaterial.fromDyeColor(dye);
        if (dyedMaterialKey == null) {
            return ItemStack.EMPTY;
        }

        return Optional.of(dyedMaterialKey)
              .map(material -> {
                  @Nullable Supplier<SealStampItem> dyedStamp = Envelope.Items.DYED_SEAL_STAMPS.get(finalDye);
                  if (dyedStamp == null) {
                      return ItemStack.EMPTY;
                  }
                  ItemStack result = finalStampStack.transmuteCopy(dyedStamp.get());
                  result.set(Envelope.DataComponents.SEAL_STAMP_MATERIAL, new EitherHolder<>(material));
                  return result;
              })
              .orElse(ItemStack.EMPTY);
    }

    @Override
    public @NotNull RecipeSerializer<SealStampDyeingRecipe> getSerializer() {
        return Envelope.RecipeSerializers.SEAL_STAMP_DYEING.get();
    }
}
