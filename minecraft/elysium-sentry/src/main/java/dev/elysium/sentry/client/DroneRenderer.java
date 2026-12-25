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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public class DroneRenderer extends MobRenderer<Drone, DroneState, DroneModel> {
    /** Paint wear sheets written by gen_model.py. */
    private static final int WEARS = 8;
    private static final float TOE_IN = 2.5f;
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
        Entity target = k.aimId() < 0 ? null : k.level().getEntity(k.aimId());
        float bodyYaw = Mth.rotLerp(partial, k.yBodyRotO, k.yBodyRot);
        for (int i = 0; i < 2; i++) {
            if (target == null) {                       // at rest the pods idle, following the eye a little
                s.gunYaw[i] = Mth.clamp(s.yRot, -20, 20) * Mth.DEG_TO_RAD;
                s.gunPitch[i] = 8 * Mth.DEG_TO_RAD;
                continue;
            }
            // "gun_r" sits at model +x, which is the drone's own left (vanilla's right arm is at -x). Aimed from a
            // wider base than the real one, so the barrels visibly toe in: a lot up close, hardly at all far off.
            Vec3 pod = k.getPosition(partial).add(0, k.getBbHeight() / 2, 0)
                    .add(Vec3.directionFromRotation(0, bodyYaw + (i == 0 ? -90 : 90)).scale(Drone.PODS * TOE_IN));
            Vec3 to = target.getPosition(partial).add(0, target.getBbHeight() / 2, 0).subtract(pod);
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            s.gunYaw[i] = Mth.clamp(Mth.wrapDegrees(yaw - bodyYaw), -110, 110) * Mth.DEG_TO_RAD;
            s.gunPitch[i] = (float) -Math.atan2(to.y, Math.hypot(to.x, to.z));
        }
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
