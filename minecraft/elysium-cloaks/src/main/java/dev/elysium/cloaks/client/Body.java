package dev.elysium.cloaks.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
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
    private Vec3 last;
    boolean jumped;

    void tick(ClientLevel level, Avatar p, boolean armored) {
        this.armored = armored;
        Vec3 at = p.position();
        Vec3 moved = last == null ? Vec3.ZERO : at.subtract(last);
        jumped = last == null || moved.lengthSqr() > 64;
        if (jumped) moved = Vec3.ZERO;
        last = at;
        Vector3f was = new Vector3f(velocity);
        velocity.lerp(new Vector3f((float) moved.x, (float) moved.y, (float) moved.z).mul(20), 0.5F);
        jolt.set(was).sub(velocity).mul(20 * PX * 0.2F);
        if (jolt.length() > 140) jolt.normalize(140);

        LivingWind.at(level, at.x, at.y + 1.2, at.z, fresh);
        wind.lerp(p.isInWater() ? fresh.mul(0) : fresh, 0.15F);
        airBefore.set(air);
        air.set(wind).sub(velocity);
        if (air.length() > FASTEST) air.normalize(FASTEST);

        float speed = p.walkAnimation.speed(1);
        walk = p.walkAnimation.position(1) * 0.6662F;
        armSwing = Math.min(speed, 1);
        legSwing = 1.4F * Math.min(speed, 1);
        if (p.isPassenger()) armSwing = legSwing = 0;
        crouching = p.isCrouching();
        lying = p.getPose() == Pose.SLEEPING;
        before.set(now);
        pose(p, now);
        if (jumped) before.set(now);
        now.invert(back);
    }

    /** The same turns, in the same order, as the game's player renderer makes before it draws the torso. */
    private void pose(Avatar p, Matrix4f m) {
        m.identity().rotateY((float) Math.toRadians(180 - p.yBodyRot));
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
