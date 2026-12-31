package dev.elysium.cloaks.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How one player stands and moves, once a tick, for the cloth to hang from. Lengths are in model pixels (17 to a block).
 * "World" here means the world's axes, measured from the player's feet; "body" is the torso's own frame, as models use
 * it: x to the player's left, y down from the neck, z towards the back.
 */
final class Body {
    static final float PX = 16 / 0.9375F;
    /** Faster air than this, in blocks a second, only makes the cloth jitter. */
    private static final float FASTEST = 13;

    /** From body to world, now and a tick ago. */
    final Matrix4f now = new Matrix4f(), before = new Matrix4f(), back = new Matrix4f();
    /** Air past the player in world axes, blocks a second, and how it was a tick ago. */
    final Vector3f air = new Vector3f(), airBefore = new Vector3f();
    /** The jolt of speeding up or stopping, pixels a second each second, world axes. */
    final Vector3f jolt = new Vector3f();
    final Vector3f wind = new Vector3f();
    float armSwing, legSwing, walk;
    boolean crouching, lying, armored;
    private final Vector3f velocity = new Vector3f(), fresh = new Vector3f();
    /** Of the ship or machine that carries the player, blocks a second. */
    private final Vector3f carry = new Vector3f();
    /** How much of the wind of its flight reaches the player: 1 on an open deck, 0 in a closed cabin. */
    private float open = 1;
    private Object ship;
    private Vec3 aboard;
    private int aloft;
    /** Where the player is in the world, also when kept among a ship's own blocks. */
    Vec3 last;
    boolean jumped;

    void tick(ClientLevel level, Avatar p, boolean armored) {
        this.armored = armored;
        Object holds = Ships.holding(p), under = holds != null ? holds : Ships.carrying(p);
        // a jump on deck does not leave the ship
        if (under == null && ship != null && !p.onGround() && ++aloft < 30) under = ship;
        else aloft = 0;
        Vec3 at = holds != null ? Ships.toWorld(holds, p.position()) : p.position();
        Vec3 moved = last == null ? Vec3.ZERO : at.subtract(last);
        jumped = last == null || moved.lengthSqr() > 64;
        if (jumped) moved = Vec3.ZERO;
        Vec3 carried = under == null || jumped ? Vec3.ZERO : under == ship ? Ships.toWorld(ship, aboard).subtract(last) : moved;
        ship = under;
        aboard = under == null ? null : Ships.toShip(under, at);
        last = at;
        Vector3f was = new Vector3f(velocity);
        velocity.lerp(perSecond(moved), 0.5F);
        carry.lerp(perSecond(carried), 0.5F);
        jolt.set(was).sub(velocity).mul(20 * PX * 0.2F);
        if (jolt.length() > 140) jolt.normalize(140);

        LivingWind.at(level, at.x, at.y + 1.2, at.z, fresh);
        wind.lerp(p.isInWater() ? fresh.mul(0) : fresh, 0.15F);
        airBefore.set(air);
        // the wind and the ship's flight reach only an open deck; one's own steps stir the air anywhere
        air.set(wind).sub(carry);
        open += ((ship == null ? 1 : openness(level, p, at, air)) - open) * 0.2F;
        air.mul(open).sub(velocity).add(carry);
        if (air.length() > FASTEST) air.normalize(FASTEST);

        float speed = p.walkAnimation.speed(1);
        walk = p.walkAnimation.position(1) * 0.6662F;
        armSwing = Math.min(speed, 1);
        legSwing = 1.4F * Math.min(speed, 1);
        if (p.isPassenger()) armSwing = legSwing = 0;
        crouching = p.isCrouching();
        lying = p.getPose() == Pose.SLEEPING;
        before.set(now);
        now.identity();
        Object seat = Ships.seating(p);
        if (seat != null) now.rotate(new Quaternionf(Ships.turn(seat)));
        pose(p, now);
        if (jumped) before.set(now);
        now.invert(back);
    }

    private static Vector3f perSecond(Vec3 moved) { return new Vector3f((float) moved.x, (float) moved.y, (float) moved.z).mul(20); }

    /** Looks a few blocks into the wind from just over a railing: straight, to both sides and upwards. */
    private static float openness(ClientLevel level, Avatar p, Vec3 at, Vector3f air) {
        if (air.length() < 0.5F) return 1;
        Vec3 from = at.add(0, 1.55, 0);
        Vector3f into = new Vector3f(air).normalize(-6);
        int clear = 0;
        for (int i = 0; i < 4; i++) {
            Vector3f d = new Vector3f(into);
            if (i == 1 || i == 2) d.rotateY((float) Math.toRadians(i == 1 ? 35 : -35));
            if (i == 3) d.add(0, 4.5F, 0);
            var hit = level.clip(new ClipContext(from, from.add(d.x, d.y, d.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
            if (hit.getType() == HitResult.Type.MISS) clear++;
        }
        return clear / 4F;
    }

    /** The same turns, in the same order, as the game's player renderer makes before it draws the torso. */
    private void pose(Avatar p, Matrix4f m) {
        m.rotateY((float) Math.toRadians(180 - p.yBodyRot));
        float swim = p.getSwimAmount(1);
        if (p.isFallFlying()) {
            float t = p.getFallFlyingTicks() + 1;
            m.rotateX((float) Math.toRadians(Math.min(t * t / 100, 1) * (-90 - p.getXRot())));
        } else if (swim > 0) {
            m.rotateX((float) Math.toRadians(swim * (p.isInWater() ? -90 - p.getXRot() : -90)));
            if (p.isVisuallySwimming()) m.translate(0, -PX, 0.3F * PX);
        }
        m.scale(-1, -1, 1).translate(0, -24.016F, 0);
        if (crouching) m.translate(0, 3.2F, 0).rotateX(0.5F);
    }

    /** How far (pixels) a swinging limb reaches back (+) or forward (-) at a height below the neck, on one side of the body. */
    float reach(float x, float y, boolean backwards) {
        float a = 0;
        if (y < 13) {
            if (Math.abs(x) < 3.5F) return 0;
            a = (float) Math.sin(Math.cos(walk + (x < 0 ? Math.PI : 0)) * armSwing) * y;
        } else {
            double swing = Math.cos(walk) * legSwing;
            float left = (float) Math.sin(-swing) * (y - 12), right = (float) Math.sin(swing) * (y - 12);
            a = Math.abs(x) < 2 ? (backwards ? Math.max(left, right) : Math.min(left, right)) : x < 0 ? right : left;
            if (crouching) a -= (y - 12) * 0.55F;
        }
        return backwards ? (crouching && y >= 13 ? a : Math.max(a, 0)) : Math.max(-a, 0);
    }
}
