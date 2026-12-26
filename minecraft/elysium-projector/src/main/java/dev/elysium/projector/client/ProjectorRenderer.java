package dev.elysium.projector.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.projector.ProjectorEntity;
import dev.elysium.projector.Screen;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Draws the dots where they land, as added light: a wall in the dark shows only what is thrown on it. */
public final class ProjectorRenderer implements BlockEntityRenderer<ProjectorEntity, ProjectorRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        ProjectorEntity.Frame frame;
        Wash wash;
    }

    /** The faces the plain light falls on, as they are: nine numbers a corner (place, texture, way it looks, how lit). */
    private record Wash(Screen screen, int pass, float[] corners) {}

    private static final RenderType LIGHT = RenderTypes.eyes(Identifier.fromNamespaceAndPath("elysium_projector", "textures/entity/light.png"));
    private static final RenderType FACES = RenderTypes.eyes(TextureAtlas.LOCATION_BLOCKS);
    /** How much of a face's own colour the plain light brings out. */
    private static final float WASH = 1.1f;
    /** Illuminate adds anything drawn thinner than 0.6 to what is behind it, and lays anything thicker over it. */
    private static final int ADDED = 148;
    /** Bone white, a little cold. */
    private static final int RED = 214, GREEN = 226, BLUE = 220;

    public ProjectorRenderer(BlockEntityRendererProvider.Context context) {}

    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public int getViewDistance() { return ProjectorEntity.SIGHT + 16; }

    @Override
    public void extractRenderState(ProjectorEntity e, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(e, s, partial, camera, breaking);
        s.frame = e.frame;
        s.wash = null;
        if (s.frame == null || s.frame.screen().passes == 0) return;
        Screen screen = s.frame.screen();
        if (!(e.drawn instanceof Wash w) || w.screen != screen || w.pass != screen.passes) e.drawn = wash(e, screen);
        s.wash = (Wash) e.drawn;
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        ProjectorEntity.Frame frame = s.frame;
        if (frame == null) return;
        Wash wash = s.wash;
        if (wash != null) out.submitCustomGeometry(pose, FACES, (at, to) -> draw(at, to, wash, frame.power() * WASH));
        if (frame.dots().length == 0) return;
        out.submitCustomGeometry(pose, LIGHT, (at, to) -> draw(at, to, frame));
    }

    /** The models of every block the light lands on, those faces of them that look toward the lens. */
    private static Wash wash(ProjectorEntity e, Screen screen) {
        Level level = e.getLevel();
        BlockPos home = e.getBlockPos();
        FloatArrayList all = new FloatArrayList();
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        RandomSource random = RandomSource.create();
        List<BlockStateModelPart> parts = new ArrayList<>();
        for (long packed : screen.lands()) {
            BlockPos pos = BlockPos.of(packed);
            BlockState state = level.getBlockState(pos);
            if (state.getRenderShape() != RenderShape.MODEL || state.getBlock() == dev.elysium.projector.ElysiumProjector.BLOCK) continue;
            random.setSeed(state.getSeed(pos));
            parts.clear();
            models.get(state).collectParts(random, parts);
            for (BlockStateModelPart part : parts) {
                for (Direction d : Direction.values()) if (!level.getBlockState(pos.relative(d)).canOcclude()) for (BakedQuad q : part.getQuads(d)) add(all, screen, home, pos, q);
                for (BakedQuad q : part.getQuads(null)) add(all, screen, home, pos, q);
            }
        }
        return new Wash(screen, screen.passes, all.toFloatArray());
    }

    private static void add(FloatArrayList all, Screen screen, BlockPos home, BlockPos pos, BakedQuad q) {
        Vector3f n = q.position1().sub(q.position0(), new Vector3f()).cross(q.position2().sub(q.position0(), new Vector3f())).normalize();
        if (!n.isFinite()) return;
        float[] lit = new float[4];
        float most = 0;
        for (int k = 0; k < 4; k++) {
            var p = q.position(k);
            most = Math.max(most, lit[k] = screen.falls(pos.getX() + p.x(), pos.getY() + p.y(), pos.getZ() + p.z(), n.x, n.y, n.z));
        }
        if (most < 0.02f) return;
        for (int k = 0; k < 4; k++) {
            var p = q.position(k);
            for (float f : new float[]{pos.getX() - home.getX() + p.x() + n.x * 0.006f, pos.getY() - home.getY() + p.y() + n.y * 0.006f, pos.getZ() - home.getZ() + p.z() + n.z * 0.006f,
                    UVPair.unpackU(q.packedUV(k)), UVPair.unpackV(q.packedUV(k)), n.x, n.y, n.z, lit[k]}) all.add(f);
        }
    }

    private static void draw(PoseStack.Pose at, VertexConsumer to, Wash wash, float power) {
        float[] c = wash.corners;
        for (int j = 0; j < c.length; j += 9) {
            float b = Math.min(1, c[j + 8] * power);
            to.addVertex(at, c[j], c[j + 1], c[j + 2]).setColor(ADDED << 24 | (int) (RED * b) << 16 | (int) (GREEN * b) << 8 | (int) (BLUE * b)).setUv(c[j + 3], c[j + 4])
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(at, c[j + 5], c[j + 6], c[j + 7]);
        }
    }

    private static void draw(PoseStack.Pose at, VertexConsumer to, ProjectorEntity.Frame frame) {
        float[] c = frame.screen().corners;
        for (int n = 0; n < frame.dots().length; n++) {
            int i = frame.dots()[n];
            Direction d = Direction.from3DDataValue(frame.screen().face[i]);
            float b = Math.min(1, frame.light()[n]);
            // The brightest dots are solid; the trails are only added.
            int alpha = b > 0.7f ? 255 : (int) (ADDED * b / 0.7f);
            int colour = alpha << 24 | RED << 16 | GREEN << 8 | BLUE;
            // Wound to face the lens.
            for (int k = 3; k >= 0; k--) {
                int j = i * 12 + k * 3;
                to.addVertex(at, c[j], c[j + 1], c[j + 2]).setColor(colour).setUv(k == 1 || k == 2 ? 1 : 0, k >= 2 ? 1 : 0)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(at, d.getStepX(), d.getStepY(), d.getStepZ());
            }
        }
    }
}
