package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.robots.Body;
import dev.elysium.robots.Walker;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

/** The walker, where the server's physics says its hull, knees and ankles are. Its lamps, lids and barrels say what it is about to do. */
class WalkerRenderer extends MachineRenderer<Walker> {
    private static final float PX = 1 / 16f;
    private static final int PLATES = 10;

    WalkerRenderer(EntityRendererProvider.Context context) { super(context, "walker", 1.5f, Set.of("eye", "core", "emitter")); }

    @Override
    void place(Walker e, State s, Vec3 origin, float partial) {
        s.field = null;
        Body b = e.body(partial);
        if (b == null) return;
        Vec3 middle = b.at().subtract(origin);
        Matrix4f hull = new Matrix4f().translation(middle.toVector3f()).rotate(b.turn());
        RandomSource r = RandomSource.create(e.look() ^ 0x5EED);
        float age = e.age(partial), shield = e.shield();
        boolean dead = e.deathTime > 0;
        add(s, "body", hull);
        add(s, "fins", hull);
        add(s, "brow", hull);
        for (int i = 0; i < PLATES; i++) if (r.nextFloat() < 0.62f) add(s, "plate_" + i, hull);
        for (String extra : new String[] {"mast", "crate", "pipe", "tuft"}) if (r.nextBoolean()) add(s, extra, hull);

        // the radiator smoulders all the time, blazes when it is laid open, and dies with it
        float heat = dead ? s.glow * 0.5f : e.bared() ? 0.85f + 0.15f * Mth.sin(age * 0.9f) : e.act() == Walker.FIGHT ? 0.55f + 0.08f * Mth.sin(s.ageInTicks * 0.08f) : 0.75f;
        add(s, "core", hull, grey(heat));
        // the emitters are as bright as what is left of the shield, and stutter when it is nearly gone
        float power = shield <= 0 ? 0 : 0.35f + 0.65f * shield;
        if (shield > 0 && shield < 0.35f && Mth.sin(s.ageInTicks * 1.7f) > 0.2f) power *= 0.3f;
        add(s, "emitter", hull, grey(power * (dead ? 0 : 1)));

        float lids = switch (e.act()) {
            case Walker.SPENT, Walker.LANDED, Walker.DOWN -> Math.min(1, age / 5) * 1.75f + 0.04f * Mth.sin(age * 1.3f);
            case Walker.PAW, Walker.CHARGE -> 0.45f + 0.12f * Mth.sin(age * 2.4f);
            default -> 0.3f + 0.05f * Mth.sin(s.ageInTicks * 0.07f);
        };
        if (dead) lids = 1.2f;
        add(s, "lid_a", new Matrix4f(hull).translate(0, 10 * PX, -29 * PX).rotateX(lids));
        add(s, "lid_b", new Matrix4f(hull).translate(0, -8 * PX, -29 * PX).rotateX(-lids * 0.8f));

        // which way the hull faces and how it leans, as the gun has to make up for both
        org.joml.Vector3f nose = hull.transformDirection(new org.joml.Vector3f(0, 0, 1));
        float yaw = (float) Mth.atan2(-nose.x, nose.z) * Mth.RAD_TO_DEG, lean = (float) Math.asin(Mth.clamp(-nose.y, -1, 1));
        float gunYaw = Mth.clamp(Mth.wrapDegrees(e.aimYaw(partial) - yaw), -60, 60) * Mth.DEG_TO_RAD, gunPitch = e.aimPitch(partial) * Mth.DEG_TO_RAD - lean;
        float spin = switch (e.act()) {
            case Walker.SPIN -> age * age * 0.045f;
            case Walker.BURST -> Walker.SPIN_TICKS * Walker.SPIN_TICKS * 0.045f + age * 1.6f;
            default -> 0;
        };
        float kick = e.act() == Walker.BURST ? 0.06f * (1 - (age % 2) / 2) : 0;
        if (dead) gunPitch += 0.5f;
        Matrix4f gun = new Matrix4f(hull).translate(0, -17 * PX, 17 * PX).rotateY(-gunYaw).rotateX(gunPitch).translate(0, 0, -kick);
        add(s, "gun", gun);
        add(s, "barrels", new Matrix4f(gun).rotateZ(spin));
        float raise = e.act() == Walker.LOAD ? Math.min(1, age / 10) : e.act() == Walker.LOB ? Math.min(1, (Walker.LOB_TICKS - age) / 10) : 0;
        add(s, "tubes", new Matrix4f(hull).translate(0, (11 + 7 * raise) * PX, -10 * PX).rotateX(-1.05f * Math.max(0, raise)));

        // the eye blinks quicker the nearer a blow is; steady when it is only watching
        boolean winding = switch (e.act()) { case Walker.SPIN, Walker.LOAD, Walker.REAR, Walker.PAW, Walker.RAISE, Walker.COIL, Walker.CROUCH, Walker.BUCK -> true; default -> false; };
        float look = winding ? Mth.sin(age * (0.8f + age * 0.05f)) > 0 ? 1 : 0.15f : e.bared() ? 0.25f : 0.8f;
        add(s, "eye", new Matrix4f(hull).translate(Mth.clamp(-gunYaw, -1, 1) * 5 * PX, PX, 30 * PX), grey(look * s.glow));

        Vec3[] j = b.joints();
        int legs = j.length / 2;
        for (int i = 0; i < legs; i++) {
            int side = i % 2 == 0 ? 1 : -1, row = i / 2;
            float along = legs == 6 ? 1 - row : row == 0 ? 1 : -1;
            Vec3 hip = b.on(1.05 * side, -0.25, 1.1 * along).subtract(origin), knee = j[i * 2].add(middle), ankle = j[i * 2 + 1].add(middle);
            Vec3 out = new Vec3(hull.transformDirection(new org.joml.Vector3f(side, 2.1f, along * 0.3f)));
            add(s, "hip", hip);
            add(s, r.nextInt(3) == 0 ? "thigh_bare" : "thigh", between(hip, knee, out, 31 * PX));
            add(s, "knee", knee);
            add(s, "shin", between(knee, ankle, out, 36 * PX));
            add(s, "foot", new Matrix4f().translation(ankle.add(0, -0.08, 0).toVector3f()).rotateY(-yaw * Mth.DEG_TO_RAD - side * 0.5f));
        }
        cables(s, e.cables(), origin, partial);
        if (shield > 0) s.field = new Field(new Matrix4f(hull), shield, e.flash(partial), e.flashAt(), s.ageInTicks, e.look());
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        super.submit(s, pose, out, camera);
        if (s.field != null && !Beam.shadows()) s.field.draw(pose, out);
    }

    static int grey(float g) {
        int v = (int) (255 * Mth.clamp(g, 0, 1));
        return 0xFF000000 | v << 16 | v << 8 | v;
    }
}
