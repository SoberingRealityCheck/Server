package dev.elysium.robots;

import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.object.box.BoxPhysicsObject;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.fabric.event.FabricSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * A walking machine's body in Sable's physics: a hull and two-boned legs, each a rigid box with its own weight, on
 * ball joints with motors. The legs are told where their feet should be and the hull is held up by as much as the
 * standing legs can bear, so a blow shoves it, a wall stops it, a lamed leg lets its corner down, and with the
 * motors off it falls in a heap. Lengths are blocks, times seconds; x is to the left hand, z ahead.
 */
final class Rig {
    private static final Map<ServerLevel, List<Rig>> ALL = new WeakHashMap<>();
    private static final Quaterniond NONE = new Quaterniond();
    /** Motors work on accelerations, so these fit a leg of any weight. */
    private static final double STIFF = 1800, DAMP = 85;

    static void register() {
        FabricSablePrePhysicsTickEvent.EVENT.register((system, dt) -> {
            List<Rig> here = ALL.get(system.getLevel());
            if (here != null) for (Rig r : List.copyOf(here)) r.step(dt);
        });
    }

    static final class Leg {
        final Vector3d hip;
        final double thigh, shin;
        BoxPhysicsObject upper, lower;
        private GenericConstraintHandle top, bend;
        /** Where the foot should be, in the world, at the last two ticks. */
        final Vector3d goal = new Vector3d(), goalWas = new Vector3d();
        boolean planted = true;
        /** Ticks until it bears weight again. */
        int lame;

        Leg(Vector3d hip, double thigh, double shin) {
            this.hip = hip;
            this.thigh = thigh;
            this.shin = shin;
        }

        final Vector3d first = new Vector3d(), second = new Vector3d();
        Quaterniond a = NONE, b = NONE;

        /** Works out how both bones lie to bring the foot from the hip to a spot, the knee up and out. */
        void bend(Vector3dc from, Quaterniondc stands, Vector3dc foot) {
            Vector3d out = stands.transform(new Vector3d(Math.signum(hip.x), 2.1, hip.z * 0.4)), d = foot.sub(from, new Vector3d());
            double n = d.length(), m = Math.clamp(n, Math.abs(thigh - shin) + 0.05, (thigh + shin) * 0.995);
            d.div(Math.max(n, 1e-6));
            double k = (thigh * thigh - shin * shin + m * m) / (2 * m);
            Vector3d side = new Vector3d(out).fma(-out.dot(d), d).normalize();
            first.set(d).mul(k).fma(Math.sqrt(Math.max(thigh * thigh - k * k, 0)), side);
            second.set(d).mul(m).sub(first);
            a = along(first, out);
            b = along(second, out);
        }

        /** The far end of a bone. */
        Vec3 knee() { return end(upper, thigh); }
        Vec3 ankle() { return end(lower, shin); }

        private static Vec3 end(BoxPhysicsObject bone, double length) {
            Vector3d p = bone.getPose().orientation().transform(new Vector3d(0, 0, length / 2)).add(bone.getPose().position());
            return new Vec3(p.x, p.y, p.z);
        }
    }

    final ServerLevel level;
    final SubLevelPhysicsSystem system;
    final BoxPhysicsObject hull;
    final List<Leg> legs;
    private final double mass;
    private final Matrix3d inertia;
    private final RigidBodyHandle handle;
    private double sub;

    // What the machine asks of it.
    final Vector3d go = new Vector3d();
    double yaw, height, pitch, roll;
    /** How hard it may push itself along, and hold itself upright: 1 is a machine in good order, 0 a wreck. */
    double grip = 1, balance = 1;
    boolean limp;
    private double airborne;

    /** The legs' goals must be set: they are put together standing there. */
    Rig(ServerLevel level, Vec3 at, double yaw, Vector3dc half, double weight, List<Leg> legs) {
        this.level = level;
        this.legs = legs;
        this.yaw = yaw;
        system = SubLevelPhysicsSystem.require(level);
        Quaterniond turn = new Quaterniond().rotateY(yaw);
        hull = box(new Vector3d(at.x, at.y, at.z), turn, half, weight);
        double all = weight;
        for (Leg l : legs) {
            Vector3d hip = turn.transform(l.hip, new Vector3d()).add(at.x, at.y, at.z);
            double w = weight * 0.06;
            l.bend(hip, turn, l.goal);
            l.upper = box(new Vector3d(hip).fma(0.5, l.first), l.a, new Vector3d(0.22, 0.25, l.thigh / 2 * 0.92), w);
            l.lower = box(new Vector3d(hip).add(l.first).fma(0.5, l.second), l.b, new Vector3d(0.17, 0.17, l.shin / 2 * 0.95), w);
            l.top = joint(hull, l.upper, l.hip, new Vector3d(0, 0, -l.thigh / 2));
            l.bend = joint(l.upper, l.lower, new Vector3d(0, 0, l.thigh / 2), new Vector3d(0, 0, -l.shin / 2));
            all += 2 * w;
        }
        mass = all;
        Vector3d h = new Vector3d(half);
        inertia = new Matrix3d().scaling(weight / 3 * (h.y * h.y + h.z * h.z), weight / 3 * (h.x * h.x + h.z * h.z), weight / 3 * (h.x * h.x + h.y * h.y));
        handle = RigidBodyHandle.of(level, hull);
        ALL.computeIfAbsent(level, x -> new ArrayList<>()).add(this);
    }

    private BoxPhysicsObject box(Vector3d at, Quaterniond turn, Vector3dc half, double weight) {
        BoxPhysicsObject b = new BoxPhysicsObject(new Pose3d(at, new Quaterniond(turn), new Vector3d(), new Vector3d(1)), half, weight);
        system.addObject(b);
        return b;
    }

    private GenericConstraintHandle joint(BoxPhysicsObject a, BoxPhysicsObject b, Vector3dc onA, Vector3dc onB) {
        GenericConstraintHandle j = system.getPipeline().addConstraint(a, b, new GenericConstraintConfiguration(onA, onB, NONE, NONE,
                EnumSet.of(ConstraintJointAxis.LINEAR_X, ConstraintJointAxis.LINEAR_Y, ConstraintJointAxis.LINEAR_Z)));
        j.setContactsEnabled(false);
        return j;
    }

    /** Turned so that its z points along {@code way} and its y as near {@code up} as that allows. */
    static Quaterniond along(Vector3dc way, Vector3dc up) {
        Vector3d z = new Vector3d(way).normalize(), x = new Vector3d(up).cross(z);
        if (x.lengthSquared() < 1e-6) x.set(1, 0, 0).cross(z);
        x.normalize();
        Vector3d y = new Vector3d(z).cross(x);
        return new Quaterniond().setFromNormalized(new Matrix3d(x, y, z));
    }

    boolean gone() { return hull.isRemoved() || !hull.isActive(); }

    void remove() {
        List<Rig> here = ALL.get(level);
        if (here != null) here.remove(this);
        for (Leg l : legs) {
            for (GenericConstraintHandle j : new GenericConstraintHandle[] {l.top, l.bend}) if (j.isValid()) j.remove();
            for (BoxPhysicsObject b : new BoxPhysicsObject[] {l.upper, l.lower}) if (b.isActive()) system.removeObject(b);
        }
        if (hull.isActive()) system.removeObject(hull);
    }

    Vec3 at() {
        Vector3dc p = hull.getPose().position();
        return new Vec3(p.x(), p.y(), p.z());
    }

    /** A spot on the hull, in the world. */
    Vec3 on(double x, double y, double z) {
        Vector3d p = hull.getPose().orientation().transform(new Vector3d(x, y, z)).add(hull.getPose().position());
        return new Vec3(p.x, p.y, p.z);
    }

    Vec3 speed() {
        Vector3d v = handle.getLinearVelocity(new Vector3d());
        return new Vec3(v.x, v.y, v.z);
    }

    /** How far from upright the hull is, in radians. */
    double tilt() { return Math.acos(Math.clamp(hull.getPose().orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1)); }

    /** The way it faces, as the game counts it: degrees, 0 to the south. */
    float facing() {
        Vector3d f = hull.getPose().orientation().transform(new Vector3d(0, 0, 1));
        return (float) Math.toDegrees(Math.atan2(-f.x, f.z));
    }

    int standing() {
        int n = 0;
        for (Leg l : legs) if (l.planted && l.lame <= 0) n++;
        return n;
    }

    /** A blow: a change of the whole machine's speed, struck at a spot in the world. */
    void shove(Vec3 at, Vec3 by) {
        if (gone()) return;
        Vector3d push = new Vector3d(by.x, by.y, by.z).mul(mass), arm = new Vector3d(at.x, at.y, at.z).sub(hull.getPose().position());
        Quaterniond in = new Quaterniond(hull.getPose().orientation()).conjugate();
        handle.applyLinearAndAngularImpulse(in.transform(push, new Vector3d()), in.transform(arm.cross(push).mul(0.35)));
    }

    /** Off the ground, all legs at once. */
    void leap(Vec3 speed, double seconds) {
        Vec3 now = speed();
        handle.addLinearAndAngularVelocity(new Vector3d(speed.x - now.x, speed.y - now.y, speed.z - now.z), new Vector3d());
        for (Leg l : legs) {
            Vec3 v = speed.subtract(now);
            for (BoxPhysicsObject b : new BoxPhysicsObject[] {l.upper, l.lower}) RigidBodyHandle.of(level, b).addLinearAndAngularVelocity(new Vector3d(v.x, v.y, v.z), new Vector3d());
            l.planted = false;
        }
        airborne = seconds;
    }

    double gravity() { return new Vector3d(DimensionPhysicsData.getGravity(level)).length(); }
    boolean aloft() { return airborne > 0; }

    /** Once a game tick, before the physics runs. */
    void tick() {
        read();
        sub = 0;
        for (Leg l : legs) if (l.lame > 0) l.lame--;
    }

    private void read() {
        hull.updatePose();
        for (Leg l : legs) {
            l.upper.updatePose();
            l.lower.updatePose();
        }
    }

    private void step(double dt) {
        if (gone()) return;
        read();
        sub = Math.min(1, sub + dt * 20);
        if (airborne > 0) airborne -= dt;
        Pose3d pose = new Pose3d(hull.getPose());
        Quaterniond stands = pose.orientation();
        Vector3d speed = handle.getLinearVelocity(new Vector3d()), spin = handle.getAngularVelocity(new Vector3d());
        Vector3d gravity = new Vector3d(DimensionPhysicsData.getGravity(level));
        double bear = limp ? 0 : Math.min(1, standing() / (legs.size() * 0.5));
        if (bear > 0 && airborne <= 0) {
            Vector3d push = new Vector3d((go.x - speed.x) * 9, (height - pose.position().y) * 90 - speed.y * 17, (go.z - speed.z) * 9);
            double flat = Math.hypot(push.x, push.z), most = 34 * grip;
            if (flat > most) { push.x *= most / flat; push.z *= most / flat; }
            push.y = Math.clamp(push.y, -30, 60);
            push.sub(gravity).mul(mass * dt * bear);
            Quaterniond want = new Quaterniond().rotateY(yaw).rotateX(pitch).rotateZ(roll);
            // a corner whose leg is lame hangs down
            for (Leg l : legs) if (l.lame > 0) want.rotateX(0.13 * Math.signum(l.hip.z)).rotateZ(-0.16 * Math.signum(l.hip.x));
            Quaterniond error = want.mul(new Quaterniond(stands).conjugate(), new Quaterniond());
            if (error.w < 0) error.set(-error.x, -error.y, -error.z, -error.w);
            Vector3d twist = new Vector3d(error.x, error.y, error.z).mul(2 * 220 * balance).sub(new Vector3d(spin).mul(30 * (0.2 + 0.8 * balance)));
            if (twist.length() > 130) twist.normalize(130);
            Vector3d torque = inertia.transform(stands.transformInverse(twist)).mul(dt * Math.pow(mass / hull.getMass(), 0.6));
            handle.applyLinearAndAngularImpulse(stands.transformInverse(push), torque);
        }
        for (Leg l : legs) {
            boolean dead = limp || l.lame > 0;
            for (GenericConstraintHandle j : new GenericConstraintHandle[] {l.top, l.bend})
                for (ConstraintJointAxis axis : ConstraintJointAxis.ANGULAR) j.setMotor(axis, 0, dead ? 12 : STIFF, dead ? 7 : DAMP, false, 0);
            Vector3d hip = stands.transform(l.hip, new Vector3d()).add(pose.position()), foot = l.goalWas.lerp(l.goal, sub, new Vector3d());
            if (airborne > 0 || !l.planted && bear == 0) foot.set(hip).add(stands.transform(new Vector3d(l.hip.x * 0.6, -(l.thigh + l.shin) * 0.55, l.hip.z * 0.4)));
            l.bend(hip, stands, foot);
            l.top.setFrame1(l.hip, new Quaterniond(stands).conjugate().mul(l.a));
            l.bend.setFrame1(new Vector3d(0, 0, l.thigh / 2), new Quaterniond(l.a).conjugate().mul(l.b));
        }
    }
}
