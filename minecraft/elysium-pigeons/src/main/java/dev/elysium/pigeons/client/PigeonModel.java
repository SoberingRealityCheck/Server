package dev.elysium.pigeons.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Envelope's pigeon (PigeonModel by mortuusars, GPL-3.0) without its mail bag and hat. Its poses are Envelope's: standing,
 * sitting, eating, and the bob in flight. Ours are the glide, and the lean into turns and climbs, which Birds and Flocks
 * works out and Envelope's bird did not have; for those everything hangs from one part in the middle of the body.
 */
final class PigeonModel extends EntityModel<PigeonRenderer.State> {
    private static final float MIDDLE = 19;
    private final ModelPart bird, head, body, leftLeg, rightLeg, tail, leftWing, rightWing;

    PigeonModel() {
        super(shape().bakeRoot());
        bird = root().getChild("bird");
        head = bird.getChild("head");
        body = bird.getChild("body");
        leftLeg = bird.getChild("left_leg");
        rightLeg = bird.getChild("right_leg");
        tail = bird.getChild("tail");
        leftWing = bird.getChild("left_wing");
        rightWing = bird.getChild("right_wing");
    }

    private static LayerDefinition shape() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition bird = mesh.getRoot().addOrReplaceChild("bird", CubeListBuilder.create(), PartPose.offset(0, MIDDLE, 0));
        bird.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 14).addBox(-3, -6, -3, 6, 6, 6), PartPose.offset(0, 18 - MIDDLE, -3))
                .addOrReplaceChild("beak", CubeListBuilder.create()
                        .texOffs(0, 14).addBox(-1, -1, -1, 2, 2, 1, new CubeDeformation(0.01f))
                        .texOffs(0, 16).addBox(0, 0, -2, 0, 1, 1), PartPose.offset(0, -3, -3));
        bird.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-4, -8, -4, 8, 6, 8), PartPose.offset(0, 24.05f - MIDDLE, 0));
        bird.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(9, 26).addBox(0, 0, 0, 1, 2, 0).texOffs(6, 28).addBox(-1, 2, -3, 3, 0, 3), PartPose.offset(1, 22 - MIDDLE, 1));
        bird.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(7, 26).addBox(-1, 0, 0, 1, 2, 0).texOffs(0, 28).addBox(-2, 2, -3, 3, 0, 3), PartPose.offset(-1, 22 - MIDDLE, 1));
        bird.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(24, 0).addBox(-3, 0, -1, 6, 5, 1), PartPose.offsetAndRotation(0, 19 - MIDDLE, 4, 0.7854f, 0, 0));
        bird.addOrReplaceChild("left_wing", CubeListBuilder.create().texOffs(46, 3).mirror().addBox(-1, 0, -3, 1, 4, 6), PartPose.offsetAndRotation(4, 17 - MIDDLE, 0, 0, 0, -0.3927f));
        bird.addOrReplaceChild("right_wing", CubeListBuilder.create().texOffs(32, 3).addBox(0, 0, -3, 1, 4, 6), PartPose.offsetAndRotation(-4, 17 - MIDDLE, 0, 0, 0, 0.3927f));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(PigeonRenderer.State s) {
        super.setupAnim(s);
        head.xRot = s.xRot * Mth.DEG_TO_RAD;
        head.yRot = s.yRot * Mth.DEG_TO_RAD;
        if (s.flying) fly(s);
        else if (s.sitting) sit();
        else stand(s);
    }

    private void stand(PigeonRenderer.State s) {
        float stride = s.walkAnimationPos * 0.6662f, step = 1.4f * s.walkAnimationSpeed;
        leftLeg.xRot = -Mth.cos(stride) * step;
        rightLeg.xRot = Mth.cos(stride) * step;
        float down = s.eating ? 0.5f + 0.5f * Mth.sin(s.ageInTicks * 0.9f) : s.peck;
        head.xRot += down;
        bird.xRot = down * 0.35f;                                  // it leans over its feet to reach the ground
    }

    private void sit() {
        body.y++;
        head.y += 2.9f;
        leftWing.zRot = -0.2f;
        rightWing.zRot = 0.2f;
        leftWing.y += 2;
        rightWing.y += 2;
        tail.xRot = 0.75f;
    }

    private void fly(PigeonRenderer.State s) {
        float age = s.ageInTicks + s.own * 60, speed = Math.min(1, s.walkAnimationSpeed);
        float beat = Mth.lerp(s.glide, Mth.sin(age * 1.8f) + 1, 1.35f);
        leftWing.zRot = -(beat + 0.3f);
        rightWing.zRot = beat + 0.3f;
        leftLeg.xRot = rightLeg.xRot = 0.75f * speed;
        leftLeg.yRot = -0.15f;
        rightLeg.yRot = 0.15f;
        float bob = 1 - Math.abs(age % 60 / 30 - 1);
        bob = bob * bob * (3 - 2 * bob);
        body.xRot = bob * 0.05f;
        head.xRot -= bob * 0.025f;
        head.z -= 0.5f * bob;
        for (ModelPart wing : new ModelPart[]{leftWing, rightWing}) {
            wing.xRot += bob * 0.1f;
            wing.y -= 0.3f * bob;
            wing.z -= 0.5f * bob;
        }
        tail.xRot += speed * 0.5f + bob * 0.1f;
        tail.y -= 0.3f * bob;
        tail.z -= 0.4f * bob;
        bird.xRot = s.climb * 0.8f;
        bird.zRot = s.bank;
    }
}
