package io.github.mortuusars.envelope.world.item.crafting;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;

import java.util.List;

public final class ComponentTransferringRecipeSerializer {
    private ComponentTransferringRecipeSerializer() {
    }

    public static <T extends ComponentTransferringRecipe> RecipeSerializer<T> of(String sourceName, RecipeConstructor<T> constructor) {
        MapCodec<T> codec = RecordCodecBuilder.mapCodec(i -> i.group(
              Ingredient.CODEC.fieldOf(sourceName).forGetter(ComponentTransferringRecipe::getSourceIngredient),
              Ingredient.CODEC.listOf(1, 8).fieldOf("ingredients").forGetter(ComponentTransferringRecipe::getIngredients),
              ItemStackTemplate.CODEC.fieldOf("result").forGetter(ComponentTransferringRecipe::getResult)
        ).apply(i, constructor::create));
        StreamCodec<RegistryFriendlyByteBuf, T> streamCodec = StreamCodec.composite(
              Ingredient.CONTENTS_STREAM_CODEC, ComponentTransferringRecipe::getSourceIngredient,
              Ingredient.CONTENTS_STREAM_CODEC.apply(ByteBufCodecs.list(8)), ComponentTransferringRecipe::getIngredients,
              ItemStackTemplate.STREAM_CODEC, ComponentTransferringRecipe::getResult,
              constructor::create);
        return new RecipeSerializer<>(codec, streamCodec);
    }

    @FunctionalInterface
    public interface RecipeConstructor<T extends ComponentTransferringRecipe> {
        T create(Ingredient sourceIngredient, List<Ingredient> ingredients, ItemStackTemplate result);
    }
}
