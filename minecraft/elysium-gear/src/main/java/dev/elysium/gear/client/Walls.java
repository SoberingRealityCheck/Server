package dev.elysium.gear.client;

import dev.elysium.gear.CarbonLeather;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/** Carbon Leather on walls: jump in the air kicks off one, sneak in the air grips it. Blocks and ticks. */
public final class Walls {
    /** Speed up and away from the wall. Up is a little more than a jump's 0.42; running speed along the wall is kept. */
    private static final double UP = 0.5, AWAY = 0.36, KEYS = 0.06;
    /** Falling faster than this, about 12 blocks, is too fast to kick: grip first. */
    private static final double TOO_FAST = 1.2;
    /** A grip brakes a fall by this share a tick. Against gravity that settles at about 5 blocks a second; it never holds you still. */
    private static final double BRAKE = 0.3, SLIDE = 0.09;
    private static final int REST = 5;

    private static Direction last;
    private static boolean jumpWas, kicked;
    private static int air, rest;

    private Walls() {}

    /** Kicked this tick: the same key press shouldn't open an elytra too. */
    public static boolean kicked() { return kicked; }

    static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        kicked = false;
        if (p == null || client.level == null || client.isPaused()) return;
        boolean jump = client.options.keyJump.isDown() && client.gui.screen() == null, pressed = jump && !jumpWas;
        jumpWas = jump;
        if (rest > 0) rest--;
        if (!CarbonLeather.loose(p) || Reel.busy(p)) {
            last = null;                                            // any footing makes every wall fresh again
            air = 0;
            return;
        }
        air++;
        if (pressed && air > 2 && rest == 0 && p.getDeltaMovement().y > -TOO_FAST && CarbonLeather.wears(p, EquipmentSlot.FEET)) {
            Direction side = fresh(p);
            if (side != null) kick(p, side);
        }
        if (!kicked && p.isShiftKeyDown() && CarbonLeather.wears(p, EquipmentSlot.CHEST)) grip(p);
    }

    /** A wall that wasn't the last one kicked: two walls can be climbed, one can't. In a corner, the one you face least. */
    private static Direction fresh(LocalPlayer p) {
        Direction best = null;
        double most = 0;
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (d == last || !CarbonLeather.wall(p, d)) continue;
            double away = 2 - look.dot(new Vec3(d.getStepX(), 0, d.getStepZ()));
            if (away > most) {
                most = away;
                best = d;
            }
        }
        return best;
    }

    private static void kick(LocalPlayer p, Direction side) {
        Vec3 v = p.getDeltaMovement(), keys = Reel.wish(p).scale(KEYS);
        boolean x = side.getStepX() != 0;
        p.setDeltaMovement((x ? -side.getStepX() * AWAY : v.x) + keys.x, UP, (x ? v.z : -side.getStepZ() * AWAY) + keys.z);
        last = side;
        kicked = true;
        rest = REST;
        ClientPlayNetworking.send(new CarbonLeather.KickPayload());
        p.playSound(SoundEvents.GOAT_LONG_JUMP, 0.5F, 1.1F + p.getRandom().nextFloat() * 0.3F);
    }

    private static void grip(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        if (v.y >= -SLIDE) return;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!CarbonLeather.wall(p, d)) continue;
            // the leaning in keeps the wall within reach
            p.setDeltaMovement(v.x * 0.7 + d.getStepX() * 0.02, v.y + (-SLIDE - v.y) * BRAKE, v.z * 0.7 + d.getStepZ() * 0.02);
            return;
        }
    }
}
