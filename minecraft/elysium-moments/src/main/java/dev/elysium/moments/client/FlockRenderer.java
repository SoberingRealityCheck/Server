package dev.elysium.moments.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.elysium.moments.CraneFlock;
import dev.elysium.moments.ElysiumMoments;
import dev.elysium.moments.Flight;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws every bird of a flock where {@link Flight} says it is. Near ones are the full model; past that a bird is a few
 * flat shapes, which at that size look the same and cost a tenth.
 */
class FlockRenderer extends EntityRenderer<CraneFlock, FlockRenderer.State> {
    private static final RenderType NEAR = RenderTypes.entityCutout(CraneRenderer.PLUMAGE), FAR = RenderTypes.entityCutout(ElysiumMoments.id("textures/entity/crane_far.png"));
    private static final double FULL = 44, SIGHT = 520;
    private static final int GREY = 0, DARK = 1, RUST = 2, RED = 3, LEG = 4, PALE = 5;

    /** What does not change about one bird. */
    private static final class Bird {
        Vec3 stands;                       // from the middle of the roost
        double lands, leaves;
        float turn, size, bearing, asleep, phase, pace;
        final CraneModel.State state = new CraneModel.State();
    }

    private static final class Cast {
        Flight flight;
        Bird[] birds;
        int tries;
        long next;
    }

    static class State extends EntityRenderState {
        final List<Seen> birds = new ArrayList<>();
    }

    private record Seen(Vec3 at, float yaw, float pitch, float roll, float size, float beat, float power, float dangle, boolean air, CraneModel.State near) {}

    private final CraneModel model = new CraneModel();

    FlockRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRender(CraneFlock e, Frustum frustum, double x, double y, double z) { return e.shouldRender(x, y, z); }
    @Override protected boolean affectedByCulling(CraneFlock e) { return false; }

    @Override
    public void extractRenderState(CraneFlock e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.birds.clear();
        Cast cast = cast(e);
        if (cast == null) return;
        Vec3 roost = e.roost(), origin = new Vec3(s.x, s.y, s.z), eye = entityRenderDispatcher.camera.position();
        double here = e.here(partial), gone = e.gone(partial);
        for (int i = 0; i < cast.birds.length; i++) {
            Bird b = cast.birds[i];
            if (b.stands == null) continue;
            double before = b.lands - here, after = gone < 0 ? -1 : gone - b.leaves;
            if (before > 42) continue;                                                      // not in sight yet
            boolean air = before > 0 || after > 0;
            Vec3 at = position(cast.flight, i, b, before, after);
            double far = roost.add(at).distanceTo(eye);
            if (far > SIGHT) continue;
            float yaw = b.turn, pitch = 0, roll = 0, beat = 0, power = 1, dangle = 0;
            if (air) {
                Vec3 on = position(cast.flight, i, b, before > 0 ? before - 0.15 : before, after > 0 ? after + 0.15 : after).subtract(at);
                Vec3 later = position(cast.flight, i, b, before > 0 ? before - 0.6 : before, after > 0 ? after + 0.6 : after).subtract(at);
                yaw = heading(on, yaw);
                roll = Mth.clamp(Mth.wrapDegrees(heading(later, yaw) - yaw) * 1.6f, -38, 38);
                pitch = (float) Math.toDegrees(Mth.clamp(Math.atan2(on.y, on.horizontalDistance()), -0.5, 0.7)) * 0.8f;
                double t = after > 0 ? after : here;
                beat = (float) (t * b.pace * (after > 0 && after < 3 ? 1.35 : 1)) + b.phase;
                // Level flight has short glides in it; coming down is nearly all glide until the last moment.
                power = after > 0 ? (after < 3 ? 1.2f : 0.62f + 0.38f * Mth.clamp((float) Math.sin(t * 0.7 + b.phase * 3) * 2 + 1.2f, 0.1f, 1)) : before < 2.2 ? 1.1f : 0.16f;
                dangle = before > 0 ? Mth.clamp((float) (6 - before) / 5, 0, 1) : Mth.clamp(1 - (float) after / 1.6f, 0, 1);
                if (after > 0 && after < 1.4) yaw = b.turn + Mth.wrapDegrees(yaw - b.turn) * (float) (after / 1.4);
            }
            CraneModel.State near = null;
            if (far < FULL) {
                near = b.state;
                near.lightCoords = s.lightCoords;
                near.ageInTicks = s.ageInTicks;
                near.air = air ? Mth.clamp((float) Math.max(before, after) * 4, 0.4f, 1) : 0;
                near.beat = beat;
                near.power = power;
                near.dangle = dangle;
                near.bearing = b.bearing;
                double wake = gone >= 0 ? 1 : 0;
                near.asleep = air ? 0 : b.asleep * (float) (1 - wake);
                double stir = Math.sin(s.ageInTicks * 0.012 + b.phase * 5);
                near.peck = !air && b.asleep == 0 && stir > 0.93 ? (float) ((stir - 0.93) / 0.07) : 0;
                near.yRot = air ? 0 : (float) Math.sin(s.ageInTicks * 0.021 + b.phase * 9) * 40;
            }
            s.birds.add(new Seen(roost.add(at).subtract(origin), yaw, pitch, roll, b.size, beat, power, dangle, air, near));
        }
    }

    private static Vec3 position(Flight f, int i, Bird b, double before, double after) {
        return before > 0 ? f.arriving(i, b.stands, before) : after > 0 ? f.leaving(i, b.stands, after) : b.stands;
    }

    private static float heading(Vec3 way, float otherwise) {
        return way.horizontalDistanceSqr() < 1e-5 ? otherwise : (float) Math.toDegrees(Mth.atan2(way.z, way.x)) - 90;
    }

    /** Finds each bird a spot in the shallows, as the land around comes in. */
    private static Cast cast(CraneFlock e) {
        if (e.flight() == null) return null;
        Cast c = e.drawn instanceof Cast had && had.flight == e.flight() ? had : null;
        if (c == null) {
            c = new Cast();
            c.flight = e.flight();
            c.birds = new Bird[c.flight.count];
            for (int i = 0; i < c.birds.length; i++) {
                Bird b = c.birds[i] = new Bird();
                b.turn = (float) (c.flight.unit(-1, 5) * 360 + (c.flight.unit(i, 20) - 0.5) * 200);        // more or less into one wind
                b.size = 0.9f + (float) c.flight.unit(i, 21) * 0.16f;
                b.bearing = (float) c.flight.unit(i, 22) * 2 - 1;
                b.asleep = c.flight.unit(i, 23) < 0.4 ? 1 : 0;
                b.phase = (float) c.flight.unit(i, 24) * Mth.TWO_PI;
                b.pace = 13.2f + (float) c.flight.unit(i, 25) * 2.6f;                                      // a little over two beats a second
                b.lands = c.flight.lands(i);
            }
            e.drawn = c;
        }
        long now = e.level().getGameTime();
        if (now < c.next || c.tries > 40) return c;
        c.next = now + 10;
        c.tries++;
        Vec3 roost = e.roost();
        for (int i = 0; i < c.birds.length; i++) {
            Bird b = c.birds[i];
            if (b.stands != null) continue;
            for (int k = 0; k < 6 && b.stands == null; k++) b.stands = spot(e.level(), roost, c.flight.place(i, k), k > 2 || c.tries > 6);
            if (b.stands != null) b.leaves = c.flight.leaves(i, b.stands);
        }
        return c;
    }

    /** A place to stand near a point: shallow water, or failing that open ground at the water's level. Null if there is none. */
    private static Vec3 spot(Level level, Vec3 roost, Vec3 off, boolean ashore) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        double x = roost.x + off.x, z = roost.z + off.z;
        for (int dy = 4; dy >= -4; dy--) {
            p.set(Mth.floor(x), Mth.floor(roost.y) + dy, Mth.floor(z));
            if (!level.isLoaded(p)) return null;
            BlockState s = level.getBlockState(p);
            if (!s.getFluidState().isEmpty()) {
                boolean shallow = level.getBlockState(p.below()).blocksMotion();
                return shallow ? new Vec3(off.x, p.getY() + 0.52 - roost.y, off.z) : null;              // up to the knee
            }
            if (s.blocksMotion()) return ashore ? new Vec3(off.x, p.getY() + s.getCollisionShape(level, p).max(net.minecraft.core.Direction.Axis.Y) - roost.y, off.z) : null;
        }
        return null;
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        List<Seen> far = new ArrayList<>();
        for (Seen b : s.birds) {
            if (b.near() == null) { far.add(b); continue; }
            pose.pushPose();
            place(pose, b);
            pose.scale(-1, -1, 1);
            pose.translate(0, -1.501f, 0);
            out.submitModel(model, b.near(), pose, NEAR, s.lightCoords, OverlayTexture.NO_OVERLAY, 0, null);
            pose.popPose();
        }
        int light = s.lightCoords;
        if (!far.isEmpty()) out.submitCustomGeometry(pose, FAR, (at, to) -> {
            PoseStack own = new PoseStack();
            own.last().set(at);
            for (Seen b : far) {
                own.pushPose();
                place(own, b);
                shape(own.last(), to, b, light);
                own.popPose();
            }
        });
        super.submit(s, pose, out, camera);
    }

    private static void place(PoseStack pose, Seen b) {
        pose.translate(b.at().x, b.at().y, b.at().z);
        pose.mulPose(Axis.YP.rotationDegrees(-b.yaw()));
        if (b.air()) {
            pose.translate(0, 0.75f, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-b.pitch()));
            pose.mulPose(Axis.ZP.rotationDegrees(b.roll()));
            pose.translate(0, -0.75f, 0);
        }
        pose.scale(b.size(), b.size(), b.size());
    }

    /** The far bird, facing +z, feet at 0: the same measures as the model. */
    private static void shape(PoseStack.Pose at, VertexConsumer to, Seen b, int light) {
        float y = 0.76f;
        quad(at, to, light, GREY, -0.13f, y, -0.36f, 0.13f, y, -0.36f, 0.13f, y, 0.27f, -0.13f, y, 0.27f);
        quad(at, to, light, RUST, 0, y - 0.14f, -0.36f, 0, y + 0.14f, -0.36f, 0, y + 0.14f, 0.27f, 0, y - 0.14f, 0.27f);
        if (!b.air()) {
            quad(at, to, light, GREY, -0.05f, y, 0.22f, 0.05f, y, 0.22f, 0.05f, y + 0.68f, 0.3f, -0.05f, y + 0.68f, 0.3f);
            quad(at, to, light, GREY, 0, y, 0.17f, 0, y, 0.27f, 0, y + 0.68f, 0.35f, 0, y + 0.68f, 0.25f);
            quad(at, to, light, RED, 0, y + 0.62f, 0.25f, 0, y + 0.73f, 0.25f, 0, y + 0.73f, 0.42f, 0, y + 0.62f, 0.42f);
            quad(at, to, light, LEG, 0, y + 0.64f, 0.42f, 0, y + 0.69f, 0.42f, 0, y + 0.67f, 0.66f, 0, y + 0.64f, 0.66f);
            for (int side = -1; side <= 1; side += 2) quad(at, to, light, LEG, side * 0.07f - 0.02f, 0, 0, side * 0.07f + 0.02f, 0, 0.02f, side * 0.07f + 0.02f, y - 0.1f, 0.02f, side * 0.07f - 0.02f, y - 0.1f, 0);
            quad(at, to, light, DARK, -0.1f, y + 0.02f, -0.34f, 0.1f, y + 0.02f, -0.34f, 0.05f, y - 0.16f, -0.56f, -0.05f, y - 0.16f, -0.56f);
            return;
        }
        // neck and bill out ahead, legs trailing behind
        quad(at, to, light, GREY, -0.045f, y, 0.22f, 0.045f, y, 0.22f, 0.04f, y + 0.05f, 0.92f, -0.04f, y + 0.05f, 0.92f);
        quad(at, to, light, GREY, 0, y - 0.05f, 0.22f, 0, y + 0.05f, 0.22f, 0, y + 0.1f, 0.92f, 0, y, 0.92f);
        quad(at, to, light, RED, -0.05f, y + 0.09f, 0.9f, 0.05f, y + 0.09f, 0.9f, 0.04f, y + 0.07f, 1.05f, -0.04f, y + 0.07f, 1.05f);
        quad(at, to, light, LEG, -0.02f, y + 0.04f, 1.05f, 0.02f, y + 0.04f, 1.05f, 0.01f, y + 0.03f, 1.28f, -0.01f, y + 0.03f, 1.28f);
        float drop = b.dangle() * 0.5f;
        for (int side = -1; side <= 1; side += 2) {
            quad(at, to, light, LEG, side * 0.06f - 0.02f, y - 0.08f, -0.2f, side * 0.06f + 0.02f, y - 0.08f, -0.2f, side * 0.05f + 0.02f, y - 0.1f - drop, -0.95f + drop * 0.6f, side * 0.05f - 0.02f, y - 0.1f - drop, -0.95f + drop * 0.6f);
            float beat = Mth.sin(b.beat() - 0.25f * Mth.cos(b.beat())), late = Mth.sin(b.beat() - 0.9f);
            float in = 0.12f + beat * 0.62f * b.power(), tip = in - 0.1f + late * 0.5f * b.power();
            float mx = side * (0.12f + 0.5f * Mth.cos(in)), my = y + 0.1f + 0.5f * Mth.sin(in), ex = mx + side * 0.55f * Mth.cos(tip), ey = my + 0.55f * Mth.sin(tip);
            quad(at, to, light, GREY, side * 0.12f, y + 0.1f, 0.22f, mx, my, 0.24f, mx, my, -0.13f, side * 0.12f, y + 0.1f, -0.16f);
            quad(at, to, light, DARK, side * 0.12f, y + 0.09f, -0.16f, mx, my - 0.01f, -0.13f, mx, my - 0.01f, -0.22f, side * 0.12f, y + 0.09f, -0.24f);
            quad(at, to, light, PALE, mx, my, 0.24f, mx + (ex - mx) * 0.5f, my + (ey - my) * 0.5f, 0.2f, mx + (ex - mx) * 0.5f, my + (ey - my) * 0.5f, -0.18f, mx, my, -0.2f);
            quad(at, to, light, DARK, mx + (ex - mx) * 0.5f, my + (ey - my) * 0.5f, 0.2f, ex, ey, 0.06f, ex, ey, -0.1f, mx + (ex - mx) * 0.5f, my + (ey - my) * 0.5f, -0.2f);
        }
    }

    private static void quad(PoseStack.Pose at, VertexConsumer to, int light, int colour, float... p) {
        Vec3 a = new Vec3(p[0], p[1], p[2]), n = new Vec3(p[3], p[4], p[5]).subtract(a).cross(new Vec3(p[9], p[10], p[11]).subtract(a)).normalize();
        if (n.y < 0) n = n.scale(-1);                                                     // lit from above whichever way it is wound
        for (int i = 0; i < 4; i++)
            to.addVertex(at, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).setColor(255, 255, 255, 255).setUv((colour + (i == 0 || i == 3 ? 0.1f : 0.9f)) / 8, i < 2 ? 0.1f : 0.9f)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(at, (float) n.x, (float) n.y, (float) n.z);
    }

    @Override protected AABB getBoundingBoxForCulling(CraneFlock e) { return e.getBoundingBox().inflate(200); }
}
