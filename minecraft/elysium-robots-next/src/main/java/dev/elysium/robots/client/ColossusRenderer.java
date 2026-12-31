package dev.elysium.robots.client;

import dev.elysium.robots.Colossus;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Set;

import static dev.elysium.robots.client.Limbs.*;

class ColossusRenderer extends MachineRenderer<Colossus> {
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int POSTS = 56;

    ColossusRenderer(EntityRendererProvider.Context context) { super(context, "colossus", 0, Set.of("window", "lens", "dish", "desk")); }
    @Override protected AABB getBoundingBoxForCulling(Colossus e) { return new AABB(e.position(), e.position()).inflate(48, 0, 48).expandTowards(0, 100, 0); }

    /** The big pieces, modelled at half their size. */
    private static void big(State s, String part, Matrix4f at) { add(s, part, at.scale(2)); }
    private static Matrix4f at(Vec3 p) { return new Matrix4f().translation(p.toVector3f()); }

    @Override
    void place(Colossus e, State s, Vec3 origin, float partial) {
        if (e.feet[0].at == null) return;
        s.lightCoords = 0xF00000;                                                    // open sky: its feet may stand in a cellar
        RandomSource r = RandomSource.create(e.look());
        float t = s.ageInTicks, shake = e.act() == Colossus.SHAKE ? 0.25f * Mth.sin(t * 2.4f) : e.act() == Colossus.WARNING ? 0.04f * Mth.sin(t * 3) : 0;
        Vec3 top = new Vec3(shake, Colossus.DECK - 0.06, 0);
        big(s, "deck", at(top));
        big(s, "belly", at(top));
        for (int i = 0; i < 24; i++) {
            float a = i * Mth.TWO_PI / 24;
            big(s, "fin", at(top).rotateY(a).translate(0, 0, 20.5f));
            big(s, "window", at(top).rotateY(a + 0.1f).translate(0, -3.1f, 19.05f));
            if (i % 2 == 0) big(s, "window", at(top).rotateY(a).translate(0, -6.4f, 13.05f));
        }
        for (int i = 0; i < 9; i++) {
            float a = r.nextFloat() * Mth.TWO_PI, far = 6 + r.nextFloat() * 10;
            big(s, "hang", at(top).rotateY(a).translate(0, -4.5f, far).rotateX(0.05f * Mth.sin(t * 0.05f + i)).rotateZ(0.05f * Mth.sin(t * 0.043f + i * 2)));
        }
        // the plating underfoot, as fine as the ground's
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (Math.hypot(Math.abs(x) + 0.5, Math.abs(z) + 0.5) * 4 < 21.8) add(s, "tile", at(top.add(x * 4, 0.02, z * 4)).rotateY(r.nextInt(4) * Mth.HALF_PI));
        for (int i = 0; i < POSTS; i++) {
            double a = i * Math.PI * 2 / POSTS, b = (i + 1) * Math.PI * 2 / POSTS, w = 21.6;
            Vec3 p = top.add(Math.cos(a) * w, 0, Math.sin(a) * w), q = top.add(Math.cos(b) * w, 0, Math.sin(b) * w);
            add(s, "rail", p);
            if (r.nextInt(9) > 0) for (double y : new double[] {0.6, 1.1}) add(s, "bar", between(p.add(0, y, 0), q.add(0, y, 0), UP, 3));
        }
        // what stands on deck
        big(s, "dome", at(top.add(8, 1, 9)));
        big(s, "lens", at(top.add(8, 1.4, 9)).rotateY(0.6f * Mth.sin(t * 0.011f) + 0.6f));
        Vec3 mast = top.add(-11, 0, -9);
        for (int i = 0; i < 3; i++) big(s, "mast", at(mast.add(0, i * 8, 0)));
        boolean survey = e.act() == Colossus.SURVEY;
        float turn = survey ? e.age(partial) * 0.07f : 0.5f * Mth.sin(t * 0.006f);
        big(s, "dish", at(mast.add(0, 26, 0)).rotateY(turn).rotateX(survey ? 0.15f : -0.35f).translate(0, 0, 1.2f));
        add(s, "desk", at(top.add(-7, 0, -4)).rotateY(0.9f));
        for (int i = 0, n = 5 + r.nextInt(4); i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, far = 9 + r.nextDouble() * 9;
            Vec3 p = new Vec3(Math.cos(a) * far, 0, Math.sin(a) * far);
            if (p.distanceTo(new Vec3(8, 0, 9)) < 6 || p.distanceTo(new Vec3(-11, 0, -9)) < 4.5 || p.distanceTo(new Vec3(-7, 0, -4)) < 4) continue;
            add(s, i % 3 == 2 ? "bush" : "tree", at(top.add(p)).rotateY(r.nextFloat() * 6).scale(0.8f + r.nextFloat() * 0.6f));
        }
        for (Colossus.Foot f : e.feet) {
            Vec3 hip = top.add(f.hipX, -Colossus.DOWN, f.hipZ), foot = Colossus.at(f, partial).subtract(origin), ankle = foot.add(0, Colossus.ANKLE, 0);
            Vec3 out = new Vec3(f.x, Math.abs(f.x) * 1.1, f.z * 0.6), knee = knee(hip, ankle, Colossus.THIGH, Colossus.SHIN, out);
            float face = (float) Math.atan2(f.x, f.z);
            strung(s, "thigh", hip, knee, out, 8, 2);
            strung(s, "shin", knee, ankle, out, 8, 2);
            big(s, "hip", at(hip).rotateY(face));
            big(s, "knee", at(knee).rotateY(face));
            big(s, "ankle", at(ankle));
            big(s, "foot", at(foot).rotateY(face));
        }
        Vec3 lift = new Vec3(0, Mth.lerp(partial, e.hoistWas, e.hoist), 0);
        add(s, "lift", lift.subtract(0, 0.09, 0));
        if (e.hoist < Colossus.DECK - 1) for (int i = 0; i < 3; i++) {
            double a = i * 2.09;
            Vec3 o = new Vec3(Math.cos(a) * 0.75, 0, Math.sin(a) * 0.75);
            strung(s, "rope", lift.add(o), top.add(o).subtract(0, 2, 0), new Vec3(1, 0, 0), 4, 1);
        }
    }
}
