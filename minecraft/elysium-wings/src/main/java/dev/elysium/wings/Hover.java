package dev.elysium.wings;

import dev.elysium.cloaks.BackSlot;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;

/**
 * Hovering is the game's own creative flight, lent to whoever wears the wings: same keys, same steering, slower.
 * The flying speed doubles as the mark of a loan, so nothing else has to be remembered about a player.
 */
public final class Hover {
    /** The game's own is 0.05, about 11 blocks a second. This is about 10 level, and 6.75 up and down. */
    public static final float SPEED = 0.045F;
    private static final float NORMAL = 0.05F;
    /** Sprinting. Creative flight doubles; this stays below a gallop, and below the 20 blocks a second that land is made at. */
    public static final float SPRINT = 1.5F;

    private Hover() {}

    public static boolean worn(LivingEntity wearer) {
        return BackSlot.get(wearer).is(ElysiumWings.WINGS) || wearer.getItemBySlot(EquipmentSlot.CHEST).is(ElysiumWings.WINGS);
    }

    /** Whether flight comes from the wings and not from the game mode. */
    public static boolean lent(Player player) {
        Abilities a = player.getAbilities();
        return a.mayfly && a.getFlyingSpeed() == SPEED;
    }

    private static boolean freeAnyway(ServerPlayer player) { return player.isCreative() || player.isSpectator(); }

    static void tick(ServerPlayer player) {
        Abilities a = player.getAbilities();
        boolean worn = worn(player), due = worn && player.isAlive() && !freeAnyway(player);
        if (due != lent(player) || !due && a.getFlyingSpeed() == SPEED) {
            a.setFlyingSpeed(due ? SPEED : NORMAL);
            if (!freeAnyway(player)) {
                a.mayfly = due;
                a.flying &= due;
            }
            player.onUpdateAbilities();
        }
        boolean hovering = worn && a.flying && !player.isSpectator();
        AttachmentTarget others = (AttachmentTarget) player;
        if (hovering != others.hasAttached(ElysiumWings.HOVERING)) {
            if (hovering) others.setAttached(ElysiumWings.HOVERING, true);
            else others.removeAttached(ElysiumWings.HOVERING);
        }
    }

    /** The game forgets survival flight when a player leaves. Someone who left in the air comes back hovering instead of falling. */
    static void resume(ServerPlayer player) {
        if (!worn(player) || freeAnyway(player) || player.onGround() || player.isFallFlying() || player.isPassenger() || player.isInWater()
                || !player.level().noCollision(player, player.getBoundingBox().move(0, -1, 0))) return;
        Abilities a = player.getAbilities();
        a.setFlyingSpeed(SPEED);
        a.mayfly = a.flying = true;
        player.onUpdateAbilities();
    }
}
