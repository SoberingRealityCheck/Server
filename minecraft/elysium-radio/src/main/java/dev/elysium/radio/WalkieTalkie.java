package dev.elysium.radio;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** Held to the mouth to talk; heard from anywhere in the pockets. Sneaking turns its dial through eight channels and off. */
public final class WalkieTalkie extends Item {
    public static final int CHANNELS = 8, OFF = 0;

    WalkieTalkie(Properties properties) { super(properties); }

    public static int channel(ItemStack stack) { return Math.clamp(stack.getOrDefault(ElysiumRadio.CHANNEL, 1), OFF, CHANNELS); }

    static Component dial(int channel) {
        return channel == OFF ? Component.translatable("item.elysium_radio.walkie_talkie.off") : Component.translatable("item.elysium_radio.walkie_talkie.channel", channel);
    }

    @Override public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isSecondaryUseActive()) {
            if (!level.isClientSide()) {
                int next = (channel(stack) + 1) % (CHANNELS + 1);
                stack.set(ElysiumRadio.CHANNEL, next);
                level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.35f, next == OFF ? 0.6f : 0.95f + 0.07f * next);
                player.sendOverlayMessage(dial(next));
            }
            return InteractionResult.SUCCESS;
        }
        if (channel(stack) == OFF) {
            if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("item.elysium_radio.walkie_talkie.is_off"));
            return InteractionResult.FAIL;
        }
        player.startUsingItem(hand);
        if (player instanceof ServerPlayer speaker) Airwaves.pressed(speaker, channel(stack));
        return InteractionResult.CONSUME;
    }

    @Override public int getUseDuration(ItemStack stack, LivingEntity by) { return 72000; }
    @Override public ItemUseAnimation getUseAnimation(ItemStack stack) { return ItemUseAnimation.TOOT_HORN; }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(dial(channel(stack)).copy().withStyle(ChatFormatting.GRAY));
    }
}
