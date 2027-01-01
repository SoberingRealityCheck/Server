package dev.elysium.sentry;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * The pet drone. Use it to send the drone out, use it again to call it back; the item stays in the inventory all the
 * while. Its damage bar is the drone's health, and a downed one needs repair before it flies. While it is marked as
 * out, it sends its drone out again wherever its owner turns up: through a gate, after a respawn, on the next visit.
 */
public class PetDroneItem extends Item {
    public static final int DURABILITY = 100;
    /** Custom data: which drones look alike, whether it should be flying, and what ties the drone to this item. */
    private static final String LOOK = "look", OUT = "out", LINK = "link";

    public PetDroneItem(Properties properties) { super(properties); }

    static ItemStack pack(PetDrone drone, boolean downed) {
        ItemStack stack = new ItemStack(ElysiumSentry.PET_ITEM);
        wear(stack, downed ? 0 : drone.getHealth() / drone.getMaxHealth());
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(LOOK, drone.look()));
        if (drone.hasCustomName()) stack.set(DataComponents.CUSTOM_NAME, drone.getCustomName());
        return stack;
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static boolean isOut(ItemStack stack) { return data(stack).getBooleanOr(OUT, false); }

    static void setOut(ItemStack stack, boolean out) {
        if (!stack.isEmpty()) CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(OUT, out));
    }

    private static boolean broken(ItemStack stack) { return stack.getDamageValue() >= DURABILITY - 1; }

    /** Shows a share of full health on the damage bar. */
    static void wear(ItemStack stack, float health) {
        int damage = Math.min(DURABILITY - 1, Math.round((1 - health) * DURABILITY));
        if (!stack.isEmpty() && stack.getDamageValue() != damage) stack.setDamageValue(damage);
    }

    /** The item a drone came out of, on its owner or held by their cursor; empty if they no longer have it. */
    static ItemStack find(Player owner, UUID link) {
        if (link == null) return ItemStack.EMPTY;
        if (linked(owner.containerMenu.getCarried(), link)) return owner.containerMenu.getCarried();
        for (int i = 0; i < owner.getInventory().getContainerSize(); i++) {
            ItemStack stack = owner.getInventory().getItem(i);
            if (linked(stack, link)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static boolean linked(ItemStack stack, UUID link) {
        return stack.is(ElysiumSentry.PET_ITEM) && data(stack).getStringOr(LINK, "").equals(link.toString());
    }

    @Override
    public InteractionResult use(Level world, Player player, InteractionHand hand) {
        if (!(world instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        ItemStack stack = player.getItemInHand(hand);
        player.getCooldowns().addCooldown(stack, 15);          // holding the button must not send it in and out
        PetDrone flying = ElysiumSentry.petOf(player);
        if (isOut(stack)) {
            setOut(stack, false);
            if (flying != null && linked(stack, flying.link())) flying.vanish();
            return InteractionResult.SUCCESS;
        }
        if (broken(stack)) {          // it coughs, and stays where it is
            Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(1.4));
            level.sendParticles(ParticleTypes.SMOKE, at.x, at.y - 0.5, at.z, 4, 0.08, 0.05, 0.08, 0.01);
            return refuse(level, player, 0.5f);
        }
        if (flying != null) return refuse(level, player, 0.9f);
        send(level, player, stack);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity holder, EquipmentSlot slot) {
        if (holder.tickCount % 20 != 0 || !isOut(stack) || !(holder instanceof ServerPlayer player)) return;
        if (!player.isAlive() || player.isSpectator()) return;
        PetDrone flying = ElysiumSentry.petOf(player);
        if (flying == null && !broken(stack)) send(level, player, stack);
        else if (flying == null || !linked(stack, flying.link())) setOut(stack, false);    // one at a time
    }

    private static void send(ServerLevel level, Player player, ItemStack stack) {
        PetDrone drone = ElysiumSentry.PET.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
        if (drone == null) return;
        // out of the hand, or overhead where there is a wall in the way
        Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(1.8));
        drone.snapTo(at.x, at.y, at.z, player.getYRot(), 0);
        if (!level.noCollision(drone)) drone.snapTo(player.getX(), player.getEyeY(), player.getZ(), player.getYRot(), 0);
        // a new tie each time, so a copy of the item cannot answer for this one
        UUID link = UUID.randomUUID();
        int had = data(stack).getIntOr(LOOK, 0), look = had != 0 ? had : level.getRandom().nextInt();
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putInt(LOOK, look);
            tag.putBoolean(OUT, true);
            tag.putString(LINK, link.toString());
        });
        drone.claim(player, link, look, 1 - stack.getDamageValue() / (float) DURABILITY);
        if (stack.has(DataComponents.CUSTOM_NAME)) drone.setCustomName(stack.get(DataComponents.CUSTOM_NAME));
        level.addFreshEntity(drone);
        level.playSound(null, drone.blockPosition(), ElysiumSentry.ALERT, SoundSource.NEUTRAL, 0.8f, 1.5f);
    }

    private static InteractionResult refuse(ServerLevel level, Player player, float pitch) {
        level.playSound(null, player.blockPosition(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.7f, pitch);
        return InteractionResult.FAIL;
    }

    /** The picture of the item says whether it is packed, out or broken; a broken one also shows what mends it. */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        if (!broken(stack)) return;
        lines.accept(Component.translatable("item.elysium_sentry.pet_drone.mend"));
        lines.accept(Component.empty());
    }
}
