package io.github.mortuusars.envelope.world.item.crafting.mail;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.component.PackageContents;
import io.github.mortuusars.envelope.world.item.component.PaybackSubject;
import io.github.mortuusars.envelope.world.item.component.ServiceLetterMeaning;
import io.github.mortuusars.envelope.world.item.component.mail.log.DeliveryRecord;
import io.github.mortuusars.envelope.world.item.mail.Mail;
import io.github.mortuusars.envelope.world.mail.address.type.ServiceAddress;
import io.github.mortuusars.mortaar.serialization.Codecs;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public class MailPaybackRequestCancelingRecipe extends CustomMailRecipe {
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final ServiceLetterMeaning LETTER_MEANING_CANCEL_REPORT =
          new ServiceLetterMeaning(Envelope.resource("mail_service/payback_request_cancel_report"));

    private final List<Ingredient> ingredients;
    private final Optional<Component> info = Optional.of(Component.translatable("recipe.envelope.mailing.mail_service.payback_cancelling.info"));

    public MailPaybackRequestCancelingRecipe(ServiceAddress address, List<Ingredient> ingredients) {
        super(address);
        this.ingredients = ingredients;
    }

    @Override
    public @NotNull List<Ingredient> getIngredients() {
        return ingredients;
    }

    @Override
    public @NotNull RecipeSerializer<MailPaybackRequestCancelingRecipe> getSerializer() {
        return Envelope.RecipeSerializers.MAIL_PAYBACK_REQUEST_CANCELING.get();
    }

    @Override
    public boolean isOneCraftPerDelivery() {
        return true;
    }

    @Override
    public Optional<Component> getInfo() {
        return info;
    }

    @Override
    public @NotNull ItemStack getResultItem() {
        return Mail.of(new ItemStack(Envelope.Items.SEALED_PACKAGE.get()))
              .name(Component.translatable("package.envelope.canceled_payback_request.name"))
              .itemStack();
    }

    @Override
    public @NotNull ItemStack assembleWithSideEffects(MailRecipeInput input) {
        List<PaybackSubject> subjects = input.service().getPaybackDepartment().getSubjectsOf(input.sender())
              .stream()
              .sorted(Comparator.comparingLong(subject -> subject.id().getTick()))
              .toList();

        if (subjects.isEmpty()
              || !(input.service().getPaybackDepartment().removeSubject(subjects.getLast().id()) instanceof PaybackSubject subject)) {
            return Mail.of(Envelope.Items.SERVICE_LETTER.get())
                  .name(Component.translatable("letter.envelope.payback_request_cancel_report.name"))
                  .letterContent(Component.translatable("letter.envelope.payback_request_cancel_report.title").withStyle(ChatFormatting.ITALIC)
                        .append("\n\n")
                        .append(Component.translatable("letter.envelope.payback_request_cancel_report.error_no_requests"))
                        .append("\n\n")
                        .append(getAddress().getComponent()))
                  .serviceLetterMeaning(LETTER_MEANING_CANCEL_REPORT)
                  .itemStack();
        }

        LOGGER.info("Payback request [{}] was cancelled.", subject);
        return Mail.returned(subject.mail(), DeliveryRecord.Message.PAYBACK_CANCELED);
    }

    public static final class Serializer {
        public static final MapCodec<MailPaybackRequestCancelingRecipe> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
              ServiceAddress.DEFINITION_CODEC
                    .fieldOf("address")
                    .forGetter(MailPaybackRequestCancelingRecipe::getAddress),
              Ingredient.CODEC.listOf(1, PackageContents.SLOTS)
                    .fieldOf("ingredients")
                    .forGetter(MailPaybackRequestCancelingRecipe::getIngredients)
        ).apply(i, MailPaybackRequestCancelingRecipe::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, MailPaybackRequestCancelingRecipe> STREAM_CODEC = StreamCodec.composite(
              ServiceAddress.STREAM_CODEC, MailPaybackRequestCancelingRecipe::getAddress,
              Ingredient.CONTENTS_STREAM_CODEC
                    .apply(ByteBufCodecs.list(PackageContents.SLOTS)), MailPaybackRequestCancelingRecipe::getIngredients,
              MailPaybackRequestCancelingRecipe::new
        );

        public static final RecipeSerializer<MailPaybackRequestCancelingRecipe> INSTANCE = new RecipeSerializer<>(CODEC, STREAM_CODEC);

        private Serializer() {
        }
    }
}
