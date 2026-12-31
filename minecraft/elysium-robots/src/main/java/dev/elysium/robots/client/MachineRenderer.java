package dev.elysium.robots.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.robots.Cable;
import dev.elysium.robots.ElysiumRobots;
import dev.elysium.robots.Seeded;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Draws a machine as a list of parts, each with the place its joint is in this frame. A subclass works those places out
 * from the animal's own legs and springs; nothing is keyframed.
 */
abstract class MachineRenderer<T extends LivingEntity & Seeded> extends EntityRenderer<T, MachineRenderer.State> {
    private static final int WEARS = 6, BRIGHT = 0xF000F0;

    /** A part, where it is, and the color its lit parts are multiplied by. */
    record Placed(String part, Matrix4f at, int shine) {}

    static class State extends EntityRenderState {
        final List<Placed> parts = new ArrayList<>();
        final List<Vec3[]> cables = new ArrayList<>();
        int wear;
        boolean hurt;
        /** How bright the lit parts are, 0 to 1. */
        float glow;
        Vec3 beamFrom, beamTo;
        float beamWidth;
        /** A lamp that glares at whoever looks into it: where, how wide its star is, and whether it burns white. */
        Vec3 glare;
        float glareWide;
        boolean glareHot;
        Field field;
    }

    private final Shape shape;
    private final Set<String> lit;
    private final RenderType[] skins = new RenderType[WEARS];
    private final RenderType shine;

    MachineRenderer(EntityRendererProvider.Context context, String name, float shadow, Set<String> lit) {
        super(context);
        shape = Shape.load(name);
        this.lit = lit;
        shadowRadius = shadow;
        for (int i = 0; i < WEARS; i++) skins[i] = RenderTypes.entityCutout(ElysiumRobots.id("textures/entity/" + name + "_" + i + ".png"));
        shine = RenderTypes.eyes(ElysiumRobots.id("textures/entity/" + name + "_glow.png"));
    }

    @Override public State createRenderState() { return new State(); }
    @Override protected AABB getBoundingBoxForCulling(T e) { return super.getBoundingBoxForCulling(e).inflate(2.5); }

    /** Fill in the parts, in blocks from the entity's feet and not turned. */
    abstract void place(T e, State s, Vec3 origin, float partial);

    @Override
    public void extractRenderState(T e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.parts.clear();
        s.cables.clear();
        s.beamFrom = null;
        s.glare = null;
        s.wear = Math.floorMod(e.look(), WEARS);
        s.hurt = e.hurtTime > 0;
        // the eye goes out as it falls
        s.glow = e.deathTime > 0 ? (e.deathTime % 5 < 2 ? 0.5f : 0) : 1;
        place(e, s, e.getPosition(partial), partial);
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        super.submit(s, pose, out, camera);
        int light = s.lightCoords, overlay = OverlayTexture.pack(0, s.hurt);
        out.submitCustomGeometry(pose, skins[s.wear], (at, to) -> {
            for (Placed p : s.parts) shape.draw(p.part, p.at, at, to, -1, light, overlay);
            for (Vec3[] c : s.cables) cable(c, at, to, light, overlay);
        });
        if (s.glow > 0) {
            int g = (int) (255 * s.glow), color = 0xFF000000 | g << 16 | g << 8 | g;
            out.submitCustomGeometry(pose, shine, (at, to) -> {
                for (Placed p : s.parts) if (lit.contains(p.part)) shape.draw(p.part, p.at, at, to, p.shine == -1 ? color : p.shine, BRIGHT, OverlayTexture.NO_OVERLAY);
            });
        }
        if (s.beamFrom != null && !Beam.shadows()) {
            Beam.tracer(pose, out, s.beamFrom, s.beamTo, s.beamWidth);
        }
        if (s.glare != null && !Beam.shadows()) Beam.glare(pose, out, s.glare, camera.pos.subtract(s.x, s.y, s.z), s.glareWide, s.glareHot);
    }

    static void add(State s, String part, Matrix4f at) { add(s, part, at, -1); }
    static void add(State s, String part, Matrix4f at, int shine) { s.parts.add(new Placed(part, at, shine)); }
    static void add(State s, String part, Vec3 at) { add(s, part, new Matrix4f().translation((float) at.x, (float) at.y, (float) at.z)); }

    /** A joint at one spot with its length pointing at another; the part is drawn as long as `length` of it says, stretched to fit. */
    static Matrix4f between(Vec3 a, Vec3 b, Vec3 up, float length) {
        Vector3f z = b.subtract(a).toVector3f();
        float long_ = z.length();
        z.normalize();
        Vector3f x = up.toVector3f().cross(z);
        if (x.lengthSquared() < 1e-5) x.set(1, 0, 0).cross(z);
        x.normalize();
        Vector3f y = new Vector3f(z).cross(x);
        float k = long_ / length;
        return new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, z.x * k, z.y * k, z.z * k, 0, (float) a.x, (float) a.y, (float) a.z, 1);
    }

    /** Where a two-boned limb bends, out toward `out`. */
    static Vec3 knee(Vec3 a, Vec3 b, double la, double lb, Vec3 out) {
        Vec3 d = b.subtract(a);
        double n = d.length(), m = Math.clamp(n, Math.abs(la - lb) + 0.01, (la + lb) * 0.999);
        Vec3 u = d.normalize();
        double k = (la * la - lb * lb + m * m) / (2 * m);
        Vec3 side = out.subtract(u.scale(out.dot(u))).normalize();
        return a.add(u.scale(k)).add(side.scale(Math.sqrt(Math.max(la * la - k * k, 0))));
    }

    static void cables(State s, Cable[] cables, Vec3 origin, float partial) {
        if (cables != null) for (Cable c : cables) {
            if (c.at[0] == null) continue;
            Vec3[] now = new Vec3[c.at.length];
            for (int i = 0; i < now.length; i++) now[i] = c.was[i].lerp(c.at[i], partial).subtract(origin);
            s.cables.add(now);
        }
    }

    private static void cable(Vec3[] c, PoseStack.Pose at, VertexConsumer to, int light, int overlay) {
        for (int i = 1; i < c.length; i++) {
            Vec3 way = c[i].subtract(c[i - 1]).normalize(), x = way.cross(new Vec3(0.2, 0.1, 1)).normalize().scale(0.035), y = way.cross(x);
            Vec3[] ring = {x, y, x.scale(-1), y.scale(-1)};
            for (int k = 0; k < 4; k++) {
                Vec3 a = ring[k], b = ring[(k + 1) % 4], n = a.add(b).normalize();
                for (Vec3 p : new Vec3[] {c[i - 1].add(a), c[i - 1].add(b), c[i].add(b), c[i].add(a)}) {
                    // any opaque texel, tinted nearly black
                    to.addVertex(at, (float) p.x, (float) p.y, (float) p.z).setColor(48, 46, 46, 255).setUv(0.04f, 0.2f).setOverlay(overlay).setLight(light)
                            .setNormal(at, (float) n.x, (float) n.y, (float) n.z);
                }
            }
        }
    }
}
