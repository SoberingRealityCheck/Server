package dev.elysium.robots.client;

import dev.elysium.robots.Lineman;
import dev.elysium.robots.Stance;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

import static dev.elysium.robots.client.Limbs.*;

class LinemanRenderer extends MachineRenderer<Lineman> {
    LinemanRenderer(EntityRendererProvider.Context context) { super(context, "lineman", 0.7f, Set.of("eye", "palm")); }
    @Override protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(Lineman e) { return super.getBoundingBoxForCulling(e).inflate(3); }

    @Override
    void place(Lineman e, State s, Vec3 origin, float partial) {
        float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), age = e.age(partial);
        float lie = switch (e.act()) { case Lineman.STUNNED -> 1.1f + 0.05f * Mth.sin(age * 0.8f); case Lineman.DOWN -> 0.55f; case Lineman.DROP -> 0.3f; default -> 0; };
        if (e.deathTime > 0) lie = 1.3f;
        double low = e.act() == Lineman.STUNNED ? 0.55 : e.act() == Lineman.DOWN ? 0.95 : 1.3;
        // swings from its hand like a weight
        Matrix4f body = new Matrix4f().translation(0, (float) low, 0).rotateZ((float) -e.swayX.get(partial)).rotateX((float) e.swayZ.get(partial)).rotateY(-yaw * Mth.DEG_TO_RAD).rotateX(lie);
        add(s, "body", body);
        add(s, "reel", body);
        float look = e.act() == Lineman.STUNNED ? 0.6f : e.aloft() ? 0.75f : -lie * 0.6f;
        Matrix4f head = new Matrix4f(body).translate(0, 17 * PX, 3 * PX).rotateX(look).rotateZ(0.12f * Mth.sin(s.ageInTicks * 0.06f));
        add(s, "head", head);
        add(s, "eye", head);
        Matrix4f gun = new Matrix4f().translation(e.mount(Vec3.ZERO).toVector3f()).rotateY(-e.aimYaw(partial) * Mth.DEG_TO_RAD).rotateX((e.act() == Lineman.SPIN || e.act() == Lineman.BURST ? e.aimPitch(partial) : 35) * Mth.DEG_TO_RAD).translate(0, 0, 7 * PX);
        add(s, "gun", gun);
        add(s, "barrels", new Matrix4f(gun).rotateZ(e.act() == Lineman.SPIN ? age * age * 0.06f : e.act() == Lineman.BURST ? age * 1.6f : 0));
        if (e.act() == Lineman.WIND || e.act() == Lineman.SWOOP) {      // both hands free: it hangs from the cable on its reel
            Vec3 hold = e.grip();
            if (e.act() == Lineman.SWOOP && age > Lineman.SWOOP_TICKS * 0.55f) hold = e.next();
            strung(s, "cable", on(body, 0, 6, -11), hold.subtract(origin), new Vec3(1, 0, 0), 1, 1);
            add(s, "palm", hold.subtract(origin));
        }
        int holds = e.left() ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? 1 : -1;
            Vec3 sh = on(body, 11 * side, 9, 0);
            add(s, "shoulder", sh);
            if (e.hands[i] != null) {
                Vec3 hand = e.handsWere[i].lerp(e.hands[i], partial).subtract(origin), out = Stance.turned(side, -0.6, -0.5, yaw);
                bent(s, sh, hand, 36, 40, out, "upper", "fore", "elbow");
                add(s, "hand", basis(hand, Stance.turned(0, 0, 1, yaw), hand.y > sh.y ? new Vec3(0, 1, 0) : new Vec3(0, -1, 0)));
                if (i == holds && e.act() != Lineman.WIND && e.act() != Lineman.SWOOP || !e.aloft()) add(s, "palm", hand);
            }
            Vec3 hip = on(body, 4 * side, -11, 0), foot = e.aloft() || e.act() == Lineman.LEAP || e.act() == Lineman.DROP
                    ? hip.add(Stance.turned(0.15 * side, -1.25, 0.15 * Mth.sin(s.ageInTicks * 0.1f + i * 2.4f) - 0.2, yaw).subtract(e.swayX.get(partial) * 0.6, 0, e.swayZ.get(partial) * 0.6))
                    : hip.add(Stance.turned(0.5 * side, 0, lie > 1 ? -1.1 : 0.5, yaw)).multiply(1, 0, 1).add(0, 0.1, 0);
            bent(s, hip, foot, 12, 12, Stance.turned(0.4 * side, 0, 1, yaw), "leg", "leg", null);
            add(s, "boot", new Matrix4f().translation(foot.toVector3f()).rotateY(-yaw * Mth.DEG_TO_RAD));
        }
    }
}
