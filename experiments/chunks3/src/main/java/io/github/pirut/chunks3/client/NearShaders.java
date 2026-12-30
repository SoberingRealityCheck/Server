package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.platform.Loader;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.nio.ByteBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

/**
 * Near cubes under an Iris shader pack. While a pack draws the level, Iris reads block-format pipelines' vertices in
 * its wider terrain format, with the block's id, the quad's middle texture coordinate, normal, tangent and the way to
 * the block's middle. Cubes are meshed off the render thread, where Iris's own widening of {@code BufferBuilder}
 * depends on what the render thread happens to be doing, so it is switched off there and the mesh is widened here.
 *
 * <p>Everything that touches an Iris class is in {@link Iris261}, loaded only when Iris is installed.
 */
final class NearShaders {
    static final boolean IRIS = Loader.INSTANCE.isModLoaded("iris");
    /** Ints per run of vertices in the list the mesher keeps: end vertex, block id, type and light, local position. */
    static final int SPAN = 4;
    /** Set in a span's position for quads that cast no shadow. */
    private static final int NO_SHADOW = 1 << 12;

    private NearShaders() {}

    /** The pack's block ids while a shader pack is in use, else null. Render thread. */
    @Nullable static Object2IntMap<BlockState> ids() { return IRIS ? Iris261.ids() : null; }

    static boolean shadowPass() { return IRIS && Iris261.shadowPass(); }

    /** Keeps Iris from widening buffers made on this thread until called again with false. */
    static void skipExtension(boolean skip) { if (IRIS) Iris261.skipExtension(skip); }

    static Frustum shadowFrustum() { return Iris261.shadowFrustum(); }
    static Matrix4f shadowModelView() { return Iris261.shadowModelView(); }

    static void span(IntArrayList spans, int endVertex, Object2IntMap<BlockState> ids, BlockState state, boolean fluid,
                     int x, int y, int z, boolean noShadow) {
        spans.add(endVertex);
        spans.add(ids.getOrDefault(state, -1));
        spans.add((fluid ? 1 : 0xFFFF) | state.getLightEmission() << 16);
        spans.add(x | y << 4 | z << 8 | (noShadow ? NO_SHADOW : 0));
    }

    /** How many of the vertices cast shadows. {@link #extend} puts those first. */
    static int casting(IntArrayList spans) {
        int casting = 0, from = 0;
        for (int i = 0; i < spans.size(); i += SPAN) {
            int end = spans.getInt(i);
            if ((spans.getInt(i + 3) & NO_SHADOW) == 0) casting += end - from;
            from = end;
        }
        return casting;
    }

    /** A block-format quad mesh in Iris's terrain format, in memory the caller frees. */
    static ByteBuffer extend(ByteBuffer block, int vertices, IntArrayList spans) { return Iris261.extend(block, vertices, spans, null); }

    /** The same, with the quads put in the order of {@code groups}, which this fills in. */
    static ByteBuffer extend(ByteBuffer block, int vertices, IntArrayList spans, @Nullable FaceGroups groups) {
        return Iris261.extend(block, vertices, spans, groups);
    }

    private static final class Iris261 {
        private static final Object2IntMap<BlockState> NO_IDS = new Object2IntOpenHashMap<>();

        static Object2IntMap<BlockState> ids() {
            if (!net.irisshaders.iris.Iris.isPackInUseQuick()) return null;
            var ids = net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings.INSTANCE.getBlockStateIds();
            return ids == null ? NO_IDS : ids;
        }

        static boolean shadowPass() { return net.irisshaders.iris.api.v0.IrisApi.getInstance().isRenderingShadowPass(); }

        static void skipExtension(boolean skip) { net.irisshaders.iris.vertices.ImmediateState.skipExtension.set(skip); }

        static Frustum shadowFrustum() { return net.irisshaders.iris.shadows.ShadowRenderer.FRUSTUM; }
        static Matrix4f shadowModelView() { return net.irisshaders.iris.shadows.ShadowRenderer.MODELVIEW; }

        static ByteBuffer extend(ByteBuffer block, int vertices, IntArrayList spans, @Nullable FaceGroups groups) {
            var from = com.mojang.blaze3d.vertex.DefaultVertexFormat.BLOCK;
            var to = net.irisshaders.iris.vertices.IrisVertexFormats.TERRAIN;
            int small = from.getVertexSize(), wide = to.getVertexSize();
            int normalAt = offset(to, "Normal"), entityAt = offset(to, "mc_Entity"), midTexAt = offset(to, "mc_midTexCoord"),
                    tangentAt = offset(to, "at_tangent"), midBlockAt = offset(to, "at_midBlock");
            ByteBuffer out = MemoryUtil.memAlloc(vertices * wide);
            long source = MemoryUtil.memAddress(block), target = MemoryUtil.memAddress(out);
            float[] x = new float[4], y = new float[4], z = new float[4], u = new float[4], v = new float[4];
            Vector3f normal = new Vector3f();
            int span = 0, casts = 0, rest = casting(spans);
            byte[] sections = groups == null ? null : sections(source, small, vertices, spans, groups);
            int[] next = groups == null ? null : groups.starts();
            for (int quad = 0; quad < vertices; quad += 4) {
                while (quad >= spans.getInt(span)) span += SPAN;
                int id = spans.getInt(span + 1), type = spans.getInt(span + 2), at = spans.getInt(span + 3), to4;
                if (sections != null) to4 = 4 * next[sections[quad / 4]]++;
                else if ((at & NO_SHADOW) == 0) { to4 = casts; casts += 4; } else { to4 = rest; rest += 4; }
                for (int i = 0; i < 4; i++) {
                    long p = source + (long) (quad + i) * small;
                    x[i] = MemoryUtil.memGetFloat(p);
                    y[i] = MemoryUtil.memGetFloat(p + 4);
                    z[i] = MemoryUtil.memGetFloat(p + 8);
                    u[i] = MemoryUtil.memGetFloat(p + 16);
                    v[i] = MemoryUtil.memGetFloat(p + 20);
                }
                net.irisshaders.iris.vertices.NormalHelper.computeFaceNormalManual(normal,
                        x[0], y[0], z[0], x[1], y[1], z[1], x[2], y[2], z[2], x[3], y[3], z[3]);
                int packedNormal = net.irisshaders.iris.vertices.NormI8.pack(normal.x, normal.y, normal.z, 0.0F);
                int tangent = net.irisshaders.iris.vertices.NormalHelper.computeTangent(normal.x, normal.y, normal.z,
                        x[0], y[0], z[0], u[0], v[0], x[1], y[1], z[1], u[1], v[1], x[2], y[2], z[2], u[2], v[2]);
                float midU = (u[0] + u[1] + u[2] + u[3]) / 4, midV = (v[0] + v[1] + v[2] + v[3]) / 4;
                for (int i = 0; i < 4; i++) {
                    long p = target + (long) (to4 + i) * wide;
                    // Position, colour, texture and light coordinates lead both formats.
                    MemoryUtil.memCopy(source + (long) (quad + i) * small, p, small);
                    MemoryUtil.memPutInt(p + normalAt, packedNormal);
                    MemoryUtil.memPutShort(p + entityAt, (short) id);
                    MemoryUtil.memPutShort(p + entityAt + 2, (short) type);
                    MemoryUtil.memPutFloat(p + midTexAt, midU);
                    MemoryUtil.memPutFloat(p + midTexAt + 4, midV);
                    MemoryUtil.memPutInt(p + tangentAt, tangent);
                    MemoryUtil.memPutInt(p + midBlockAt, net.irisshaders.iris.vertices.ExtendedDataHelper.computeMidBlock(
                            x[i], y[i], z[i], at & 15, at >> 4 & 15, at >> 8 & 15));
                    MemoryUtil.memPutByte(p + midBlockAt + 3, (byte) (type >> 16));
                }
            }
            return out;
        }

        /** Counts each quad in its group, and returns which section each is in. */
        private static byte[] sections(long source, int size, int vertices, IntArrayList spans, FaceGroups groups) {
            byte[] sections = new byte[vertices / 4];
            float[] x = new float[4], y = new float[4], z = new float[4];
            Vector3f normal = new Vector3f();
            int span = 0;
            for (int quad = 0; quad < vertices; quad += 4) {
                while (quad >= spans.getInt(span)) span += SPAN;
                for (int i = 0; i < 4; i++) {
                    long p = source + (long) (quad + i) * size;
                    x[i] = MemoryUtil.memGetFloat(p);
                    y[i] = MemoryUtil.memGetFloat(p + 4);
                    z[i] = MemoryUtil.memGetFloat(p + 8);
                }
                net.irisshaders.iris.vertices.NormalHelper.computeFaceNormalManual(normal,
                        x[0], y[0], z[0], x[1], y[1], z[1], x[2], y[2], z[2], x[3], y[3], z[3]);
                int side = FaceGroups.side(x, y, z, normal.x, normal.y, normal.z);
                boolean casts = (spans.getInt(span + 3) & NO_SHADOW) == 0;
                groups.add(side, casts, side < 2 ? x[0] : side < 4 ? y[0] : z[0]);
                sections[quad / 4] = (byte) FaceGroups.section(side, casts);
            }
            return sections;
        }

        private static int offset(com.mojang.blaze3d.vertex.VertexFormat format, String name) {
            return net.irisshaders.iris.vertices.IrisVertexFormats.getOffset(format, name);
        }
    }
}
