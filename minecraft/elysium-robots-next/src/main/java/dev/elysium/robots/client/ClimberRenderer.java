package dev.elysium.robots.client;

import dev.elysium.robots.Climber;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

import static dev.elysium.robots.client.Limbs.*;

class ClimberRenderer extends MachineRenderer<Climber> {
    ClimberRenderer(EntityRendererProvider.Context context) { super(context, "climber", 0.5f, Set.of("eyes", "core")); }

    @Override
    void place(Climber e, State s, Vec3 origin, float partial) {
        Vec3 out = e.clings() ? origin.subtract(e.mast()).multiply(1, 0, 1).normalize() : new Vec3(0, 1, 0);
        float age = e.age(partial), shiver = e.act() == Climber.CLENCH ? 0.05f * Mth.sin(age * 3.1f) * age / Climber.CLENCH_TICKS : 0;
        double sag = e.act() == Climber.SPENT ? 0.12 : 0;
        // hangs head down, back to the open; turns head up again once it is off the mast
        Vec3 down = new Vec3(0, -1, 0).add(out.scale(-0.12 + sag));
        Matrix4f body = basis(new Vec3(0, 0.8, 0).subtract(out.scale(0.12 + sag)), e.clings() ? down : new Vec3(0, 0, 1), out).rotateZ(shiver);
        add(s, "body", body);
        add(s, "eyes", body);
        // the pack rides up off its core while it charges, and stands open when it is spent
        float open = switch (e.act()) { case Climber.CLENCH -> 4 * age / Climber.CLENCH_TICKS; case Climber.SLIDE -> 4; case Climber.LOAD -> 3 * Math.min(1, age / 8); case Climber.DROP -> 3; case Climber.SPENT -> 7; default -> 0; };
        add(s, "pack", new Matrix4f(body).translate(0, open * PX, 0));
        if (e.act() != Climber.SPENT || age % 14 < 9) add(s, "core", e.act() == Climber.CLENCH ? new Matrix4f(body).translate(0, open * PX * 0.5f, 0).scale(1 + 0.05f * open) : body);
        // the gun swings on its own mount under the pack; its barrels turn before they fire
        Matrix4f gun = new Matrix4f().translation(e.mount(Vec3.ZERO, out).toVector3f()).rotateY(-e.aimYaw(partial) * Mth.DEG_TO_RAD).rotateX(e.aimPitch(partial) * Mth.DEG_TO_RAD);
        add(s, "gun", gun);
        add(s, "barrels", new Matrix4f(gun).rotateZ(e.act() == Climber.SPIN ? age * age * 0.05f : e.act() == Climber.BURST ? age * 1.6f : 0));
        RandomSource r = RandomSource.create(e.look());
        for (int i = 0, n = 2 + r.nextInt(3); i < n; i++) {
            float w = (r.nextFloat() - 0.5f) * 1.2f, sway = 0.12f * Mth.sin(s.ageInTicks * (0.1f + 0.03f * i) + i * 2);
            add(s, "whip", new Matrix4f(body).translate(w * 8 * PX, 14 * PX, -5 * PX).rotateY(w + sway).rotateX(-2.2f + sway));
        }
        if (e.grips != null) for (Climber.Grip g : e.grips) {
            if (g.at == null) continue;
            int side = e.grips[0] == g || e.grips[2] == g || e.grips[4] == g ? 1 : -1;
            int row = java.util.Arrays.asList(e.grips).indexOf(g) / 2;
            Vec3 tip = g.was.lerp(g.at, partial).subtract(origin);
            if (e.grips[4] == g && (e.act() == Climber.RAISE || e.act() == Climber.SWIPE)) {      // one claw off the iron: drawn back, then across
                Vec3 across = new Vec3(-out.z, 0, out.x);
                double t = e.act() == Climber.RAISE ? -Math.min(1, age / 7) : -1 + 2 * Math.min(1, age / 5);
                tip = tip.lerp(out.scale(1.5).add(across.scale(1.6 * t)).add(0, 0.3 - 0.4 * (1 - Math.abs(t)), 0), e.act() == Climber.RAISE ? Math.min(1, age / 7) : 1);
            }
            Vec3 hip = on(body, 7 * side, -2, (row - 1) * -9);
            // whichever side of the body is nearer that grip
            Vec3 other = on(body, -7 * side, -2, (row - 1) * -9);
            if (other.distanceTo(tip) < hip.distanceTo(tip)) hip = other;
            Vec3 bend = hip.subtract(0, hip.y, 0).add(0, 0.25 * (1 - row), 0).add(out);
            bent(s, hip, tip, 13, 17, bend, "thigh", "shin", "knee");
            add(s, "claw", basis(tip, tip.subtract(hip), out));
        }
    }
}
