package dev.elysium.robots.client;

import dev.elysium.robots.Gardener;
import dev.elysium.robots.Stance;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

import static dev.elysium.robots.client.Limbs.*;

class GardenerRenderer extends MachineRenderer<Gardener> {
    GardenerRenderer(EntityRendererProvider.Context context) { super(context, "gardener", 0.8f, Set.of("eye")); }

    @Override
    void place(Gardener e, State s, Vec3 origin, float partial) {
        Stance st = e.stance();
        if (st == null) return;
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), turn = -yaw * Mth.DEG_TO_RAD;
        Matrix4f hull = new Matrix4f().translation(Stance.turned(st.sideways.get(partial), st.height.get(partial), st.ahead.get(partial), yaw).toVector3f())
                .rotateY(turn).rotateX((float) st.pitch.get(partial)).rotateZ((float) st.roll.get(partial));
        for (String p : new String[] {"body", "pots", "tank"}) add(s, p, hull);
        // looks at what it is doing, and about itself between jobs
        boolean busy = e.act() != Gardener.STROLL;
        add(s, "eye", new Matrix4f(hull).translate((busy ? 0 : 2 * Mth.sin(s.ageInTicks * 0.045f)) * PX, (busy ? -1.5f : 0.5f * Mth.sin(s.ageInTicks * 0.031f)) * PX, 0));
        float sway = 0.05f * Mth.sin(s.ageInTicks * 0.07f);
        add(s, "stem", between(on(hull, -9, 8, -8), on(hull, -3, 23, -4.5), new Vec3(1, 0, 0), 1).scale(1, 1, 1));
        add(s, "stem", between(on(hull, -5, 19, -6), on(hull, -1, 34, -3), new Vec3(1, 0, 0), 1));
        add(s, "hat", new Matrix4f(hull).translate(0, 33 * PX, -3 * PX).rotateX(-0.1f + sway).rotateZ(sway));
        for (Stance.Foot f : st.feet) {
            if (f.tip == null) continue;
            int side = f.x > 0 ? 1 : -1, end = f.z > 0 ? 1 : -1;
            Vec3 hip = on(hull, 8 * side, -6, 8 * end), foot = f.was.lerp(f.tip, partial).subtract(origin), out = Stance.turned(side, 2.2, end * 0.5, yaw);
            bent(s, hip, foot.add(0, 0.12, 0), 30, 38, out, "thigh", "shin", "knee");
            add(s, "hoof", foot);
        }
        for (int i = 0; i < 2; i++) {
            if (e.hands[i] == null) continue;
            int side = i == 0 ? 1 : -1;
            Vec3 sh = on(hull, 10 * side, -3, 7), hand = e.handsWere[i].lerp(e.hands[i], partial).subtract(origin);
            if (hand.distanceTo(sh) > 2.5) hand = sh.add(hand.subtract(sh).normalize().scale(2.5));
            Vec3 out = Stance.turned(side, 0.9, 0.2, yaw);
            bent(s, sh, hand, 20, 20, out, "arm", "arm", "wrist");
            Vec3 ahead = Stance.turned(0, 0, 1, yaw);
            if (i == 0) add(s, "can", basis(hand, ahead.add(0, e.act() == Gardener.WATER ? -1.4 : e.act() == Gardener.HOSE ? 0.05 : -0.1, 0), new Vec3(0, 1, 0).add(ahead.scale(0.01))));
            else {
                float age = e.age(partial), gape = e.act() == Gardener.SNIP ? (age < Gardener.SNIP_TICKS ? 0.75f : 0.02f) : e.act() == Gardener.JAB || e.act() == Gardener.STUCK ? 0.05f : e.cross() ? 0.3f + 0.25f * Mth.sin(age * 0.9f) : 0.12f;
                for (int k = -1; k <= 1; k += 2) add(s, "blade", basis(hand, ahead.add(0, e.cross() ? 0 : -0.9, 0), new Vec3(0, 1, 0).add(ahead.scale(0.01))).rotateY(gape * k));
            }
        }
    }
}
