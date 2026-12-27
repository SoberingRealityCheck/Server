package dev.elysium.moments.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/** A crane on its feet or on the wing; also used for each near bird of a flock. */
class CraneModel extends EntityModel<CraneModel.State> {
    static class State extends LivingEntityRenderState {
        /** 0 standing, 1 flying; head at the ground; where the wingbeat is, and how strong; legs hanging for a landing. */
        float air, peck, beat, power = 1, dangle;
        /** Its own way of holding its neck, -1 to 1; asleep with its bill in its back. */
        float bearing, asleep;
    }

    private final ModelPart body, neck, top, head, folded, fan;
    private final ModelPart[] wings, tips, legs, shins;

    CraneModel() { this(new Geo("crane")); }

    private CraneModel(Geo geo) {
        super(geo.root);
        body = geo.part("body");
        neck = geo.part("neck");
        top = geo.part("neck_top");
        head = geo.part("head");
        folded = geo.part("folded");
        fan = geo.part("fan");
        wings = new ModelPart[]{geo.part("left_wing"), geo.part("right_wing")};
        tips = new ModelPart[]{geo.part("left_tip"), geo.part("right_tip")};
        legs = new ModelPart[]{geo.part("left_leg"), geo.part("right_leg")};
        shins = new ModelPart[]{geo.part("left_shin"), geo.part("right_shin")};
    }

    @Override
    public void setupAnim(State s) {
        super.setupAnim(s);
        boolean up = s.air > 0.35f;
        folded.visible = !up;
        fan.visible = up;
        float ground = 1 - s.air, awake = ground * (1 - s.peck) * (1 - s.asleep);
        // On the ground the neck is a slight S; on the wing it is straight out, unlike a heron's.
        float nod = Mth.sin(s.walkAnimationPos * 1.1f) * 0.16f * Math.min(1, s.walkAnimationSpeed * 2);
        neck.xRot = 1.45f * s.air + awake * (-0.22f + s.bearing * 0.13f + nod) + ground * (1.95f * s.peck + 0.5f * s.asleep);
        top.xRot = 0.1f * s.air + awake * (0.34f - s.bearing * 0.1f - nod) + ground * (0.55f * s.peck - 1.2f * s.asleep);
        head.xRot = -1.5f * s.air + awake * (-0.1f + s.xRot * Mth.DEG_TO_RAD * 0.5f) + ground * (-1.0f * s.peck - 1.9f * s.asleep);
        neck.yRot = awake * s.yRot * Mth.DEG_TO_RAD * 0.4f;
        head.yRot = awake * s.yRot * Mth.DEG_TO_RAD * 0.5f;
        body.xRot = ground * 0.12f * s.peck - 0.35f * s.dangle * s.air;
        for (int i = 0; i < 2; i++) {
            float side = i == 0 ? 1 : -1;
            wings[i].visible = up;
            // Slow down, quick up, and the outer wing following late.
            float beat = Mth.sin(s.beat - 0.25f * Mth.cos(s.beat)), late = Mth.sin(s.beat - 0.9f);
            wings[i].zRot = side * (-0.12f - beat * 0.62f * s.power);
            wings[i].xRot = -0.5f * s.dangle;
            tips[i].zRot = side * (0.1f - late * 0.5f * s.power);
            float walk = Mth.sin(s.walkAnimationPos * 0.55f + i * Mth.PI) * Math.min(1, s.walkAnimationSpeed * 1.6f);
            legs[i].xRot = s.air * Mth.lerp(s.dangle, 1.5f, 0.5f) + ground * walk * 0.7f;
            shins[i].xRot = ground * Math.max(0, -Mth.cos(s.walkAnimationPos * 0.55f + i * Mth.PI)) * 0.9f * Math.min(1, s.walkAnimationSpeed * 1.6f);
        }
    }
}
