package dev.elysium.atlas.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/** A long-winged, long-tailed bird: body, head, two two-part wings and a tail of light. */
public final class StarBirdModel extends EntityModel<LivingEntityRenderState> {
    private final ModelPart left, right, leftTip, rightTip, tail;

    public StarBirdModel(ModelPart root) {
        super(root);
        left = root.getChild("left");
        right = root.getChild("right");
        leftTip = left.getChild("tip");
        rightTip = right.getChild("tip");
        tail = root.getChild("tail");
    }

    public static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-2, -1.5f, -4, 4, 3, 8), PartPose.offset(0, 20, 0));
        root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 11).addBox(-1.5f, -1.5f, -3, 3, 3, 3), PartPose.offset(0, 19, -4));
        for (int side = -1; side <= 1; side += 2) {
            PartDefinition wing = root.addOrReplaceChild(side < 0 ? "right" : "left",
                    CubeListBuilder.create().texOffs(0, 18).addBox(side < 0 ? -7 : 0, 0, -3, 7, 1, 6), PartPose.offset(side * 2, 19, 0));
            wing.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(0, 25).addBox(side < 0 ? -8 : 0, 0, -2, 8, 1, 4),
                    PartPose.offset(side * 7, 0, 0));
        }
        root.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(24, 0).addBox(-1.5f, 0, 0, 3, 1, 8), PartPose.offset(0, 19.5f, 4));
        return LayerDefinition.create(mesh, 48, 32);
    }

    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);
        // a few slow beats, then a glide
        float t = state.ageInTicks;
        float effort = Mth.clamp(Mth.sin(t * 0.045f) * 2 + 0.6f, 0, 1);
        float beat = Mth.sin(t * 0.55f) * 0.75f * effort;
        left.zRot = -beat - 0.08f;
        right.zRot = beat + 0.08f;
        leftTip.zRot = -beat * 0.6f;
        rightTip.zRot = beat * 0.6f;
        tail.xRot = Mth.sin(t * 0.55f - 1) * 0.12f * effort;
    }
}
