package dev.elysium.robots.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import static dev.elysium.robots.client.MachineRenderer.*;

/** Small helpers the five renderers share. */
final class Limbs {
    static final float PX = 1 / 16f;

    /** A two-boned limb with a joint; bones are drawn as long as they have to be, with `long_` as their size in pixels. */
    static void bent(State s, Vec3 a, Vec3 b, float la, float lb, Vec3 out, String upper, String lower, String joint) {
        Vec3 k = knee(a, b, la * PX, lb * PX, out);
        add(s, upper, between(a, k, out, la * PX));
        add(s, lower, between(k, b, out, lb * PX));
        if (joint != null) add(s, joint, k);
    }

    /** Pieces strung from a to b, each about `size` blocks long, overlapping rather than stretched. */
    static void strung(State s, String part, Vec3 a, Vec3 b, Vec3 up, double size, float scale) {
        double far = b.distanceTo(a);
        int n = Math.max(1, (int) Math.ceil(far / size - 0.05));
        Vec3 u = b.subtract(a).normalize();
        for (int i = 0; i < n; i++) {
            Vec3 p = n == 1 ? a : a.add(u.scale(i * (far - size) / (n - 1)));
            add(s, part, between(p, p.add(u), up, 1).scale(scale, scale, n == 1 ? (float) (scale * far / size) : scale));
        }
    }

    static Vec3 on(Matrix4f m, double x, double y, double z) {
        var v = m.transformPosition(new org.joml.Vector3f((float) x, (float) y, (float) z).mul(PX));
        return new Vec3(v.x, v.y, v.z);
    }

    static Matrix4f basis(Vec3 at, Vec3 forward, Vec3 up) { return between(at, at.add(forward.normalize()), up, 1); }
}
