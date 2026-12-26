package dev.elysium.sentry;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;

/** The pet drone folded away. Its damage bar is the drone's health; a downed one needs repair before it flies. */
public class PetDroneItem extends Item {
    public static final int DURABILITY = 100;

    public PetDroneItem(Properties properties) { super(properties); }

    static ItemStack pack(PetDrone drone, boolean downed) {
        ItemStack stack = new ItemStack(ElysiumSentry.PET_ITEM);
        float share = downed ? 0 : drone.getHealth() / drone.getMaxHealth();
        stack.setDamageValue(Math.min(DURABILITY - 1, Math.round((1 - share) * DURABILITY)));
        CompoundTag tag = new CompoundTag();
        tag.putInt("look", drone.look());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        if (drone.hasCustomName()) stack.set(DataComponents.CUSTOM_NAME, drone.getCustomName());
        return stack;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        if (player == null) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        if (stack.getDamageValue() >= DURABILITY - 1) return say(player, "pet_broken");
        if (!level.getEntities(ElysiumSentry.PET, d -> player.getUUID().equals(d.ownerId())).isEmpty())
            return say(player, "pet_out");
        PetDrone drone = ElysiumSentry.PET.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
        if (drone == null) return InteractionResult.FAIL;
        var at = context.getClickedPos().relative(context.getClickedFace());
        drone.snapTo(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, player.getYRot(), 0);
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        int look = data == null ? 0 : data.copyTag().getIntOr("look", 0);
        drone.claim(player, look != 0 ? look : level.getRandom().nextInt(), 1 - stack.getDamageValue() / (float) DURABILITY);
        if (stack.has(DataComponents.CUSTOM_NAME)) drone.setCustomName(stack.get(DataComponents.CUSTOM_NAME));
        level.addFreshEntity(drone);
        level.playSound(null, at, ElysiumSentry.ALERT, SoundSource.NEUTRAL, 0.8f, 1.5f);
        stack.shrink(1);
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult say(Player player, String key) {
        player.sendOverlayMessage(Component.translatable("message.elysium_sentry." + key));
        return InteractionResult.FAIL;
    }
}
