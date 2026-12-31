package dev.elysium.robots.client;

import dev.elysium.robots.Sentinel;
import dev.elysium.robots.Stance;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

class SentinelRenderer extends MachineRenderer<Sentinel> {
    private static final float PX = 1 / 16f;

    SentinelRenderer(EntityRendererProvider.Context context) { super(context, "sentinel", 0.9f, Set.of("eye", "core")); }

    private static boolean shining(Sentinel e) { return e.isAlive() && (e.act() == Sentinel.TRACK || e.act() == Sentinel.LOCK || e.act() == Sentinel.SPIN || e.act() == Sentinel.FIRE && e.age(0) < 3); }

    /** Its light reaches far past it, and must not go out because it is off the screen. */
    @Override
    protected AABB getBoundingBoxForCulling(Sentinel e) { return super.getBoundingBoxForCulling(e).inflate(shining(e) ? Sentinel.RANGE : 0); }

    @Override
    void place(Sentinel e, State s, Vec3 origin, float partial) {
        if (e.claws == null) return;
        float yaw = e.aimYaw(partial), pitch = e.aimPitch(partial), turn = -yaw * Mth.DEG_TO_RAD, age = e.age(partial);
        Vec3 up = new Vec3(0, 1, 0);
        add(s, "base", new Vec3(0, 1, 0));
        for (Vec3 claw : e.claws) {
            Vec3 foot = claw.subtract(origin), out = foot.multiply(1, 0, 1).normalize(), hip = out.scale(0.55).add(0, 1.05, 0);
            add(s, "leg", between(hip, foot.add(0, 0.1, 0), up, 26 * PX));
            add(s, "claw", foot.add(0, 0.05, 0));
        }
        // the stalk folds behind the way it looks, and the kick of a shot goes down it
        Vec3 way = Vec3.directionFromRotation(0, yaw), root = new Vec3(0, 1.65, 0);
        double kick = e.kick.get(partial);
        Vec3 head = new Vec3(0, e.headHeight(partial), 0).subtract(way.scale(kick * 0.5));
        Vec3 neck = head.subtract(0, 0.55, 0).subtract(way.scale(0.12)), elbow = knee(root, neck, 0.72, 0.72, way.scale(-1).add(0, 0.2, 0));
        add(s, "joint", root);
        add(s, "arm", between(root, elbow, way, 20 * PX));
        add(s, "joint", elbow);
        add(s, "arm", between(elbow, neck, way, 20 * PX));
        add(s, "joint", neck);
        float shake = e.act() == Sentinel.LOCK && age < Sentinel.LOCK_TICKS - 6 ? 0.012f * Mth.sin(age * 5) : 0;
        Matrix4f h = new Matrix4f().translation(head.toVector3f()).rotateY(turn).rotateX(pitch * Mth.DEG_TO_RAD - (float) kick * 0.5f + shake);
        for (String part : new String[] {"head", "eye", "core"}) add(s, part, h);
        add(s, "lance", new Matrix4f(h).translate(0, 0, -(float) kick * 0.8f));
        float spin = switch (e.act()) {
            case Sentinel.SPIN -> age * age * 0.05f;
            case Sentinel.BURST -> Sentinel.SPIN_TICKS * Sentinel.SPIN_TICKS * 0.05f + age * 1.7f;
            default -> 0;
        };
        add(s, "gun", h);
        add(s, "barrels", new Matrix4f(h).translate(-12 * PX, 0, 0).rotateZ(spin));
        // the pod's lid is up while there is something to come out of it
        float pod = e.act() == Sentinel.POD ? Math.min(1, age / 10) : e.act() == Sentinel.SALVO ? 1 : 0;
        add(s, "pod", h);
        add(s, "lid", new Matrix4f(h).translate(12 * PX, 7 * PX, 8 * PX).rotateX(-1.9f * pod));
        if ((e.look() & 8) == 0) add(s, "dish", h);
        for (int i = 0; i < 5; i++) {
            add(s, "petal", new Matrix4f(h).rotateZ(i * Mth.TWO_PI / 5).translate(0, 9 * PX, -5 * PX).rotateX((float) e.open.get(partial)));
        }
        cables(s, e.cables(), origin, partial);
        if (!shining(e)) return;
        Vec3 aim = Vec3.directionFromRotation(pitch, yaw), muzzle = new Vec3(0, Sentinel.HEAD, 0).add(aim.scale(Sentinel.MUZZLE));
        // drawn from the lance itself, to where the line it fires along ends
        s.beamFrom = head.add(aim.scale(Sentinel.MUZZLE)).subtract(0, 0.5 * Mth.cos(pitch * Mth.DEG_TO_RAD), 0);
        s.beamTo = e.lightEnd(origin.add(muzzle), aim).subtract(origin);
        s.beamHot = e.act() == Sentinel.FIRE;
        if (s.beamHot) {                                              // the round on its way: a streak a few blocks long, gone in three ticks
            Vec3 path = s.beamTo.subtract(s.beamFrom);
            double far = path.length(), nose = Math.min(1, (age + 0.6) / 2.6), tail = Math.max(0, nose - 7 / Math.max(far, 1));
            s.beamTo = s.beamFrom.add(path.scale(nose));
            s.beamFrom = s.beamFrom.add(path.scale(tail));
        }
        s.beamWidth = switch (e.act()) {
            case Sentinel.FIRE -> 0.09f;
            // flickering while it looks, steady once it has you, heavier for the moment it holds still
            case Sentinel.LOCK -> age >= Sentinel.LOCK_TICKS - 6 ? 0.022f : 0.01f;
            default -> (int) (age * 0.7f) % 3 == 0 ? 0.003f : 0.008f;
        };
    }
}
