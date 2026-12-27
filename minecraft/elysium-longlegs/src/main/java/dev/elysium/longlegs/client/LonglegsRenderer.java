package dev.elysium.longlegs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.longlegs.ElysiumLonglegs;
import dev.elysium.longlegs.Legs;
import dev.elysium.longlegs.Longlegs;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * All of it is drawn from scratch each frame: a knot of lumps, a tapering tube to each leg's hold bent at a high
 * knee, and a pale feeler that draws back and lashes out. The only light on it is in its pores and the tips.
 */
public class LonglegsRenderer extends EntityRenderer<Longlegs, LonglegsRenderer.State> {
    private record Limb(Vec3 tip, Vec3 bow, float thick, float beat) {}

    public static class State extends EntityRenderState {
        int seed, hurt;
        final List<Limb> limbs = new ArrayList<>();
        Vec3 feeler;
        float time;
    }

    private static final RenderType HIDE = RenderTypes.entitySolid(ElysiumLonglegs.id("textures/entity/hide.png"));
    private static final RenderType GLOW = RenderTypes.entitySolid(ElysiumLonglegs.id("textures/entity/glow.png"));
    private static final int LIT = 0xF000F0, SEGMENTS = 12;

    public LonglegsRenderer(EntityRendererProvider.Context context) {
        super(context);
        shadowRadius = 0;
    }

    @Override public State createRenderState() { return new State(); }

    /** The legs reach far past the body: they must not vanish when it is out of sight. */
    @Override
    protected AABB getBoundingBoxForCulling(Longlegs e) { return super.getBoundingBoxForCulling(e).inflate(9); }

    @Override
    public void extractRenderState(Longlegs e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.seed = e.look();
        s.time = e.tickCount + partial;
        s.hurt = e.hurtTime > 0 ? 1 : 0;
        Vec3 origin = e.getPosition(partial);
        Vec3 middle = new Vec3(0, 0.45, 0);
        s.limbs.clear();
        Legs legs = e.legs();
        if (legs != null) for (Legs.Leg leg : legs.legs) {
            if (leg.tip == null) continue;
            Vec3 tip = leg.was.lerp(leg.tip, partial).subtract(origin);
            // The knee stands off from the hold, high over the body like a harvestman's.
            Vec3 out = tip.subtract(middle).normalize();
            Vec3 bow = new Vec3(out.x * 0.3, 1 - out.y * out.y * 0.6, out.z * 0.3).scale(leg.length * 0.36);
            s.limbs.add(new Limb(tip, bow, leg.thick, leg.beat));
        }
        s.feeler = null;
        Entity held = e.heldId() == -1 ? null : e.level().getEntity(e.heldId());
        if (held != null) {
            s.feeler = held.getPosition(partial).add(0, held.getBbHeight() * 0.55, 0).subtract(origin);
        } else if (e.lashing()) {
            // Draw back slowly, away from the spot, then strike.
            Vec3 to = e.lashAt().subtract(origin);
            float t = Math.min(1, e.lashAge(partial) / Longlegs.WINDUP);
            Vec3 back = middle.subtract(to.subtract(middle).normalize().scale(1.8)).add(0, 1.6, 0);
            s.feeler = t < 0.75f ? middle.lerp(back, t / 0.75f) : back.lerp(to, (t - 0.75f) * 4);
        }
    }

    @Override
    public boolean shouldRender(Longlegs e, Frustum frustum, double x, double y, double z) { return super.shouldRender(e, frustum, x, y, z); }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        int light = s.lightCoords;
        out.submitCustomGeometry(pose, HIDE, (at, to) -> draw(at, to, s, light));
        out.submitCustomGeometry(pose, GLOW, (at, to) -> glow(at, to, s));
    }

    private static Vec3 body(State s) { return new Vec3(0, 0.45 + Math.sin(s.time * 0.09) * 0.06, 0); }

    private static void draw(PoseStack.Pose at, VertexConsumer to, State s, int light) {
        Vec3 middle = body(s);
        RandomSource r = RandomSource.create(s.seed);
        float swell = 1 + 0.05f * (float) Math.sin(s.time * 0.16) + 0.08f * s.hurt;
        cube(at, to, middle, 0.42f * swell, 0.6f, light);
        for (int i = 0; i < 11; i++) {
            Vec3 off = new Vec3(r.nextFloat() - 0.5, r.nextFloat() - 0.5, r.nextFloat() - 0.5).normalize().scale(0.36);
            double beat = Math.sin(s.time * 0.13 + i * 1.7) * 0.03;
            cube(at, to, middle.add(off.scale(1 + beat)), (0.13f + r.nextFloat() * 0.14f) * swell, r.nextFloat() * 6, light);
        }
        for (Limb limb : s.limbs) tube(at, to, middle, limb, s.time, limb.thick, 0.035f, light);
        if (s.feeler != null) tube(at, to, middle, new Limb(s.feeler, new Vec3(0, 0.5, 0), 0, 1), s.time * 4, 0.19f, 0.09f, light);
    }

    private static void glow(PoseStack.Pose at, VertexConsumer to, State s) {
        Vec3 middle = body(s);
        RandomSource r = RandomSource.create(s.seed + 1);
        for (int i = 0; i < 9; i++) {
            Vec3 off = new Vec3(r.nextFloat() - 0.5, r.nextFloat() - 0.5, r.nextFloat() - 0.5).normalize().scale(0.52);
            // Pores wink open and shut.
            float open = (float) Math.max(0, Math.sin(s.time * (0.03 + r.nextFloat() * 0.05) + r.nextFloat() * 6));
            if (open > 0.1) cube(at, to, middle.add(off), 0.045f * open, i, LIT);
        }
        for (Limb limb : s.limbs) cube(at, to, limb.tip, 0.07f, limb.beat, LIT);
        if (s.feeler != null) cube(at, to, s.feeler, 0.17f, s.time * 0.4f, LIT);
    }

    private static Vec3 curve(Vec3 a, Vec3 knee, Vec3 b, double t) { return a.lerp(knee, t).lerp(knee.lerp(b, t), t); }

    private static void tube(PoseStack.Pose at, VertexConsumer to, Vec3 from, Limb limb, float time, float thick, float thin, int light) {
        Vec3 knee = from.lerp(limb.tip, 0.45).add(limb.bow.scale(1.6));
        Vec3[] ring = null;
        for (int i = 0; i <= SEGMENTS; i++) {
            double t = i / (double) SEGMENTS, squirm = Math.sin(t * Math.PI) * 0.16;
            Vec3 p = curve(from, knee, limb.tip, t).add(Math.sin(time * 0.12 + limb.beat + t * 9) * squirm,
                    Math.sin(time * 0.09 + t * 7) * squirm * 0.5, Math.cos(time * 0.11 + limb.beat + t * 8) * squirm);
            Vec3 along = curve(from, knee, limb.tip, Math.min(1, t + 0.04)).subtract(curve(from, knee, limb.tip, Math.max(0, t - 0.04))).normalize();
            Vec3 side = along.cross(Math.abs(along.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
            Vec3 up = side.cross(along);
            // Thick at the root, knotted along its length.
            double w = (thick + (thin - thick) * t) * (i % 3 == 1 ? 1.3 : 1);
            Vec3[] next = {p.add(side.scale(w)), p.add(up.scale(w)), p.subtract(side.scale(w)), p.subtract(up.scale(w))};
            if (ring != null) for (int k = 0; k < 4; k++) quad(at, to, ring[k], ring[(k + 1) % 4], next[(k + 1) % 4], next[k], light);
            ring = next;
        }
    }

    private static void cube(PoseStack.Pose at, VertexConsumer to, Vec3 c, float half, float turn, int light) {
        double cos = Math.cos(turn), sin = Math.sin(turn);
        Vec3 x = new Vec3(cos, 0, sin).scale(half), y = new Vec3(-sin * sin, cos, sin * cos).scale(half), z = x.cross(y).normalize().scale(half);
        face(at, to, c.add(x), y, z, light);
        face(at, to, c.subtract(x), z, y, light);
        face(at, to, c.add(y), z, x, light);
        face(at, to, c.subtract(y), x, z, light);
        face(at, to, c.add(z), x, y, light);
        face(at, to, c.subtract(z), y, x, light);
    }

    private static void face(PoseStack.Pose at, VertexConsumer to, Vec3 c, Vec3 u, Vec3 v, int light) {
        quad(at, to, c.subtract(u).subtract(v), c.add(u).subtract(v), c.add(u).add(v), c.subtract(u).add(v), light);
    }

    private static void quad(PoseStack.Pose at, VertexConsumer to, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int light) {
        Vec3 n = b.subtract(a).cross(d.subtract(a)).normalize();
        vertex(at, to, a, 0, 0, n, light);
        vertex(at, to, b, 1, 0, n, light);
        vertex(at, to, c, 1, 1, n, light);
        vertex(at, to, d, 0, 1, n, light);
    }

    private static void vertex(PoseStack.Pose at, VertexConsumer to, Vec3 p, float u, float v, Vec3 n, int light) {
        to.addVertex(at, (float) p.x, (float) p.y, (float) p.z).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(at, (float) n.x, (float) n.y, (float) n.z);
    }
}
