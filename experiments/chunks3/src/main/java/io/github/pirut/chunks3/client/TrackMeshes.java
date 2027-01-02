package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.pirut.chunks3.Cubic;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.lwjgl.system.MemoryUtil;

/**
 * Create's curved tracks, kept as meshes and drawn with the cubes. Create builds every vertex of every curve anew each frame:
 * over a quarter of the render thread's time along a railway. A curve only changes
 * with the track or its light, so what Create would draw is taken down here once, and looked at again every second.
 * They now cast shadows as straight track does. {@code -Dchunks3.tracks.meshed=false} leaves them to Create.
 */
final class TrackMeshes {
    private static final boolean ON = !"false".equals(System.getProperty("chunks3.tracks.meshed"));
    /** Ticks between two looks at a curve, and the most curves taken down in a frame. */
    private static final int LOOK = 20, PER_FRAME = 4;

    private static final class Curve {
        final BlockEntity of;
        @Nullable CubeRenderer.Mesh mesh;
        long print;
        int due, seen;
        @Nullable Object2IntMap<BlockState> ids;
        Curve(BlockEntity of) { this.of = of; }
        void close() { if (mesh != null) mesh.close(); mesh = null; }
    }

    private final Map<BlockPos, Curve> curves = new HashMap<>();
    private final Map<BlockPos, CubeRenderer.Mesh> meshes = new HashMap<>();
    private final CubePages pages;
    private int frame, left;
    private boolean broken;
    @Nullable private static Class<?> tracks;
    private static boolean asked;

    TrackMeshes(CubePages pages) { this.pages = pages; }

    Collection<CubeRenderer.Mesh> meshes() { return meshes.values(); }

    void begin() { frame++; left = PER_FRAME; }

    /** Lets go of curves whose block is gone. */
    void end() {
        curves.values().removeIf(curve -> {
            if (curve.seen == frame) return false;
            curve.close();
            meshes.remove(curve.of.getBlockPos());
            return true;
        });
    }

    void close() {
        for (Curve curve : curves.values()) curve.close();
        curves.clear();
        meshes.clear();
    }

    /** Whether a block entity is a track whose curves are drawn from here, so that Create need not. */
    boolean holds(BlockEntity entity, BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer, float partialTick, int ticks, @Nullable Object2IntMap<BlockState> ids) {
        if (!ON || broken) return false;
        if (!asked) {
            asked = true;
            try { tracks = Class.forName("com.zurrtum.create.content.trains.track.TrackBlockEntity", false, TrackMeshes.class.getClassLoader()); }
            catch (ClassNotFoundException | LinkageError without) { tracks = null; }
        }
        if (tracks == null || !tracks.isInstance(entity)) return false;
        Curve curve = curves.get(entity.getBlockPos());
        if (curve != null && curve.of == entity) {
            curve.seen = frame;
            if (ticks < curve.due && curve.ids == ids || left == 0 && curve.ids == ids) return true;
        }
        if (left == 0) return false;
        left--;
        if (curve == null || curve.of != entity) {
            if (curve != null) curve.close();
            curves.put(entity.getBlockPos(), curve = new Curve(entity));
            curve.seen = frame;
        }
        curve.due = ticks + LOOK + (entity.getBlockPos().hashCode() & 7);
        try {
            take(curve, renderer, partialTick, ids);
            return true;
        } catch (RuntimeException | LinkageError other) {
            // Another version of Create that draws in another way: it is left to do so.
            Cubic.LOGGER.warn("Curved tracks can't be kept as meshes, Create draws them", other);
            broken = true;
            close();
            return false;
        }
    }

    private void take(Curve curve, BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer, float partialTick, @Nullable Object2IntMap<BlockState> ids) {
        BlockPos pos = curve.of.getBlockPos();
        BlockEntityRenderState state = Minecraft.getInstance().getBlockEntityRenderDispatcher().tryExtractRenderState(curve.of, partialTick, null, true);
        NearShaders.skipExtension(true);
        try (ByteBufferBuilder memory = new ByteBufferBuilder(65536)) {
            BufferBuilder builder = new BufferBuilder(memory, PrimitiveTopology.QUADS, DefaultVertexFormat.BLOCK);
            if (state != null) renderer.submit(state, new PoseStack(), collector(new Taker(builder, ids == null)), null);
            MeshData mesh = builder.build();
            long print = mesh == null ? 0 : print(mesh.vertexBuffer());
            if (mesh != null && print == curve.print && ids == curve.ids && curve.mesh != null) { mesh.close(); return; }
            curve.print = print;
            curve.ids = ids;
            curve.close();
            meshes.remove(pos);
            if (mesh == null) return;
            int count = mesh.drawState().vertexCount();
            CubeRenderer.Mesh made = new CubeRenderer.Mesh(pos, box(mesh.vertexBuffer(), count, pos));
            CubeBuffer buffer = new CubeBuffer(CubePages.ON ? pages : null);
            ByteBuffer wide = null;
            if (ids != null) {
                IntArrayList span = new IntArrayList();
                NearShaders.span(span, count, ids, curve.of.getBlockState(), false, 0, 0, 0, false);
                wide = NearShaders.extend(mesh.vertexBuffer(), count, span);
            }
            try { buffer.upload(mesh, wide, pos.getX(), pos.getY(), pos.getZ()); }
            finally { MemoryUtil.memFree(wide); }
            buffer.casting = buffer.indexCount;
            made.buffers[ChunkSectionLayer.CUTOUT.ordinal()] = buffer;
            curve.mesh = made;
            meshes.put(pos, made);
        } finally {
            NearShaders.skipExtension(false);
        }
    }

    private static long print(ByteBuffer bytes) {
        long all = bytes.remaining();
        for (int i = bytes.position(); i + 8 <= bytes.limit(); i += 8) all = Long.rotateLeft(all ^ bytes.getLong(i), 23) * 0x9E3779B97F4A7C15L;
        return all;
    }

    private static AABB box(ByteBuffer vertices, int count, BlockPos pos) {
        int stride = vertices.remaining() / count;
        float[] low = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, high = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        long at = MemoryUtil.memAddress(vertices);
        for (int i = 0; i < count; i++, at += stride) for (int k = 0; k < 3; k++) {
            float v = MemoryUtil.memGetFloat(at + k * 4);
            low[k] = Math.min(low[k], v);
            high[k] = Math.max(high[k], v);
        }
        return new AABB(low[0], low[1], low[2], high[0], high[1], high[2]).move(pos);
    }

    /** Takes geometry of see-nothing-through block textures, and refuses all else. */
    private static SubmitNodeCollector collector(Taker into) {
        return (SubmitNodeCollector) Proxy.newProxyInstance(TrackMeshes.class.getClassLoader(), new Class<?>[] {SubmitNodeCollector.class}, (self, method, given) -> {
            if (given != null && given.length == 3 && given[2] instanceof SubmitNodeCollector.CustomGeometryRenderer geometry) {
                if (((RenderType) given[1]).hasBlending()) throw new IllegalStateException("a see-through " + given[1]);
                geometry.render(((PoseStack) given[0]).last(), into);
                return null;
            }
            if (given != null && given.length == 1 && given[0] instanceof Integer && method.getReturnType() != void.class) return self;
            throw new IllegalStateException(method.toString());
        });
    }

    /** Writes whole vertices as terrain has them. */
    private record Taker(BufferBuilder into, boolean shade) implements VertexConsumer {
        @Override public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            if (shade) {
                // The game lights entities by their normals, from two lamps; terrain brings its shade in its color.
                float one = 0.1617F * nx + 0.8084F * ny - 0.5659F * nz, two = -0.1617F * nx + 0.8084F * ny + 0.5659F * nz;
                float lit = Math.min(1, (Math.max(0, one) + Math.max(0, two)) * 0.6F + 0.4F);
                color = color & 0xFF000000 | (int) ((color >> 16 & 255) * lit) << 16 | (int) ((color >> 8 & 255) * lit) << 8 | (int) ((color & 255) * lit);
            }
            into.addVertex(x, y, z).setColor(color).setUv(u, v).setLight(light);
        }

        private static IllegalStateException part() { return new IllegalStateException("a vertex in parts"); }
        @Override public VertexConsumer addVertex(float x, float y, float z) { throw part(); }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { throw part(); }
        @Override public VertexConsumer setColor(int color) { throw part(); }
        @Override public VertexConsumer setUv(float u, float v) { throw part(); }
        @Override public VertexConsumer setUv1(int u, int v) { throw part(); }
        @Override public VertexConsumer setUv2(int u, int v) { throw part(); }
        @Override public VertexConsumer setNormal(float x, float y, float z) { throw part(); }
        @Override public VertexConsumer setLineWidth(float width) { throw part(); }
    }
}
