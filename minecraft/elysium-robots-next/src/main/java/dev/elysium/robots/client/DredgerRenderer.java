package dev.elysium.robots.client;

import dev.elysium.robots.Dredger;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

import static dev.elysium.robots.client.Limbs.*;

class DredgerRenderer extends MachineRenderer<Dredger> {
    DredgerRenderer(EntityRendererProvider.Context context) { super(context, "dredger", 0, Set.of("eye", "throat", "belly")); }
    @Override protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(Dredger e) { return super.getBoundingBoxForCulling(e).inflate(9); }

    @Override
    void place(Dredger e, State s, Vec3 origin, float partial) {
        Vec3 mid = new Vec3(0, 0.75, 0), up = new Vec3(0, 1, 0);
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), age = e.age(partial);
        float jaw = (float) e.jaw.get(partial), roll = (float) e.belly.get(partial) * ((e.look() & 1) == 0 ? 1 : -1);
        float nod = switch (e.act()) { case Dredger.REAR -> -0.5f; case Dredger.LUNGE -> 0.25f; case Dredger.STRANDED -> 0.1f * Mth.sin(age * 0.35f); default -> 0.05f * Mth.sin(s.ageInTicks * 0.09f); };
        Matrix4f head = new Matrix4f().translation(mid.toVector3f()).rotateY(-yaw * Mth.DEG_TO_RAD).rotateX(nod).rotateZ(roll * 0.8f);
        for (String p : new String[] {"head", "eye", "throat"}) add(s, p, head);
        add(s, "jaw", new Matrix4f(head).translate(0, -7 * PX, -4 * PX).rotateX(jaw * 0.75f));
        Vec3 last = mid;
        for (int i = 1; i <= Dredger.SEGMENTS; i++) {
            Vec3 at = e.segment(i, partial).subtract(origin).add(mid), next = i == Dredger.SEGMENTS ? at.add(at.subtract(last)) : e.segment(i + 1, partial).subtract(origin).add(mid);
            at = at.add(0, 0.07 * Mth.sin(s.ageInTicks * 0.12f - i * 0.9f), 0);
            float thin = i > 5 ? 1 - 0.11f * (i - 5) : 1, wave = e.act() == Dredger.STRANDED ? 0.25f * Mth.sin(age * 0.5f - i) : 0;
            Vec3 way = last.subtract(next);
            Matrix4f m = basis(at, way.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : way, up).rotateZ(roll * 2.1f + wave).scale(thin);
            add(s, "segment", m);
            add(s, "belly", m);
            add(s, i % 2 == 0 ? "scoop" : "fin", m);
            if ((e.look() >> i & 3) == 0) add(s, "weed", m);
            if (i == Dredger.SEGMENTS) {
                Matrix4f screw = new Matrix4f(m).translate(0, 0, -12 * PX);
                add(s, "screw", screw);
                float spin = s.ageInTicks * (e.act() == Dredger.PROWL ? 0.25f : 0.8f);
                for (int k = 0; k < 4; k++) add(s, "blade", new Matrix4f(screw).translate(0, 0, -8 * PX).rotateZ(spin + k * Mth.HALF_PI).rotateY(0.5f));
            }
            last = at;
        }
    }
}
