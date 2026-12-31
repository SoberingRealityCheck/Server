package dev.elysium.armor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.elysium.armor.ArmorModels.Part;
import dev.elysium.armor.ArmorModels.Shape;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

import java.util.Map;

/** Draws one worn piece in our shape. */
public final class ArmorDraw {
    /** Where the tails are sewn on, in pixels below the neck. */
    private static final float BELT = 11.5F;

    /** From there to the hinge of the hem. */
    private static final float KNEE = 6;

    private ArmorDraw() {}

    /** True if the piece has a shape of ours and was drawn. */
    public static boolean submit(PoseStack stack, SubmitNodeCollector out, ItemStack item, EquipmentSlot slot, int light, HumanoidModel<?> on, HumanoidRenderState state) {
        Equippable worn = item.get(DataComponents.EQUIPPABLE);
        if (worn == null || worn.slot() != slot || worn.assetId().isEmpty()) return false;
        Shape shape = ArmorModels.of(worn.assetId().get().identifier());
        Map<Part, float[]> parts = shape == null ? null : shape.pieces().get(slot);
        if (parts == null) return false;
        Identifier texture = ArmorModels.look(shape, item.get(DataComponents.DYED_COLOR), item.get(DataComponents.TRIM), worn.assetId().get());
        boolean foil = item.hasFoil();
        parts.forEach((part, faces) -> {
            stack.pushPose();
            place(stack, part, on, state);
            stack.scale(1 / 16F, 1 / 16F, 1 / 16F);
            draw(stack, out, 0, RenderTypes.armorCutoutNoCull(texture), faces, light);
            if (foil) draw(stack, out, 1, RenderTypes.armorEntityGlint(), faces, light);
            stack.popPose();
        });
        return true;
    }

    private static void place(PoseStack stack, Part part, HumanoidModel<?> on, HumanoidRenderState state) {
        switch (part) {
            case HEAD -> on.head.translateAndRotate(stack);
            case BODY -> on.body.translateAndRotate(stack);
            case RARM -> on.rightArm.translateAndRotate(stack);
            case LARM -> on.leftArm.translateAndRotate(stack);
            case RLEG -> on.rightLeg.translateAndRotate(stack);
            case LLEG -> on.leftLeg.translateAndRotate(stack);
            default -> skirt(stack, part, on, state);
        }
    }

    /** Loose cloth from the belt: ahead of the front leg, behind the back one, always a little in the air. */
    private static void skirt(PoseStack stack, Part part, HumanoidModel<?> on, HumanoidRenderState state) {
        on.body.translateAndRotate(stack);
        stack.translate(0, BELT / 16, 0);
        float a = on.rightLeg.xRot - on.body.xRot, b = on.leftLeg.xRot - on.body.xRot;
        float going = Math.min(1, state.walkAnimationSpeed), t = state.ageInTicks * 0.09F, air = 0.02F + 0.04F * going;
        float front = Math.min(0, Math.min(a, b)) - air * (1 + Mth.sin(t)), back = Math.max(0, Math.max(a, b)) + 0.12F * going + air * (1 + Mth.sin(t + 2));
        stack.mulPose(Axis.XP.rotation(switch (part) {
            case TAILF, HEMF -> front;
            case SIDEF2 -> front * 0.66F;
            case SIDEF1 -> front * 0.33F;
            case SIDEB1 -> back * 0.33F;
            case SIDEB2 -> back * 0.66F;
            default -> back;
        }));
        if (part == Part.HEMF) {                                              // a hem lags behind its tail
            stack.translate(0, KNEE / 16, -3.6F / 16);
            stack.mulPose(Axis.XP.rotation(-air * (1.2F + Mth.sin(t - 1.2F))));
        } else if (part == Part.HEMB) {
            stack.translate(0, KNEE / 16, 3.3F / 16);
            stack.mulPose(Axis.XP.rotation(0.2F * going + air * (1 + Mth.sin(t + 0.8F))));
        }
    }

    /** How far the legs swing in what is worn on them. */
    public static float stride(ItemStack legs) {
        Equippable worn = legs.get(DataComponents.EQUIPPABLE);
        Shape shape = worn == null || worn.assetId().isEmpty() ? null : ArmorModels.of(worn.assetId().get().identifier());
        return shape == null ? 1 : shape.stride();
    }

    private static void draw(PoseStack stack, SubmitNodeCollector out, int order, RenderType type, float[] f, int light) {
        out.order(order).submitCustomGeometry(stack, type, (pose, to) -> {
            for (int i = 0; i < f.length; i += ArmorModels.FACE) for (int c = i; c < i + 20; c += 5) vertex(pose, to, f, c, i + 20, light);
        });
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer to, float[] f, int c, int n, int light) {
        to.addVertex(pose, f[c], f[c + 1], f[c + 2]).setColor(-1).setUv(f[c + 3], f[c + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, f[n], f[n + 1], f[n + 2]);
    }
}
