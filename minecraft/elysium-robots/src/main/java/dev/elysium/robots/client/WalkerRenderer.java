package dev.elysium.robots.client;

import dev.elysium.robots.Stance;
import dev.elysium.robots.Walker;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

class WalkerRenderer extends MachineRenderer<Walker> {
    private static final float PX = 1 / 16f;

    WalkerRenderer(EntityRendererProvider.Context context) { super(context, "walker", 1.5f, Set.of("eye", "vent")); }

    @Override
    void place(Walker e, State s, Vec3 origin, float partial) {
        Stance st = e.stance();
        if (st == null) return;
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), turn = -yaw * Mth.DEG_TO_RAD;
        Vec3 middle = Stance.turned(st.sideways.get(partial), st.height.get(partial), st.ahead.get(partial), yaw);
        Matrix4f hull = new Matrix4f().translation(middle.toVector3f()).rotateY(turn)
                .rotateX((float) st.pitch.get(partial)).rotateZ((float) st.roll.get(partial));
        RandomSource r = RandomSource.create(e.look() ^ 0x5EED);
        for (String part : new String[] {"body", "vent", "shield"}) add(s, part, hull);
        for (String extra : new String[] {"mast", "crate", "pipe"}) if (r.nextBoolean()) add(s, extra, hull);

        // the lids over the vent: never quite shut, chattering as it charges, thrown open when it is stunned
        float age = e.age(partial), lids = switch (e.act()) {
            case Walker.STUNNED -> 1.5f;
            case Walker.AIM, Walker.BRACE -> 0.35f + 0.1f * Mth.sin(age * 2.4f);
            default -> 0.16f + 0.05f * Mth.sin(s.ageInTicks * 0.07f);
        };
        if (e.deathTime > 0) lids = 0.9f;
        add(s, "lid_a", new Matrix4f(hull).translate(0, 13 * PX, -16 * PX).rotateX(-lids));
        add(s, "lid_b", new Matrix4f(hull).translate(0, 13 * PX, 4 * PX).rotateY(Mth.PI).rotateX(-lids));

        float gunYaw = Mth.clamp(Mth.wrapDegrees(e.aimYaw(partial) - yaw), -75, 75) * Mth.DEG_TO_RAD, gunPitch = e.aimPitch(partial) * Mth.DEG_TO_RAD;
        add(s, "eye", new Matrix4f(hull).translate(Mth.clamp(-gunYaw, -1, 1) * 5 * PX, 4 * PX, 32 * PX));
        float recoil = e.act() == Walker.WALK && age < 6 && e.aimPitch(partial) != 0 ? 0.12f * (6 - age) / 6 : 0;
        add(s, "gun", new Matrix4f(hull).translate(0, -15 * PX, 18 * PX).rotateY(-gunYaw).rotateX(gunPitch - (float) st.pitch.get(partial)).translate(0, 0, -recoil));

        for (Stance.Foot f : st.feet) {
            if (f.tip == null) continue;
            int side = f.x > 0 ? 1 : -1;
            Vec3 hip = e.hull(1.05 * side, -0.25, Mth.clamp(f.z * 0.62, -1.15, 1.15), yaw, partial);
            Vec3 foot = f.was.lerp(f.tip, partial).subtract(origin), ankle = foot.add(0, 0.2, 0);
            Vec3 out = Stance.turned(side, 2.1, f.z * 0.25, yaw), knee = knee(hip, ankle, e.thigh, e.shin, out);
            // past its reach the bones are drawn long rather than torn off the foot
            add(s, "hip", hip);
            add(s, "thigh", between(hip, knee, out, 31 * PX));
            add(s, "knee", knee);
            add(s, "shin", between(knee, ankle, out, 36 * PX));
            float lift = f.planted() ? 0 : 0.35f;
            add(s, "foot", new Matrix4f().translation(foot.add(0, 0.09, 0).toVector3f()).rotateY(turn - side * 0.5f).rotateX(lift));
        }
        cables(s, e.cables(), origin, partial);
    }
}
