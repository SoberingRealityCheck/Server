package dev.elysium.sentry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.sentry.ElysiumSentry;
import dev.elysium.sentry.PetDrone;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** The guard drone's model at half size, with a blue eye so you can tell whose side it is on. */
public class PetDroneRenderer extends MobRenderer<PetDrone, DroneState, DroneModel> {
    private static final float SIZE = 0.5f;
    private static final RenderType GLOW = RenderTypes.eyes(ElysiumSentry.id("textures/entity/pet_glow.png"));

    public PetDroneRenderer(EntityRendererProvider.Context context) {
        super(context, DroneModel.load(), 0.25f);
        addLayer(new EyesLayer<>(this) {
            @Override public RenderType renderType() { return GLOW; }
        });
    }

    @Override public DroneState createRenderState() { return new DroneState(); }

    @Override
    public void extractRenderState(PetDrone k, DroneState s, float partial) {
        super.extractRenderState(k, s, partial);
        s.look = k.look();
        s.charging = false;
        Entity target = k.aimId() < 0 ? null : k.level().getEntity(k.aimId());
        float bodyYaw = Mth.rotLerp(partial, k.yBodyRotO, k.yBodyRot);
        for (int i = 0; i < 2; i++) {
            if (target == null) {
                s.gunYaw[i] = 0;
                s.gunPitch[i] = 8 * Mth.DEG_TO_RAD;
                continue;
            }
            Vec3 to = target.getPosition(partial).add(0, target.getBbHeight() / 2, 0)
                    .subtract(k.getPosition(partial).add(0, k.getBbHeight() / 2, 0));
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            s.gunYaw[i] = Mth.clamp(Mth.wrapDegrees(yaw - bodyYaw), -110, 110) * Mth.DEG_TO_RAD;
            s.gunPitch[i] = (float) -Math.atan2(to.y, Math.hypot(to.x, to.z));
        }
    }

    @Override
    public Identifier getTextureLocation(DroneState s) {
        return ElysiumSentry.id("textures/entity/drone_" + Math.floorMod(s.look, 8) + ".png");
    }

    @Override
    protected void setupRotations(DroneState s, PoseStack pose, float bodyRot, float scale) {
        super.setupRotations(s, pose, bodyRot, scale);
        float t = s.ageInTicks + Math.floorMod(s.look, 97);
        pose.translate(0, 0.04f * Mth.sin(t * 0.13f), 0);
    }

    /** Scaled about the model's middle (y = 16 px), which sits on the 0.4-high hitbox. */
    @Override
    protected void scale(DroneState s, PoseStack pose) {
        pose.translate(0, 0.301f, 0);
        pose.scale(SIZE, SIZE, SIZE);
    }
}
