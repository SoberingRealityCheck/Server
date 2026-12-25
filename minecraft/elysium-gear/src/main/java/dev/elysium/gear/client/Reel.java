package dev.elysium.gear.client;

import dev.elysium.gear.GrappleHook;
import dev.elysium.gear.ReleasePayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;

/**
 * The grapple's movement, after Titanfall 2. The rope accelerates you toward the anchor and never sets your speed,
 * so what you already had carries round in a swing. Looking steers it, strafing widens the arc, jump slings you
 * off, and the speed you leave with lasts until you land. Units are blocks and ticks (x20 for blocks per second).
 */
final class Reel {
    private static final double REEL_ACCEL = 0.11, REEL_SPEED = 1.3, KICK = 0.35;
    private static final double GRAVITY = 0.04, LOOK_PUSH = 0.04, STRAFE_PUSH = 0.025, SIDE_DAMP = 0.985;
    private static final double TOP_SPEED = 2.2;
    private static final double JUMP_BOOST = 0.42;
    /** How far off your view the anchor may be before the rope lets go: a little past straight to the side. */
    private static final double VIEW_LIMIT = Math.cos(Math.toRadians(110));
    /** Ticks you stick to a wall you have reeled right into. */
    private static final int STICK = 12;
    private static final double CARRY_DRAG = 0.992;

    private static int current = -1, ticks, stuck, climbing;
    private static boolean attached, jumpWas;
    private static Vec3 velocity = Vec3.ZERO;
    /** Horizontal speed kept after letting go, or null once it is spent. */
    private static Vec3 carried;

    static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.level == null) {
            attached = false;
            carried = null;
            return;
        }
        boolean jump = client.options.keyJump.isDown();
        boolean jumped = jump && !jumpWas;
        jumpWas = jump;

        GrappleHook hook = null;
        for (var e : client.level.entitiesForRendering()) {
            // the newest of this player's hooks: an old one may linger a tick after firing again
            if (e instanceof GrappleHook h && h.owner() == p && (hook == null || h.getId() > hook.getId())) hook = h;
        }
        if (hook != null && hook.getId() > current) {
            current = hook.getId();
            ticks = stuck = climbing = 0;
            attached = true;
            carried = null;
        }
        if (attached && (hook == null || hook.getId() != current)) release(p, velocity, false);
        if (attached) pull(client, p, hook, jumped);
        else carry(p);
    }

    private static void pull(Minecraft client, LocalPlayer p, GrappleHook hook, boolean jumped) {
        if (++ticks <= GrappleHook.TRAVEL) return;                  // the hook is still in the air
        Direction ledge = hook.ledge();
        Vec3 gap = hook.position().subtract(p.position().add(0, ledge == null ? 1 : 0, 0));
        double far = gap.length();
        Vec3 n = gap.normalize();

        if (climbing > 0) {
            mantle(p, hook, ledge);
            return;
        }
        if (ticks == GrappleHook.TRAVEL + 1) {                      // the hook bites: a tug off the ground
            velocity = p.getDeltaMovement();
            velocity = velocity.add(n.scale(Math.max(0, KICK - velocity.dot(n))));
            if (p.onGround()) velocity = new Vec3(velocity.x, Math.max(velocity.y, 0.3), velocity.z);
            p.playSound(SoundEvents.CHAIN_HIT, 0.6F, 1.3F + p.getRandom().nextFloat() * 0.3F);
        } else {
            collide(p);
        }

        if (client.options.keyShift.isDown()) {
            release(p, velocity, true);
            return;
        }
        if (jumped) {
            release(p, new Vec3(velocity.x, Math.max(velocity.y, 0) + JUMP_BOOST, velocity.z), true);
            return;
        }
        if (p.getLookAngle().dot(n) < VIEW_LIMIT) {                 // swung past, or turned away
            release(p, velocity, true);
            return;
        }
        if (ledge != null && far < 2.0) {
            climbing = 14;
            mantle(p, hook, ledge);
            return;
        }
        if (ledge == null && far < 1.6) {
            velocity = gap.scale(0.2);
            p.setDeltaMovement(velocity);
            if (++stuck > STICK) release(p, velocity, true);
            return;
        }

        // reel: only ever adds speed toward the anchor, and only up to the winch's own speed
        double toward = velocity.dot(n);
        Vec3 along = n.scale(toward + Math.clamp(REEL_SPEED - toward, 0, REEL_ACCEL));
        // what is left is the swing: it keeps going, slowly bleeding off
        Vec3 across = velocity.subtract(n.scale(toward)).scale(SIDE_DAMP);
        velocity = along.add(across).add(0, -GRAVITY, 0).add(p.getLookAngle().scale(LOOK_PUSH));
        var keys = p.input.keyPresses;
        int side = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        if (side != 0) {
            double yaw = Math.toRadians(p.getYRot());
            velocity = velocity.add(Math.cos(yaw) * STRAFE_PUSH * side, 0, Math.sin(yaw) * STRAFE_PUSH * side);
        }
        if (velocity.length() > TOP_SPEED) velocity = velocity.normalize().scale(TOP_SPEED);
        p.setDeltaMovement(velocity);
    }

    /** Up until the feet clear the lip, then a short step onto it. */
    private static void mantle(LocalPlayer p, GrappleHook hook, Direction ledge) {
        boolean clear = p.getY() > hook.getY() - 0.25;
        if (clear) climbing = Math.min(climbing, 4);
        double step = clear ? 0.17 : 0.12;
        velocity = new Vec3(ledge.getStepX() * step, clear ? 0.0 : Math.clamp(velocity.y, 0.35, 0.5), ledge.getStepZ() * step);
        p.setDeltaMovement(velocity);
        if (--climbing <= 0) release(p, velocity, true);
    }

    /** A wall or floor stopped part of last tick's movement, so that part of the speed is gone. */
    private static void collide(LocalPlayer p) {
        if (p.horizontalCollision) {
            Vec3 left = p.getDeltaMovement();
            velocity = new Vec3(Math.abs(left.x) < 1e-6 ? 0 : velocity.x, velocity.y, Math.abs(left.z) < 1e-6 ? 0 : velocity.z);
        }
        if (p.verticalCollision) velocity = new Vec3(velocity.x, 0, velocity.z);
    }

    private static void release(LocalPlayer p, Vec3 out, boolean tell) {
        attached = false;
        if (tell) {
            ClientPlayNetworking.send(new ReleasePayload());
            p.playSound(SoundEvents.CHAIN_BREAK, 0.5F, 1.5F + p.getRandom().nextFloat() * 0.3F);
        }
        if (ticks <= GrappleHook.TRAVEL) return;                    // never bit: nothing to keep
        p.setDeltaMovement(out);
        carried = new Vec3(out.x, 0, out.z);
    }

    /** Vanilla air drag would eat a swing in half a second. Keep it until something else takes over. */
    private static void carry(LocalPlayer p) {
        if (carried == null) return;
        ticks++;
        if (p.onGround() && ticks > GrappleHook.TRAVEL + 2 && p.getDeltaMovement().y <= 0 || p.horizontalCollision
                || p.isInWater() || p.isInLava() || p.getAbilities().flying || p.isFallFlying() || p.isPassenger()
                || carried.length() < 0.3 || gliding(p)) {
            carried = null;
            return;
        }
        // a little air steering: the path bends toward where you look while you hold forward
        if (p.input.keyPresses.forward()) {
            double yaw = Math.toRadians(p.getYRot()), speed = carried.length();
            Vec3 want = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)).scale(speed);
            carried = carried.lerp(want, 0.04).normalize().scale(speed);
        }
        carried = carried.scale(CARRY_DRAG);
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(carried.x, v.y, carried.z);
    }

    /** Opening a glider hands the speed over to it. */
    private static boolean gliding(LocalPlayer p) {
        try {
            return GLIDING != null && (boolean) GLIDING.invoke(null, p);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static final java.lang.reflect.Method GLIDING = find();

    private static java.lang.reflect.Method find() {
        try {
            return Class.forName("com.evandev.reliable_gliders.api.GlidingState")
                    .getMethod("wasGliding", net.minecraft.world.entity.player.Player.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}
