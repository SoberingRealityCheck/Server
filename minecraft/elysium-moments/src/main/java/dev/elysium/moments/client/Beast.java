package dev.elysium.moments.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/** What the elk and the pronghorn share: four jointed legs that walk, and that gallop. */
public abstract class Beast<S extends LivingEntityRenderState> extends EntityModel<S> {
    protected final ModelPart body, neck, head, tail;
    private final ModelPart[] upper = new ModelPart[4], lower = new ModelPart[4];

    protected Beast(Geo geo) {
        super(geo.root);
        body = geo.part("body");
        neck = geo.part("neck");
        head = geo.part("head");
        tail = geo.part("tail");
        String[] legs = {"left_arm", "right_arm", "left_leg", "right_leg"};
        for (int i = 0; i < 4; i++) {
            upper[i] = geo.part(legs[i]);
            lower[i] = geo.part(legs[i] + "_low");
        }
    }

    /** Steps by the distance covered. gallop, 0 to 1: the pairs work together and the back rocks. */
    protected void step(float pos, float speed, float gallop) {
        for (int i = 0; i < 4; i++) {
            boolean front = i < 2, left = i % 2 == 0;
            float walk = pos * 0.62f + (front == left ? 0 : Mth.PI);
            float run = pos * 0.5f + (front ? 0 : 2.3f) + (left ? 0.35f : 0);
            float w = Mth.sin(walk) * 0.62f * speed, g = Mth.sin(run) * 1.05f;
            upper[i].xRot += Mth.lerp(gallop, w, g);
            // the lower leg folds as it swings forward
            float fold = Mth.lerp(gallop, Math.max(0, Mth.cos(walk)) * 0.75f * speed, Math.max(0, Mth.cos(run)) * 1.35f);
            lower[i].xRot += front ? fold : fold * 0.8f;
        }
        float rock = Mth.sin(pos * 0.5f + 0.7f) * gallop;
        body.xRot += rock * 0.09f;
        body.y -= Math.max(0, Mth.sin(pos * 0.5f + 2.1f)) * 1.3f * gallop;
        neck.xRot += gallop * 0.32f - rock * 0.14f;
        head.xRot -= gallop * 0.26f - rock * 0.06f;
        if (gallop < 1) neck.xRot += Mth.sin(pos * 1.24f) * 0.05f * speed * (1 - gallop);
    }

    protected void look(S s, float share) {
        neck.yRot += s.yRot * Mth.DEG_TO_RAD * 0.45f * share;
        head.yRot += s.yRot * Mth.DEG_TO_RAD * 0.45f * share;
        head.xRot += s.xRot * Mth.DEG_TO_RAD * 0.6f * share;
    }
}
