package dev.elysium.gear.client;

import dev.elysium.gear.CarbonLeather;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/** Carbon Leather on walls: sprint at one to run along it, jump in the air to kick off it, sneak in the air to grip it. Blocks and ticks. */
public final class Walls {
    /** Speed up and away from the wall. Up is a little more than a jump's 0.42; running speed along the wall is kept. */
    private static final double UP = 0.5, AWAY = 0.36, KEYS = 0.06;
    /** Falling faster than this, about 12 blocks, is too fast to kick: grip first. */
    private static final double TOO_FAST = 1.2;
    /** A grip brakes a fall by this share a tick. Against gravity that settles at about 5 blocks a second; it never holds you still. */
    private static final double BRAKE = 0.3, SLIDE = 0.09;
    private static final int REST = 5;
    /**
     * A run lasts RUN ticks, about 12 blocks, easing from RISE to SINK: up a little, over, and down. PACE is that of
     * sprint-jumping; faster arrivals bleed down to it. Only a kick or footing gives a fresh run. GAP carries it over a window.
     */
    private static final int RUN = 35, GAP = 3, STRIDE = 4;
    private static final double PACE = 0.36, RISE = 0.12, SINK = -0.2, SLOWEST = 0.1;
    /**
     * How far you must lean into the wall to start, so that sprinting down a corridor doesn't: from about 6 to
     * 65 degrees. Flying in off a kick is lean enough.
     */
    private static final double LEAN = 0.1, HEAD_ON = 0.9;

    private static Direction last;
    private static boolean jumpWas, kicked;
    private static int air, rest;
    /** The wall being run along, which way (+1 or -1 along its axis), and the run so far. */
    private static Direction on;
    private static int way, run, gap;
    private static double rise;
    private static boolean sprinted;

    private Walls() {}

    /** Kicked this tick: the same key press shouldn't open an elytra too. */
    public static boolean kicked() { return kicked; }

    /** The wall under the player's feet, or null. */
    static Direction running() { return on; }

    static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        kicked = false;
        if (p == null || client.level == null) {
            on = last = null;
            return;
        }
        if (client.isPaused()) return;
        boolean jump = client.options.keyJump.isDown() && client.gui.screen() == null, pressed = jump && !jumpWas;
        jumpWas = jump;
        if (rest > 0) rest--;
        if (!CarbonLeather.loose(p) || Reel.busy(p)) {
            on = last = null;                                       // any footing makes every wall fresh again
            air = run = 0;
            sprinted = p.isSprinting();
            return;
        }
        air++;
        sprinted |= p.isSprinting();                                // brushing a wall ends a sprint, but not a run
        if (pressed && air > 2 && rest == 0 && p.getDeltaMovement().y > -TOO_FAST && CarbonLeather.wears(p, EquipmentSlot.FEET)) {
            Direction side = fresh(p);
            if (side == null) side = on;                            // over a window
            if (side != null) kick(p, side);
        }
        if (kicked) return;
        if (p.isShiftKeyDown()) {
            on = null;
            if (CarbonLeather.wears(p, EquipmentSlot.CHEST)) grip(p);
        } else if (CarbonLeather.wears(p, EquipmentSlot.FEET)) run(p);
        else on = null;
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
        if (on != null) p.setSprinting(true);
        on = null;
        run = 0;
        kicked = true;
        rest = REST;
        ClientPlayNetworking.send(new CarbonLeather.KickPayload());
        p.playSound(SoundEvents.GOAT_LONG_JUMP, 0.5F, 1.1F + p.getRandom().nextFloat() * 0.3F);
    }

    private static void run(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement(), wish = Reel.wish(p);
        if (on == null) start(p, v, wish);
        if (on == null) return;
        boolean x = on.getStepX() != 0;
        double speed = way * (x ? v.z : v.x), ahead = way * (x ? wish.z : wish.x);
        gap = CarbonLeather.wall(p, on) ? 0 : gap + 1;
        if (++run > RUN || gap > GAP || speed < SLOWEST || ahead < 0.3 || into(wish, on) < -0.5) {
            on = null;
            return;
        }
        speed += (PACE - speed) * (speed < PACE ? 0.2 : 0.04);
        rise += (RISE + (SINK - RISE) * run / RUN - rise) * 0.3;
        // keep the wall near, but never press on it: pressed in, you'd catch on a window's far edge
        double in = gap == 0 && !CarbonLeather.wall(p, on, 0.04) ? 0.03 : -0.01;
        p.setDeltaMovement(x ? on.getStepX() * in : way * speed, rise, x ? way * speed : on.getStepZ() * in);
        if (run % STRIDE == 1) {
            ClientPlayNetworking.send(new CarbonLeather.StepPayload());
            CarbonLeather.footfall(p, on, p);
        }
    }

    private static void start(LocalPlayer p, Vec3 v, Vec3 wish) {
        if (!sprinted || air <= 2 || rest > 0 || run >= RUN || v.y < -TOO_FAST || !p.input.keyPresses.forward()) return;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            double lean = into(wish, d);
            if (d == last || lean < (last == null ? LEAN : -LEAN) || lean > HEAD_ON || !CarbonLeather.wall(p, d)) continue;
            boolean x = d.getStepX() != 0;
            way = (x ? wish.z : wish.x) > 0 ? 1 : -1;
            if (way * (x ? v.z : v.x) < SLOWEST) continue;
            on = d;
            gap = 0;
            rise = Math.min(v.y, 0.3);
            return;
        }
    }

    private static double into(Vec3 wish, Direction side) { return wish.x * side.getStepX() + wish.z * side.getStepZ(); }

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
