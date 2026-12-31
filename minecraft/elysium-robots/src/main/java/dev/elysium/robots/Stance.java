package dev.elysium.robots;

import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.function.Consumer;

/**
 * A walking body with no keyframes. A foot stays planted where it is until the body has left it behind, then swings to
 * the nearest hold ahead, found by feeling downward; feet of one group only lift while the other stands. The body hangs
 * on springs from the feet: it rides at their height, tilts with the ground they found, leans off a lifted leg and
 * takes a jolt from everything that happens to it. The machines without a physics body keep it on the client, which alone needs it; {@link Rig} takes the feet and the lie of the land from it.
 */
public final class Stance {
    public static final class Foot {
        /** Where it likes to stand, from the body's middle: x to the left hand, z ahead. */
        public final double x, z;
        final int group;
        Vec3 from, to;
        float step = 1;
        /** Whether there is ground where it stands or is about to. */
        boolean sure = true;
        /** How much of its share of the weight it carries, 0 to 1, and whether it is being relieved of it to step. Only a heavy body minds. */
        float load = 1;
        boolean leaving;
        public Vec3 tip, was;
        /** While set, the foot is held up here instead of standing. */
        public Vec3 hoist;

        public Foot(double x, double z, int group) {
            this.x = x;
            this.z = z;
            this.group = group;
        }

        public boolean planted() { return step >= 1 && hoist == null; }
    }

    /** A number on a spring, and its last value for smooth drawing. */
    public static final class Spring {
        public double at, was, speed;
        private final double pull, keep;

        public Spring(double pull, double keep) {
            this.pull = pull;
            this.keep = keep;
        }

        public void to(double want) {
            was = at;
            speed = (speed + (want - at) * pull) * keep;
            at += speed;
        }

        public double get(float partial) { return Mth.lerp(partial, was, at); }
    }

    public final Foot[] feet;
    /** A heavy body takes the weight off a foot before it lifts it, and one at a time unless it is in a hurry. */
    boolean heavy;
    /** How fast it means to go, a tick, for a heavy body: it sets its feet further out on the side it is falling to. */
    Vec3 wish = Vec3.ZERO;
    /** The height of the ground its feet found, in the world, and how that slopes, nose down and right side down. */
    double ground, slopePitch, slopeRoll;
    private final double stride, lift, reach;
    private final int swing;
    /** Height over the entity's feet, nose down, right side down, and the shift off a lifted leg. */
    public final Spring height = new Spring(0.16, 0.72), pitch = new Spring(0.13, 0.74), roll = new Spring(0.13, 0.74),
            sideways = new Spring(0.1, 0.7), ahead = new Spring(0.1, 0.7);

    public Stance(Foot[] feet, double stride, double lift, double reach, int swing) {
        this.feet = feet;
        this.stride = stride;
        this.lift = lift;
        this.reach = reach;
        this.swing = swing;
    }

    /** A spot given from the body's middle, turned to face the way it faces. */
    public static Vec3 turned(double x, double y, double z, float yaw) {
        double a = Math.toRadians(yaw), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(x * c - z * s, y, x * s + z * c);
    }

    /**
     * One tick.
     *
     * @param ride  how high the body should hang above its feet
     * @param lean  nose down, in radians, on top of what the ground says
     * @param landed told of each foot that comes down
     */
    public void tick(Level level, Vec3 at, float yaw, Vec3 going, double ride, double lean, Consumer<Vec3> landed) {
        boolean[] up = new boolean[8];
        for (Foot f : feet) if (f.step < 1) up[f.group] = true;
        double speed = going.horizontalDistance();
        int quick = Math.max(swing < 6 ? 2 : 3, (int) (swing / (1 + speed * 4)));
        Foot turn = heavy ? next(at, yaw, speed) : null;
        for (Foot f : feet) {
            Vec3 home = at.add(turned(f.x, 0, f.z, yaw));
            if (f.tip == null || f.tip.distanceTo(home) > reach * 2) {
                f.tip = f.was = f.from = f.to = hold(level, at, home, f);
                f.step = 1;
                continue;
            }
            f.was = f.tip;
            if (f.hoist != null) {
                f.load = Math.max(0, f.load - 0.34f);
                f.leaving = false;
                f.tip = f.tip.lerp(f.hoist, 0.3);
                f.from = f.to = f.tip;
                f.step = 0.6f;                                     // let go, it comes straight down
                f.to = hold(level, at, home, f);
                continue;
            }
            if (f.step < 1) {
                f.step = Math.min(1, f.step + 1f / quick);
                // quick off the ground, slower to set down
                double t = f.step * f.step * (3 - 2 * f.step);
                f.tip = f.from.lerp(f.to, t).add(0, Math.sin(Math.PI * Math.sqrt(f.step)) * lift, 0);
                if (f.step >= 1) {
                    f.tip = f.to;
                    f.load = 0.15f;
                    height.speed -= lift * 0.05;
                    landed.accept(f.tip);
                }
                continue;
            }
            double behind = f.tip.subtract(home).horizontalDistance();
            if (heavy) {
                boolean hurry = speed > HURRY;
                if (turn == f || hurry && turn != null && turn.group == f.group && behind > stride * 0.35) f.leaving = true;
                f.load = f.leaving ? Math.max(0, f.load - (hurry ? 0.5f : 0.2f)) : Math.min(1, f.load + (hurry ? 0.5f : 0.3f));
                if (f.leaving && f.load <= 0 || behind > trail(speed) * 1.6) lift(level, at, home, f, going, speed, quick);
                continue;
            }
            boolean due = behind > (speed > 0.01 ? stride : stride * 0.45) || Math.abs(f.tip.y - at.y) > reach;
            boolean clear = true;
            for (int g = 0; g < up.length; g++) if (g != f.group && up[g]) clear = false;
            if (due && (clear || behind > stride * 2.2)) {
                Vec3 ahead = speed > 0.01 ? going.multiply(1, 0, 1).normalize().scale(speed * quick + Math.min(stride * 0.9, speed * quick)) : Vec3.ZERO;
                Vec3 next = hold(level, at, home.add(ahead), f);
                if (next.distanceTo(f.tip) < 0.08) continue;
                f.from = f.tip;
                f.to = next;
                f.step = 0;
                up[f.group] = true;
            }
        }
        double mean = 0, xx = 0, zz = 0, xy = 0, zy = 0, px = 0, pz = 0;
        for (Foot f : feet) mean += ground(f) - at.y;
        mean = Mth.clamp(mean / feet.length, -1.2, 1.2);
        for (Foot f : feet) {
            double y = ground(f) - at.y - mean;
            xx += f.x * f.x;
            zz += f.z * f.z;
            xy += f.x * y;
            zy += f.z * y;
            if (!f.planted()) {
                px -= f.x * 0.07;
                pz -= f.z * 0.05;
            }
        }
        ground = at.y + mean;
        slopePitch = Mth.clamp(-Math.atan(zy / Math.max(zz, 1e-6)), -0.5, 0.5);
        slopeRoll = Mth.clamp(Math.atan(xy / Math.max(xx, 1e-6)), -0.4, 0.4);
        height.to(mean + ride);
        pitch.to(slopePitch + lean + pz * 0.25);
        roll.to(slopeRoll - px * 0.3);
        sideways.to(px);
        ahead.to(pz);
    }

    /** Blocks a tick past which it goes on pairs of feet. */
    private static final double HURRY = 0.06;

    /** The foot whose turn it is: the one left furthest behind, once those that must carry the body meanwhile have taken the weight. */
    private Foot next(Vec3 at, float yaw, double speed) {
        boolean hurry = speed > HURRY;
        Foot best = null;
        double most = speed > 0.01 ? trail(speed) - speed * (hurry ? 2 : 4) : stride * 0.45;
        for (Foot f : feet) {
            if (f.tip == null || f.step < 1 || f.leaving || f.hoist != null) return null;
            double behind = f.tip.subtract(at.add(turned(f.x, 0, f.z, yaw))).horizontalDistance();
            if (Math.abs(f.tip.y - at.y) > reach) behind += reach;
            if (behind > most) {
                most = behind;
                best = f;
            }
        }
        for (Foot f : feet) if (best != null && (hurry ? f.group != best.group : f != best) && f.load < 0.75f) return null;
        return best;
    }

    /** How far a foot may be left behind: longer strides the faster it goes. */
    private double trail(double speed) { return stride * (0.8 + Math.min(0.8, speed * 2)); }

    private void lift(Level level, Vec3 at, Vec3 home, Foot f, Vec3 going, double speed, int quick) {
        f.leaving = false;
        // as far ahead of where the hip will be by then as it will be let trail behind: any less and its push would drive the body on
        Vec3 level_ = going.multiply(1, 0, 1), ahead = speed > 0.01 ? level_.scale(quick + Math.min(6, trail(speed) / speed)).add(level_.subtract(wish).scale(2.5)) : Vec3.ZERO;
        if (ahead.length() > 3) ahead = ahead.normalize().scale(3);
        Vec3 next = hold(level, at, home.add(ahead), f);
        if (next.distanceTo(f.tip) < 0.08) return;
        f.from = f.tip;
        f.to = next;
        f.step = 0;
        f.load = 0;
    }

    private static double ground(Foot f) { return f.hoist != null ? f.to.y : f.step < 1 ? Mth.lerp(f.step, f.from.y, f.to.y) : f.tip.y; }

    /** Something to stand on at or near a spot: right there, else feeling back toward the body, else the air level with it. */
    private Vec3 hold(Level level, Vec3 at, Vec3 want, Foot f) {
        f.sure = true;
        for (double near : new double[] {1, 0.75, 1.25, 0.5}) {
            Vec3 spot = at.lerp(want, near);
            BlockHitResult hit = level.clip(new ClipContext(new Vec3(spot.x, at.y + reach * 0.75, spot.z), new Vec3(spot.x, at.y - reach, spot.z),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK && !hit.isInside()) return hit.getLocation();
        }
        f.sure = false;
        return new Vec3(want.x, at.y - 0.3, want.z);
    }
}
