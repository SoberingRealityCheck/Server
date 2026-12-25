package dev.elysium.sentry;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * How a drone turns, thrusts and aims: springy servos with rate limits, and reflexes that run a few ticks behind.
 * Nothing here scripts a mistake. Overshoot, lag, drifting wide and two guns disagreeing all come out of these
 * limits, and every drone rolls its own from its look seed.
 */
public final class Aim {
    /** How far a gun swings out from its own side of the body, and how far across the front, in degrees. */
    private static final float OUTWARD = 75, INWARD = 28, UP = 55, DOWN = 70;
    private static final int MEMORY = 16;

    /** A turning part: a spring pulls it to where it should be, friction is short of stopping it dead. */
    private static final class Servo {
        final float pull, drag, top;
        float at, speed;

        Servo(float pull, float damping, float top) {
            this.pull = pull;
            this.drag = 2 * damping * Mth.sqrt(pull);
            this.top = top;
        }

        void turn(float error) {
            speed = Mth.clamp(speed + pull * error - drag * speed, -top, top);
            at += speed;
        }

        void limit(float min, float max) {
            if (at < min || at > max) speed = 0;
            at = Mth.clamp(at, min, max);
        }
    }

    private static final class Gun {
        Servo yaw, pitch;
        int delay;                 // ticks its picture of the target is behind
        float lead;                // how much of a round's flight time it allows for
        float sway, rate, phase;   // a slow wander of the barrel, in degrees
    }

    private final Gun[] guns = new Gun[2];
    private final Servo body, headYaw, headPitch;
    /** How far the eye swings from dead ahead, and how quickly it looks about on patrol. */
    private static final float NECK = 65, NOD_UP = 40, NOD_DOWN = 60;
    private final float scan, stoop, wander;
    /**
     * The rockets. Most they add in a tick, how wrong its speed has to be before they light, the gap between
     * burns, and how far off line a burn can go.
     */
    final double thrust, slack, stray;
    final int pause;
    private final Vec3[] seen = new Vec3[MEMORY];
    private int newest, known;

    Aim(int look, float facing) {
        Random r = new Random(look * 31L + 7);
        body = new Servo(between(r, 0.035f, 0.07f), between(r, 0.45f, 0.7f), between(r, 6, 10));
        body.at = facing;
        thrust = between(r, 0.055f, 0.085f);
        slack = between(r, 0.07f, 0.12f);
        stray = between(r, 0.2f, 0.45f);
        pause = 4 + r.nextInt(6);
        float neck = between(r, 0.06f, 0.11f), slack = between(r, 0.45f, 0.7f);
        headYaw = new Servo(neck, slack, between(r, 5, 9));
        headPitch = new Servo(neck, slack, between(r, 4, 7));
        scan = between(r, 0.025f, 0.05f);
        stoop = between(r, 22, 38);
        wander = between(r, 0, Mth.TWO_PI);
        for (int i = 0; i < 2; i++) {
            Gun g = guns[i] = new Gun();
            float pull = between(r, 0.09f, 0.17f), damping = between(r, 0.4f, 0.7f), top = between(r, 4.5f, 8);
            g.yaw = new Servo(pull, damping, top);
            g.pitch = new Servo(pull, damping, top * 0.8f);
            g.delay = 3 + r.nextInt(5);
            g.lead = between(r, 0.6f, 1.0f);
            g.sway = between(r, 0.6f, 2.2f);
            g.rate = between(r, 0.08f, 0.17f);
            g.phase = between(r, 0, Mth.TWO_PI);
        }
    }

    private static float between(Random r, float min, float max) { return min + r.nextFloat() * (max - min); }

    /** A burn shakes everything bolted to the hull: the guns and the eye get knocked off and settle again. */
    void jolt(float x, float y) {
        for (Gun g : guns) {
            g.yaw.speed += x * g.sway;
            g.pitch.speed += y * g.sway;
        }
        headYaw.speed += x;
        headPitch.speed += y;
    }

    /** Takes a look at the target. */
    void watch(Vec3 where) {
        newest = (newest + 1) % MEMORY;
        seen[newest] = where;
        if (known < MEMORY) known++;
    }

    void forget() { known = 0; }

    /** Where it last saw them, or null. */
    Vec3 lastSeen() { return known == 0 ? null : seen[newest]; }

    private Vec3 ago(int ticks) { return seen[Math.floorMod(newest - Math.min(ticks, known - 1), MEMORY)]; }

    /**
     * Turns the body toward a heading and returns where it now faces. It has weight, so it swings past and comes
     * back.
     */
    float face(float heading) {
        body.turn(Mth.wrapDegrees(heading - body.at));
        return body.at = Mth.wrapDegrees(body.at);
    }

    /**
     * Swings one gun toward where it believes the target will be: what it saw a few ticks ago, carried on in a
     * straight line. Someone who holds their course gets found; someone who turns leaves it aiming at nothing.
     */
    void track(int i, Vec3 pod, float facing, long time, double boltSpeed) {
        Gun g = guns[i];
        float wantYaw = 0, wantPitch = 8;
        if (known > 0) {
            Vec3 then = ago(g.delay);
            Vec3 drift = known > g.delay + 3 ? then.subtract(ago(g.delay + 3)).scale(1 / 3.0) : Vec3.ZERO;
            double ahead = g.delay + g.lead * pod.distanceTo(then) / boltSpeed;
            Vec3 to = then.add(drift.scale(ahead)).subtract(pod);
            wantYaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - facing);
            wantPitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
            wantYaw += g.sway * Mth.sin(time * g.rate + g.phase);
            wantPitch += g.sway * 0.7f * Mth.sin(time * g.rate * 1.3f + g.phase);
        }
        float min = i == 0 ? -OUTWARD : -INWARD, max = i == 0 ? INWARD : OUTWARD;
        wantYaw = Mth.clamp(wantYaw, min, max);
        g.yaw.turn(wantYaw - g.yaw.at);
        g.yaw.limit(min, max);
        g.pitch.turn(Mth.clamp(wantPitch, -UP, DOWN) - g.pitch.at);
        g.pitch.limit(-UP, DOWN);
    }

    /**
     * Turns the eye: after what it believes it is watching, and a few ticks late, or when there is nothing to watch,
     * slowly over the ground below.
     */
    void look(Vec3 eye, Vec3 at, float facing, long time) {
        float wantYaw, wantPitch;
        if (at != null) {
            Vec3 to = at.subtract(eye);
            wantYaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - facing);
            wantPitch = (float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
        } else {
            wantYaw = NECK * 0.8f * Mth.sin(time * scan + wander);
            wantPitch = stoop + 12 * Mth.sin(time * scan * 1.7f + wander);
        }
        headYaw.turn(Mth.clamp(wantYaw, -NECK, NECK) - headYaw.at);
        headYaw.limit(-NECK, NECK);
        headPitch.turn(Mth.clamp(wantPitch, -NOD_UP, NOD_DOWN) - headPitch.at);
        headPitch.limit(-NOD_UP, NOD_DOWN);
    }

    /** Where the target looked to be, its reflexes being what they are. */
    Vec3 believed() { return known == 0 ? null : ago(guns[0].delay); }

    float headYaw() { return headYaw.at; }
    float headPitch() { return headPitch.at; }
    float yaw(int i) { return guns[i].yaw.at; }
    float pitch(int i) { return guns[i].pitch.at; }
}
