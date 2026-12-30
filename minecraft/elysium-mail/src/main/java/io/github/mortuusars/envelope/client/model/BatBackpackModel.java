package io.github.mortuusars.envelope.client.model;

import io.github.mortuusars.envelope.client.renderer.entity.state.CourierBatRenderState;
import net.minecraft.client.model.EntityModel;
import io.github.mortuusars.envelope.Envelope;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public class BatBackpackModel extends EntityModel<CourierBatRenderState> {
    public static final Identifier TEXTURE = Envelope.resource("textures/entity/bat/misc/bat_backpack.png");


    public BatBackpackModel(ModelPart root) {
        super(root);
    }

    public static LayerDefinition createLayerDefinition() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        root.addOrReplaceChild(
              "backpack",
              CubeListBuilder.create()
                    .texOffs(0, 0)
                    .addBox(-3f, -1f, 0.999f, 6, 7, 5),
              PartPose.ZERO
        );


        root.addOrReplaceChild(
              "strap",
              CubeListBuilder.create()
                    .texOffs(0, 12)
                    .addBox(-0.5f, -3, -1, 1, 6, 2, new CubeDeformation(0, 0, 0.01f)),
              PartPose.offsetAndRotation(0, 2.5f, 0, 0, 0, Mth.DEG_TO_RAD * 32.5f)
        );


        return LayerDefinition.create(mesh, 32, 32);
    }
}
