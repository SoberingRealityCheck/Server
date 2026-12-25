package dev.elysium.sentry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.sentry.ElysiumSentry;
import dev.elysium.sentry.Drone;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;

public class DroneRenderer extends MobRenderer<Drone, DroneState, DroneModel> {
    /** Paint wear sheets written by gen_model.py. */
    private static final int WEARS = 8;
    private static final float BEAM_REACH = 48;
    private final Laser laser = new Laser();
    private static final RenderType GLOW = RenderTypes.eyes(ElysiumSentry.id("textures/entity/drone_glow.png"));

    public DroneRenderer(EntityRendererProvider.Context context) {
        super(context, DroneModel.load(), 0.5f);
        addLayer(new EyesLayer<>(this) {
            @Override public RenderType renderType() { return GLOW; }
        });
    }

    @Override public DroneState createRenderState() { return new DroneState(); }

    @Override
    public void extractRenderState(Drone k, DroneState s, float partial) {
        super.extractRenderState(k, s, partial);
        s.look = k.look();
        s.charging = k.charging();
        s.bank = k.bank(partial);
        s.tilt = k.tilt(partial);
        s.charged = k.charged();
        float bodyYaw = Mth.rotLerp(partial, k.yBodyRotO, k.yBodyRot);
        Quaternionf lean = new Quaternionf(Axis.ZP.rotationDegrees(-s.bank)).mul(Axis.XP.rotationDegrees(-s.tilt))
                .conjugate();
        float headYaw = Mth.rotLerp(partial, k.yHeadRotO, k.yHeadRot);
        s.light = Searchlight.of(k).frame(k, k.getPosition(partial), headYaw, k.getXRot(partial), s.ageInTicks,
                s.distanceToCameraSq);
        // the eye looks exactly where the head does, which is where a lamp on it shines
        Vector3f eye = leaning(lean, Mth.wrapDegrees(headYaw - bodyYaw),
                k.getXRot(partial));
        s.headYaw = eye.x;
        s.headPitch = eye.y;
        for (int i = 0; i < 2; i++) {
            // the barrels must point true however the body leans, so take the lean back out of their angles
            Vector3f gun = leaning(lean, k.gunYaw(i, partial), k.gunPitch(i, partial));
            s.gunYaw[i] = gun.x;
            s.gunPitch[i] = gun.y;
            s.beamLength[i] = 0;
            if (!s.charging || s.deathTime > 0) continue;
            Vec3 at = k.getPosition(partial), aim = k.barrel(i, partial);
            Vec3 from = at.add(0, k.getBbHeight() / 2, 0)
                    .add(Vec3.directionFromRotation(0, bodyYaw + (i == 0 ? -90 : 90)).scale(Drone.PODS)).add(aim);
            Vec3 hit = firstSurface(k, from, from.add(aim.scale(BEAM_REACH)));
            s.beamFrom[i] = from.subtract(at);
            s.beamLength[i] = (float) from.distanceTo(hit);
            s.beamYaw[i] = bodyYaw + k.gunYaw(i, partial);
            s.beamPitch[i] = k.gunPitch(i, partial);
        }
    }

    /** A yaw and pitch in degrees against a level body, as the leaning model needs them: x yaw, y pitch, radians. */
    private static Vector3f leaning(Quaternionf lean, float yawDegrees, float pitchDegrees) {
        float yaw = yawDegrees * Mth.DEG_TO_RAD, pitch = pitchDegrees * Mth.DEG_TO_RAD;
        Vector3f way = lean.transform(new Vector3f(Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch),
                -Mth.cos(yaw) * Mth.cos(pitch)));
        return new Vector3f((float) Math.atan2(way.x, -way.z), (float) -Math.asin(Mth.clamp(way.y, -1, 1)), 0);
    }

    /** The aiming lasers: a hair at first, firming up as the burst comes due. */
    @Override
    public void submit(DroneState s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        super.submit(s, pose, out, camera);
        if (ShaderShadows.drawing()) return;
        if (s.light != null) Searchlight.submit(s.light, new Vec3(s.x, s.y, s.z), camera, pose, out);
        float ready = Mth.clamp(s.charged / (float) Drone.WARNING, 0, 1);
        // a hair while it lines up, firming as the burst comes due, thin again while it fires
        float width = s.charged > Drone.WARNING ? 0.01f : 0.008f + 0.012f * ready;
        for (int i = 0; i < 2; i++) {
            if (s.beamLength[i] <= 0) continue;
            pose.pushPose();
            pose.translate(s.beamFrom[i].x, s.beamFrom[i].y, s.beamFrom[i].z);
            pose.mulPose(Axis.YP.rotationDegrees(-s.beamYaw[i]));
            pose.mulPose(Axis.XP.rotationDegrees(s.beamPitch[i]));
            laser.draw(pose, out, 0, s.beamLength[i], width);
            // the bright spot where it lands
            float dot = width * 3.5f;
            if (s.beamLength[i] < BEAM_REACH - 0.1f) laser.draw(pose, out, s.beamLength[i] - dot, dot, dot);
            pose.popPose();
        }
    }

    /** Where the light stops: the first block or body in its way. */
    private static Vec3 firstSurface(Drone from, Vec3 start, Vec3 end) {
        Vec3 stop = from.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                from)).getLocation();
        for (Entity e : from.level().getEntities(from, new AABB(start, stop).inflate(1),
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator())) {
            Vec3 at = e.getBoundingBox().clip(start, stop).orElse(null);
            if (at != null) stop = at;
        }
        return stop;
    }

    @Override
    protected AABB getBoundingBoxForCulling(Drone k) {
        AABB box = super.getBoundingBoxForCulling(k);
        // lasers and searchlight reach far past the drone, so it being off screen must not put them out
        return Searchlight.reach(k.charging() ? box.inflate(BEAM_REACH) : box);
    }

    @Override
    public Identifier getTextureLocation(DroneState s) {
        return ElysiumSentry.id("textures/entity/drone_" + Math.floorMod(s.look, WEARS) + ".png");
    }

    @Override
    protected void setupRotations(DroneState s, PoseStack pose, float bodyRot, float scale) {
        super.setupRotations(s, pose, bodyRot, scale);
        // a slow hover wobble, out of step between drones
        float t = s.ageInTicks + Math.floorMod(s.look, 97);
        pose.translate(0, 0.05f * Mth.sin(t * 0.11f), 0);
        // lean into the flight, about the middle of the ball
        pose.translate(0, 0.4f, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(-s.bank));
        pose.mulPose(Axis.XP.rotationDegrees(-s.tilt));
        pose.translate(0, -0.4f, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(3 * Mth.sin(t * 0.07f)));
        // falling: tumble, each its own way and speed
        if (s.deathTime > 0) {
            float way = (s.look & 1) == 0 ? 1 : -1, rate = 16 + Math.floorMod(s.look, 13);
            pose.mulPose(Axis.YP.rotationDegrees(way * rate * s.deathTime));
            pose.mulPose(Axis.XP.rotationDegrees(rate * 0.4f * s.deathTime));
        }
    }

    /** The model is drawn around y = 16 px, the hitbox is 0.8 tall. */
    @Override
    protected void scale(DroneState s, PoseStack pose) {
        pose.translate(0, -0.15f, 0);         // puts it on the hitbox middle (model space is upside down)
    }
}
