package dev.elysium.walkers.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.walkers.ElysiumWalkers;
import dev.elysium.walkers.LinkEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;

import java.util.function.ToIntFunction;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

/** Draws the cords between wire mounts, from wherever the two ends are at this moment. */
public final class Cords {
    private static final RenderType CORD = RenderTypes.entitySolid(ElysiumWalkers.id("textures/entity/cord.png"));
    private static final int PIECES = 10;
    private static final double THICK = 0.045, FAR = 96 * 96;

    static void draw(LevelRenderContext context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        for (LinkEntity end : LinkEntity.all(mc.level)) {
            LinkEntity from = end.source();
            if (from == null || !(end.getBlockState().is(ElysiumWalkers.WIRE_MOUNT))) continue;
            Vec3 a = seen(mc.level, from, partial), b = seen(mc.level, end, partial);
            if (a.distanceToSqr(eye) > FAR && b.distanceToSqr(eye) > FAR || a.distanceToSqr(b) > 64 * 64) continue;
            hang(context.poseStack(), context.submitNodeCollector(), a, b, end.sag(), end.color(), eye, p -> LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(p)));
        }
    }

    /** One cord from {@code a} to {@code b}, seen from {@code eye}. */
    public static void hang(PoseStack pose, SubmitNodeCollector out, Vec3 a, Vec3 b, double sag, DyeColor dye, Vec3 eye, ToIntFunction<Vec3> lit) {
        Vec3[] line = new Vec3[PIECES + 1];
        int[] light = new int[PIECES + 1];
        for (int i = 0; i <= PIECES; i++) {
            double t = i / (double) PIECES;
            line[i] = a.lerp(b, t).add(0, -4 * sag * t * (1 - t), 0);
            light[i] = lit.applyAsInt(line[i]);
        }
        int color = dye.getTextureDiffuseColor() | 0xFF000000;
        pose.pushPose();
        out.submitCustomGeometry(pose, CORD, (at, to) -> {
            for (int i = 0; i < PIECES; i++) piece(at, to, line[i].subtract(eye), line[i + 1].subtract(eye), color, light[i], light[i + 1]);
        });
        pose.popPose();
    }

    private static void piece(PoseStack.Pose at, VertexConsumer out, Vec3 a, Vec3 b, int color, int la, int lb) {
        Vec3 along = b.subtract(a), side = along.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(along).normalize();
        Vec3[] ring = {side.add(up).scale(THICK), up.subtract(side).scale(THICK), side.add(up).scale(-THICK), side.subtract(up).scale(THICK)}, face = {up, side.scale(-1), up.scale(-1), side};
        float length = (float) along.length();
        for (int k = 0; k < 4; k++) {
            Vec3 p = ring[k], q = ring[(k + 1) % 4], n = face[k];
            corner(at, out, a.add(p), 0, 0, color, la, n);
            corner(at, out, a.add(q), 0, 0.125F, color, la, n);
            corner(at, out, b.add(q), length, 0.125F, color, lb, n);
            corner(at, out, b.add(p), length, 0, color, lb, n);
        }
    }

    private static void corner(PoseStack.Pose at, VertexConsumer out, Vec3 p, float u, float v, int color, int light, Vec3 n) {
        out.addVertex(at, (float) p.x, (float) p.y, (float) p.z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(at, (float) n.x, (float) n.y, (float) n.z);
    }

    private static Vec3 seen(Level level, LinkEntity end, float partial) {
        Vec3 p = end.knot();
        if (!(Sable.HELPER.getContaining(level, end.getBlockPos()) instanceof ClientSubLevel part)) return p;
        Vector3d w = part.renderPose(partial).transformPosition(new Vector3d(p.x, p.y, p.z), new Vector3d());
        return new Vec3(w.x, w.y, w.z);
    }
}
