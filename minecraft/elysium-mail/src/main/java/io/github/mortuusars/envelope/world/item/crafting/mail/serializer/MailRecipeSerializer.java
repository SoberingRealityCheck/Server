package io.github.mortuusars.envelope.world.item.crafting.mail.serializer;

import net.minecraft.world.item.ItemStackTemplate;
import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.component.PackageContents;
import io.github.mortuusars.envelope.world.item.crafting.mail.MailCraftingRecipe;
import io.github.mortuusars.envelope.world.item.crafting.mail.MailRecipe;
import io.github.mortuusars.envelope.world.mail.address.type.ServiceAddress;
import io.github.mortuusars.mortaar.serialization.Codecs;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import org.jetbrains.annotations.NotNull;

import java.util.function.Function;

public final class MailRecipeSerializer {
    private MailRecipeSerializer() {
    }

    public static <T extends MailCraftingRecipe> RecipeSerializer<T> of(Constructor<T> constructor) {
        MapCodec<T> codec = RecordCodecBuilder.mapCodec(i -> i.group(
              ServiceAddress.DEFINITION_CODEC
                    .fieldOf("address")
                    .forGetter(MailCraftingRecipe::getAddress),
              Ingredient.CODEC.listOf(1, PackageContents.SLOTS)
                    .fieldOf("ingredients")
                    .forGetter(MailCraftingRecipe::getIngredients),
              ItemStackTemplate.CODEC
                    .fieldOf("result")
                    .forGetter(MailCraftingRecipe::getResult),
              Codec.FLOAT
                    .optionalFieldOf("experience", 0.0f)
                    .forGetter(MailCraftingRecipe::getExperience)
        ).apply(i, constructor::create));

        StreamCodec<RegistryFriendlyByteBuf, T> streamCodec = StreamCodec.composite(
              ServiceAddress.STREAM_CODEC, MailCraftingRecipe::getAddress,
              Ingredient.CONTENTS_STREAM_CODEC
                    .apply(ByteBufCodecs.list(PackageContents.SLOTS)), MailCraftingRecipe::getIngredients,
              ItemStackTemplate.STREAM_CODEC, MailCraftingRecipe::getResult,
              ByteBufCodecs.FLOAT, MailCraftingRecipe::getExperience,
              constructor::create
        );
        return new RecipeSerializer<>(codec, streamCodec);
    }

    @FunctionalInterface
    public interface Constructor<T extends MailRecipe> {
        T create(ServiceAddress address, List<Ingredient> ingredients, ItemStackTemplate result, float experience);
    }
}
