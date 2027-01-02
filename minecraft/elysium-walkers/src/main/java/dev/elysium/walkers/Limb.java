package dev.elysium.walkers;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * One chain of joints as it was built, and the angles that put its foot where the walker wants it.
 * Everything in here is measured from the connector's centre, along the world's axes at the time of building.
 */
final class Limb {
    /** What is saved: the moving parts from the body outwards, the joint each hangs by, how it may move, the foot's sole, the far end, whether an arm holds still, and its posed angles. */
    record Built(List<UUID> parts, List<Vec3> joints, List<Integer> modes, List<Vec3> foot, double sole, Vec3 tip, boolean holds, List<Double> pose) {
        static final Codec<Built> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.listOf().fieldOf("parts").forGetter(Built::parts), Vec3.CODEC.listOf().fieldOf("joints").forGetter(Built::joints),
                Codec.INT.listOf().fieldOf("modes").forGetter(Built::modes), Vec3.CODEC.listOf().fieldOf("foot").forGetter(Built::foot),
                Codec.DOUBLE.fieldOf("sole").forGetter(Built::sole),
                Vec3.CODEC.fieldOf("tip").forGetter(Built::tip), Codec.BOOL.fieldOf("holds").forGetter(Built::holds), Codec.DOUBLE.listOf().fieldOf("pose").forGetter(Built::pose)).apply(i, Built::new));
    }

    private static final Vector3dc UP = new Vector3d(0, 1, 0);
    private static final double SPREAD = 1.2, BEND = 2.6;
    /** A leg never swings up over its own hip. */
    private static final double HIP = 1.9;

    final Built built;
    final Vector3d[] joint;
    /** Middle of the sole; null for an arm. */
    final Vector3d foot;
    /** Where the bending ends: the foot, or the ankle if there is one. */
    private Vector3d end;
    private int bending;
    private final Vector3d normal = new Vector3d(), across = new Vector3d();
    /** Turn about the upright, sideways and bending axis of each joint, and what each would rather be. */
    private final double[] angle, easy, low, high, freedom;
    final double length;
    /** How close to its hip the leg can fold its end. */
    final double near;
    /** Each part's turn relative to the one before it: what its motors aim for. */
    final Quaterniond[] turn;
    int group;

    // Walking state, in the world.
    final Vector3d at = new Vector3d(), from = new Vector3d(), to = new Vector3d(), was = new Vector3d();
    boolean planted, swinging;
    /** Moved by hand just now; and, for an arm, whether it keeps its pose instead of hanging. */
    boolean held, holds, locked;

    /** The ship or other walker it stands on, if it isn't the land, and where on it. */
    ServerSubLevel deck;
    final Vector3d spot = new Vector3d();
    /** How far to the left of its place it goes while walking. */
    double lane;
    double time, lift;
    /** How far its swing bows out to the left around what is in the way, and how far beside its usual place it lands. */
    double bow;
    final Vector3d aside = new Vector3d();
    double looked;
    /** How much of its share of the weight it carries now, 0 to 1; and whether it is giving that up to step. */
    double load;
    boolean leaving, brief;

    Limb(Built built, Vector3dc fore) {
        this.built = built;
        int n = built.parts().size();
        joint = new Vector3d[n];
        turn = new Quaterniond[n];
        for (int i = 0; i < n; i++) {
            Vec3 j = built.joints().get(i);
            joint[i] = new Vector3d(j.x, j.y, j.z);
            turn[i] = new Quaterniond();
        }
        foot = built.foot().isEmpty() ? null : new Vector3d(built.foot().getFirst().x, built.foot().getFirst().y, built.foot().getFirst().z);
        angle = new double[n * 3]; easy = new double[n * 3]; low = new double[n * 3]; high = new double[n * 3]; freedom = new double[n * 3];
        holds = built.holds();
        Vector3d last = foot != null ? foot : new Vector3d(built.tip().x, built.tip().y, built.tip().z);
        // A short last part under three or more joints is a foot on an ankle: it stays level.
        boolean ankle = foot != null && n >= 3 && Math.abs(foot.y - joint[n - 1].y) <= 1.6;
        end = ankle ? joint[n - 1] : last;
        bending = ankle ? n - 1 : n;
        Vector3d whole = end.sub(joint[0], new Vector3d()), line = whole.normalize(new Vector3d()), out = new Vector3d();
        double sum = 0, most = 0.3, longest = 0;
        for (int i = 0; i < bending; i++) {
            Vector3d next = i + 1 < bending ? joint[i + 1] : end;
            sum += next.distance(joint[i]);
            longest = Math.max(longest, next.distance(joint[i]));
            if (i == 0) continue;
            Vector3d off = joint[i].sub(joint[0], new Vector3d());
            off.fma(-off.dot(line), line);
            if (off.length() > most) { most = off.length(); out.set(off); }
        }
        length = sum;
        near = Math.max(0, 2 * longest - sum);
        // The leg bends the way it was built. A straight one bends like a person's, knee to the front.
        boolean straight = out.lengthSquared() == 0;
        if (straight) out.set(fore);
        out.cross(line, normal).negate();
        if (normal.lengthSquared() < 1e-6) fore.cross(UP, normal);
        normal.normalize();
        if (Math.abs(normal.y) > 0.9) fore.cross(UP, normal).normalize();
        normal.cross(UP, across).normalize();
        for (int i = 0; i < bending; i++) {
            LegJointBlock.Mode mode = LegJointBlock.Mode.values()[built.modes().get(i)];
            int k = i * 3;
            // Past the hip the extra freedom is only there to be used when bending isn't enough.
            freedom[k] = mode.swings() ? i == 0 ? 1 : 0.15 : 0;
            freedom[k + 1] = mode == LegJointBlock.Mode.COMBINED ? i == 0 ? 1 : 0.1 : 0;
            freedom[k + 2] = mode.bends() ? 1 : 0;
            low[k] = -SPREAD; high[k] = SPREAD; low[k + 1] = -SPREAD; high[k + 1] = SPREAD;
            low[k + 2] = i == 0 ? -HIP : -BEND; high[k + 2] = i == 0 ? HIP : BEND;
            if (foot == null) {
                low[k] = low[k + 1] = low[k + 2] = -BEND; high[k] = high[k + 1] = high[k + 2] = BEND;
                if (i > 0 && mode == LegJointBlock.Mode.COMBINED) freedom[k] = freedom[k + 1] = 0.4;
                if (i == 0 || straight) continue;
            }
            if (i == 0) { if (straight) easy[k + 2] = 0.3; continue; }
            // A knee never folds back through straight.
            Vector3d before = joint[i].sub(joint[i - 1], new Vector3d()), after = (i + 1 < bending ? joint[i + 1] : end).sub(joint[i], new Vector3d());
            double bent = Math.atan2(before.cross(after, new Vector3d()).dot(normal), before.dot(after));
            if (straight && i == 1) { easy[k + 2] = -0.6; high[k + 2] = -0.04; }
            else if (bent > 0.1) low[k + 2] = 0.04 - bent;
            else if (bent < -0.1) high[k + 2] = -0.04 - bent;
        }
        if (built.pose().size() == easy.length) for (int i = 0; i < easy.length; i++) easy[i] = built.pose().get(i);
        System.arraycopy(easy, 0, angle, 0, angle.length);
        pose();
    }

    Vector3dc end() { return end; }
    boolean ankle() { return foot != null && end != foot; }

    /** Whether its motors carry it, or it hangs. */
    boolean firm() { return foot != null || holds || held; }

    /** Lets an arm keep the pose it was put in. */
    void settle() { System.arraycopy(angle, 0, easy, 0, angle.length); }

    /** Bends one joint by hand; false if it can't bend further. */
    boolean nudge(int part, double by) {
        if (part >= bending) return false;
        int k = part * 3 + (freedom[part * 3 + 2] > 0 ? 2 : 0);
        double was = easy[k];
        easy[k] = Math.clamp(easy[k] + by, low[k], high[k]);
        if (foot == null) { holds = true; System.arraycopy(easy, 0, angle, 0, angle.length); pose(); }
        return easy[k] != was;
    }

    /** Turns one joint about one of its axes (upright, sideways, bending) to exactly this angle. */
    void set(int part, int axis, double to) { angle[part * 3 + axis] = to; pose(); }

    Built saved() { return new Built(built.parts(), built.joints(), built.modes(), built.foot(), built.sole(), built.tip(), holds, java.util.Arrays.stream(easy).boxed().toList()); }

    private void pose() {
        for (int i = 0; i < bending; i++)
            turn[i].identity().rotateAxis(angle[i * 3], UP).rotateAxis(angle[i * 3 + 1], across).rotateAxis(angle[i * 3 + 2], normal);
    }

    void reach(Vector3dc hip, Quaterniondc body, Vector3dc goal, Quaterniondc level) { reach(hip, body, goal, level, 9); }

    /** Moves the angles towards putting the leg's end at {@code goal}. The body stands at {@code hip} with turn {@code body}; the foot points as {@code level}. */
    void reach(Vector3dc hip, Quaterniondc body, Vector3dc goal, Quaterniondc level, double most) {
        solve(hip, body, goal);
        // A leg that has folded itself the wrong way round, and can't get there so, starts again from the way it was built.
        double miss = foot == null ? 0 : solve(hip, body, goal);
        if (miss > 0.25) {
            double[] was = angle.clone();
            System.arraycopy(easy, 0, angle, 0, angle.length);
            if (freedom[0] > 0) {
                // Turned towards it first.
                Vector3d to = body.transformInverse(goal.sub(hip, new Vector3d())), is = end.sub(joint[0], new Vector3d());
                double turn = Math.atan2(to.x, to.z) - Math.atan2(is.x, is.z);
                angle[0] = Math.clamp(angle[0] + Math.atan2(Math.sin(turn), Math.cos(turn)), low[0], high[0]);
            }
            for (int i = 0; i < 4; i++) solve(hip, body, goal);
            if (solve(hip, body, goal) > miss - 0.2) System.arraycopy(was, 0, angle, 0, was.length);
        }
        Quaterniond[] before = new Quaterniond[bending];
        for (int i = 0; i < bending; i++) before[i] = new Quaterniond(turn[i]);
        pose();
        // Joints only turn so fast: a leg that finds another way to its spot goes over to it, and doesn't kick.
        for (int i = 0; i < bending; i++) {
            double far = 2 * Math.acos(Math.min(1, Math.abs(before[i].dot(turn[i]))));
            if (far > most) { before[i].slerp(turn[i], most / far); turn[i].set(before[i]); }
        }
        if (ankle()) {
            Quaterniond q = new Quaterniond(body);
            for (int i = 0; i < bending; i++) q.mul(turn[i]);
            q.conjugate().mul(level, turn[bending]);
        }
    }

    /** Six steps towards it; returns how far off the last one still was. */
    private double solve(Vector3dc hip, Quaterniondc body, Vector3dc goal) {
        double missed = 0;
        int n = bending * 3;
        Vector3d[] axis = new Vector3d[n], column = new Vector3d[n], place = new Vector3d[bending];
        double[] ease = new double[n];
        Matrix3d square = new Matrix3d();
        for (int round = 0; round < 6; round++) {
            Quaterniond q = new Quaterniond(body);
            Vector3d p = new Vector3d(hip);
            for (int i = 0; i < bending; i++) {
                place[i] = new Vector3d(p);
                axis[i * 3] = q.transform(UP, new Vector3d());
                q.rotateAxis(angle[i * 3], UP);
                axis[i * 3 + 1] = q.transform(across, new Vector3d());
                q.rotateAxis(angle[i * 3 + 1], across);
                axis[i * 3 + 2] = q.transform(normal, new Vector3d());
                q.rotateAxis(angle[i * 3 + 2], normal);
                p.add(q.transform((i + 1 < bending ? joint[i + 1] : end).sub(joint[i], new Vector3d())));
            }
            Vector3d miss = goal.sub(p, new Vector3d());
            missed = miss.length();
            if (miss.length() > 1) miss.normalize();
            // Damped least squares; what is left over drifts back to the easy pose.
            double damp = 0.0004 * length * length;
            square.zero(); square.m00 = damp; square.m11 = damp; square.m22 = damp;
            for (int k = 0; k < n; k++) {
                column[k] = axis[k].cross(p.sub(place[k / 3], new Vector3d()), new Vector3d());
                ease[k] = freedom[k] == 0 ? 0 : 0.1 * (easy[k] - angle[k]);
                miss.fma(-ease[k], column[k]);
                Vector3d c = column[k];
                double f = freedom[k];
                square.m00 += f * c.x * c.x; square.m01 += f * c.x * c.y; square.m02 += f * c.x * c.z;
                square.m10 += f * c.y * c.x; square.m11 += f * c.y * c.y; square.m12 += f * c.y * c.z;
                square.m20 += f * c.z * c.x; square.m21 += f * c.z * c.y; square.m22 += f * c.z * c.z;
            }
            Vector3d y = square.invert(new Matrix3d()).transform(miss, new Vector3d());
            for (int k = 0; k < n; k++)
                angle[k] = Math.clamp(angle[k] + Math.clamp(freedom[k] * column[k].dot(y) + ease[k], -0.4, 0.4), low[k], high[k]);
        }
        return missed;
    }
}
