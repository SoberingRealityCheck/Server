package dev.elysium.robots.client;

import dev.elysium.robots.Mite;
import dev.elysium.robots.Stance;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

class MiteRenderer extends MachineRenderer<Mite> {
    private static final float PX = 1 / 16f;

    MiteRenderer(EntityRendererProvider.Context context) { super(context, "mite", 0.35f, Set.of("eye")); }

    @Override
    void place(Mite e, State s, Vec3 origin, float partial) {
        Stance st = e.stance();
        if (st == null) return;
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), turn = -yaw * Mth.DEG_TO_RAD;
        float over = Math.min(1, (e.deathTime + partial) / 8) * (e.deathTime > 0 ? Mth.PI : 0);
        Matrix4f hull = new Matrix4f().translation(Stance.turned(st.sideways.get(partial), st.height.get(partial), st.ahead.get(partial), yaw).toVector3f())
                .rotateY(turn).rotateX((float) st.pitch.get(partial)).rotateZ((float) st.roll.get(partial) + over);
        add(s, "body", hull);
        add(s, "eye", new Matrix4f(hull).translate(0, PX, 6.5f * PX));
        int look = e.look();
        if ((look & 1) == 0) add(s, "antenna", new Matrix4f(hull).translate(-3 * PX, 2 * PX, -2 * PX).rotateX(-0.2f + 0.15f * Mth.sin(s.ageInTicks * 0.4f)));
        if ((look & 6) != 0) add(s, "tank", new Matrix4f(hull).translate(0, 3.5f * PX, -3 * PX));
        Entity on = e.welding() < 0 ? null : e.level().getEntity(e.welding());
        float up = on == null ? -0.5f + 0.1f * Mth.sin(s.ageInTicks * 0.13f) : -0.25f + 0.12f * Mth.sin(s.ageInTicks * 1.7f);
        add(s, "torch", new Matrix4f(hull).translate(3 * PX, 2 * PX, 4 * PX).rotateY(-0.2f).rotateX(up));
        if (on != null) {
            // a flickering arc from the torch to what it mends
            Vec3 from = Vec3.directionFromRotation(-15, yaw).scale(0.7).add(0, 0.55, 0);
            Vec3 middle = on.getPosition(partial).add(0, on.getBbHeight() * 0.5, 0).subtract(origin);
            Vec3 to = on.getBoundingBox().move(on.getPosition(partial).subtract(on.position())).clip(origin.add(from), origin.add(middle)).map(p -> p.subtract(origin)).orElse(middle);
            if (Mth.sin(s.ageInTicks * 2.3f + look) > -0.2f) {
                s.beamFrom = from;
                s.beamTo = to;
                s.beamWidth = 0.02f;
                s.beamHot = true;
            }
        }
        for (Stance.Foot f : st.feet) {
            if (f.tip == null) continue;
            int side = f.x > 0 ? 1 : -1;
            Vec3 hip = Stance.turned(0.3 * side, st.height.get(partial) - 0.04, f.z * 0.55, yaw), foot = f.was.lerp(f.tip, partial).subtract(origin);
            if (e.deathTime > 0) foot = hip.add(Stance.turned(0.25 * side, 0.4, f.z * 0.3, yaw));       // on its back, legs in the air
            Vec3 out = Stance.turned(side, 2, 0, yaw), knee = knee(hip, foot, 0.33, 0.44, out);
            add(s, "thigh", between(hip, knee, out, 5 * PX));
            add(s, "shin", between(knee, foot, out, 7 * PX));
        }
    }
}
