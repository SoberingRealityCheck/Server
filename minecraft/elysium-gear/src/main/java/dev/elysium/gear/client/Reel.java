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
 * The grapple's movement, after Titanfall 2. Two things make it a swing and not a tow: the rope never pays out, so
 * speed past the anchor turns into an arc, and where you look decides how hard it pulls. Look at the anchor and it
 * reels you in; look beside, under or over it and you swing that way instead. Your move keys steer as they do in the
 * air. Nothing here sets your speed, so what you arrive with goes round with you. A jump as the hook bites is a hop
 * into the swing; a later one slings you off. Units are blocks and ticks (x20 for blocks per second).
 */
final class Reel {
    private static final double REEL_ACCEL = 0.06, REEL_SPEED = 1.0, KICK = 0.12;
    /** Speed you bring to the rope is added on top of the winch's, so arriving fast means leaving faster. */
    private static final double MOMENTUM = 1.0;
    /** The winch builds up over this many ticks after the bite, so the pull starts as a lean, not a yank. */
    private static final int SPOOL = 8;
    /** The share of the pull left when the anchor is straight to your side, and the push toward where you look instead. */
    private static final double SIDE_PULL = 0.3, LOOK_PUSH = 0.03;
    /** The rope carries most of your weight: 70% of GRAVITY is left with the anchor level with you, 25% with it overhead. */
    private static final double GRAVITY = 0.0475, LEVEL = 0.7, OVERHEAD = 0.25;
    private static final double DRAG = 0.998;
    /** The move keys on the rope: this much a tick, until you go KEY_SPEED their way. So they steer a fast swing, and never cap it. */
    private static final double KEY_PUSH = 0.041, KEY_SPEED = 0.53;
    /** The keys flying free after it, and in the jump off. */
    private static final double AIR_PUSH = 0.02, JUMP_PUSH = 0.12;
    /** A jump this soon after the bite keeps the rope. */
    private static final int HOP = 8;
    /** The rope lets go this close to the anchor. */
    private static final double ARRIVE = 1.6;
    private static final double TOP_SPEED = 2.2;
    private static final double JUMP_BOOST = 0.42;
    /**
     * The reward for timing: jump while swinging upward with more than SLING_FROM speed and the excess is thrown
     * skyward too, up to SLING_TOP. Slow or early releases get the plain hop. An open glider turns it into height:
     * about 6 blocks from 0.75 up, 18 from 1.45.
     */
    private static final double SLING_FROM = 1.0, SLING = 2.2, SLING_TIMED = 0.4, SLING_TOP = 1.5;
    /** How far off your view the anchor may be before the rope lets go: a little past straight to the side. */
    private static final double VIEW_LIMIT = Math.cos(Math.toRadians(110));
    /** Ticks you hang on a wall or ceiling you have reeled right into. In the open the rope just lets go, at full speed. */
    private static final int STICK = 12;
    private static final double CARRY_DRAG = 0.992;

    private static int current = -1, ticks, stuck, climbing;
    private static boolean attached, jumpWas, hopped;
    private static Vec3 velocity = Vec3.ZERO;
    private static double winch = REEL_SPEED, rope;
    /** Horizontal speed kept after letting go, or null once it is spent. */
    private static Vec3 carried;
    /** Where the player was a tick ago, and so how fast they are really going (ground friction hides that). */
    private static Vec3 last, moved = Vec3.ZERO;

    static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.level == null) {
            attached = false;
            carried = last = null;
            return;
        }
        moved = last == null || p.position().distanceTo(last) > 2 * TOP_SPEED ? Vec3.ZERO : p.position().subtract(last);
        last = p.position();
        boolean jump = client.options.keyJump.isDown();
        boolean jumped = jump && !jumpWas;
        jumpWas = jump;

        GrappleHook hook = null;
        for (var e : client.level.entitiesForRendering()) {
            // the newest of this player's hooks: an old one may linger a tick after firing again
            if (e instanceof GrappleHook h && h.owner() == p && (hook == null || h.getId() > hook.getId())) hook = h;
        }
        if (hook != null && hook.getId() > current) {
            // what you bring with you: the swing you are already on, the sling you are flying from, or your run
            velocity = attached && ticks > GrappleHook.TRAVEL ? velocity
                    : carried != null ? new Vec3(carried.x, moved.y, carried.z) : moved;
            current = hook.getId();
            ticks = stuck = climbing = 0;
            attached = true;
            hopped = false;
            carried = null;
        }
        if (attached && (hook == null || hook.getId() != current)) release(p, velocity, false);
        if (attached) pull(client, p, hook, jumped);
        else carry(p);
    }

    private static void pull(Minecraft client, LocalPlayer p, GrappleHook hook, boolean jumped) {
        if (++ticks <= GrappleHook.TRAVEL) {                        // the hook is still in the air
            coast(p);
            return;
        }
        Direction ledge = hook.ledge();
        Vec3 gap = hook.position().subtract(p.position().add(0, ledge == null ? 1 : 0, 0));
        double far = gap.length();
        Vec3 n = gap.normalize();

        if (climbing > 0) {
            mantle(p, hook, ledge);
            return;
        }
        if (ticks == GrappleHook.TRAVEL + 1) {                      // the hook bites: a tug off the ground
            velocity = new Vec3(velocity.x, p.getDeltaMovement().y, velocity.z);
            rope = far;
            winch = Math.min(TOP_SPEED, REEL_SPEED + MOMENTUM * velocity.horizontalDistance());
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
        if (gliding(p)) {
            release(p, velocity, true);
            return;
        }
        if (jumped && !hopped && ticks <= GrappleHook.TRAVEL + HOP) {
            hopped = true;
            velocity = new Vec3(velocity.x, Math.max(velocity.y, 0) + JUMP_BOOST, velocity.z);
        } else if (jumped) {
            double timing = Math.clamp(velocity.y / SLING_TIMED, 0, 1);
            double up = Math.max(velocity.y, 0) + JUMP_BOOST;
            up = Math.max(up, Math.min(SLING_TOP, up + SLING * timing * Math.max(0, velocity.length() - SLING_FROM)));
            release(p, new Vec3(velocity.x, up, velocity.z)
                    .add(wish(p).scale(JUMP_PUSH)), true);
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
        if (ledge == null && far < ARRIVE) {
            if (stuck == 0 && !p.horizontalCollision && !p.verticalCollision) {
                release(p, velocity, true);
                return;
            }
            velocity = gap.scale(0.2);
            p.setDeltaMovement(velocity);
            if (++stuck > STICK) release(p, velocity, true);
            return;
        }

        // reel: only ever adds speed toward the anchor, and only up to the winch's own speed
        Vec3 look = p.getLookAngle();
        double aim = look.dot(n), spool = Math.min(1.0, (ticks - GrappleHook.TRAVEL) / (double) SPOOL);
        double pull = REEL_ACCEL * spool * (SIDE_PULL + (1 - SIDE_PULL) * Math.max(0, aim));
        Vec3 beside = look.subtract(n.scale(aim)).scale(LOOK_PUSH);
        double weight = GRAVITY * (LEVEL + (OVERHEAD - LEVEL) * Math.clamp(n.y, 0, 1));
        velocity = velocity.scale(DRAG)
                .add(n.scale(Math.clamp(winch - velocity.dot(n), 0, pull)))
                .add(beside.x, Math.min(beside.y, 0) - weight, beside.z);      // never up, or looking up would hover
        Vec3 wish = wish(p);
        velocity = velocity.add(wish.scale(Math.clamp(KEY_SPEED - velocity.dot(wish), 0, KEY_PUSH)));
        velocity = taut(gap, velocity, far);
        if (velocity.length() > TOP_SPEED) velocity = velocity.normalize().scale(TOP_SPEED);
        p.setDeltaMovement(velocity);
    }

    /** The rope only gets shorter. Movement that would stretch it bends round the anchor, and a gentle bend costs no speed. */
    private static Vec3 taut(Vec3 gap, Vec3 v, double far) {
        rope = Math.min(rope, far);
        Vec3 next = gap.subtract(v);
        if (next.length() <= rope) return v;
        Vec3 bent = gap.subtract(next.normalize().scale(rope));
        double was = v.length(), is = bent.length();
        return is < 1e-4 ? bent : bent.scale(Math.clamp(was / is, 1, 1.1));
    }

    /** The way the move keys point, flat and relative to where you face; zero with none held. */
    static Vec3 wish(LocalPlayer p) {
        var keys = p.input.keyPresses;
        int ahead = (keys.forward() ? 1 : 0) - (keys.backward() ? 1 : 0);
        int side = (keys.left() ? 1 : 0) - (keys.right() ? 1 : 0);
        if (ahead == 0 && side == 0) return Vec3.ZERO;
        double yaw = Math.toRadians(p.getYRot()), sin = Math.sin(yaw), cos = Math.cos(yaw);
        return new Vec3(-sin * ahead + cos * side, 0, cos * ahead + sin * side).normalize();
    }

    /** While the hook flies out you keep your speed in the air; on the ground you just keep running. */
    private static void coast(LocalPlayer p) {
        if (p.onGround() || p.isInWater() || p.isFallFlying() || gliding(p)) {
            velocity = moved;
            return;
        }
        if (p.horizontalCollision) collide(p);
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(velocity.x, v.y, velocity.z);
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
                || Walls.running() != null || carried.length() < 0.3 || gliding(p)) {
            carried = null;
            return;
        }
        // air steering: the keys turn the path, and can brake it, but never add to the speed you left with
        Vec3 push = wish(p);
        if (push != Vec3.ZERO) {
            double speed = carried.length();
            carried = carried.add(push.scale(AIR_PUSH));
            if (carried.length() > speed) carried = carried.normalize().scale(speed);
        }
        carried = carried.scale(CARRY_DRAG);
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(carried.x, v.y, carried.z);
    }

    /** On the rope or under a glider: nothing else should move the player. */
    static boolean busy(LocalPlayer p) { return attached || gliding(p); }

    static boolean roped() { return attached; }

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
