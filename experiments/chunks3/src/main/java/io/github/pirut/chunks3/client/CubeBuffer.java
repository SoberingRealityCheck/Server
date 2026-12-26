package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.IndexType;
import com.mojang.blaze3d.PrimitiveTopology;
import java.nio.ByteBuffer;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.CommandEncoder;
import java.nio.IntBuffer;
import javax.annotation.Nullable;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.system.MemoryUtil;

/**
 * One layer of a near cube's mesh on the GPU, with its own vertex array, vertex buffer and index
 * buffer.
 *
 * <p>Vanilla's VertexBuffer leaves the quad indices to the game's shared sequential index buffer
 * and binds it into its vertex array only once, at upload. A later bind of another element buffer
 * while that array is current (a shader pack restoring "the last vertex buffer", or any code that
 * binds indices without its own array) silently replaced them, and the next uploads never put
 * them back. Under a shader pack on the Mac that drew every block face as one triangle of two and
 * stretched slanted sheets across the cube. Here the quad indices are our own and the index
 * buffer is bound again before every draw, so nothing outside can change which ones are used.
 */
final class CubeBuffer implements AutoCloseable {
    // From 1.21.5 the game draws through its own GPU device, which keeps vertex arrays itself, so a layer is a vertex
    // buffer and its sorted indices (translucent), drawn by CubeRenderer in a render pass with the game's own terrain
    // pipelines. Opaque layers use the game's shared quad indices.
    @Nullable GpuBuffer vertices, indices;
    @Nullable IndexType indexType;
    int indexCount;
    /** How many of the indices, from the first, cast shadows. Only counted for a shader pack. */
    int casting;
    /** Whether the vertices are in a shader pack's wider format. */
    boolean extended;

    CubeBuffer() {
        RenderSystem.assertOnRenderThread();
    }

    /** Uploads a mesh (and closes it). */
    void upload(MeshData mesh, @Nullable ByteBuffer wide) {
        try (mesh) {
            RenderSystem.assertOnRenderThread();
            MeshData.DrawState state = mesh.drawState();
            if (state.primitiveTopology() != PrimitiveTopology.QUADS) throw new IllegalArgumentException("Cube buffers hold quads, not " + state.primitiveTopology());
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            extended = wide != null;
            ByteBuffer vertexData = extended ? wide : mesh.vertexBuffer();
            if (vertices == null || vertices.isClosed() || vertices.size() < vertexData.remaining()) {
                if (vertices != null) vertices.close();
                vertices = RenderSystem.getDevice().createBuffer(() -> "Chunks3 cube vertices", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, vertexData);
            } else {
                encoder.writeToBuffer(vertices.slice(), vertexData);
            }
            ByteBuffer own = mesh.indexBuffer();
            if (own == null) {
                if (indices != null) indices.close();
                indices = null;
                indexType = null;
            } else {
                if (indices == null || indices.isClosed() || indices.size() < own.remaining()) {
                    if (indices != null) indices.close();
                    indices = RenderSystem.getDevice().createBuffer(() -> "Chunks3 cube indices", GpuBuffer.USAGE_INDEX | GpuBuffer.USAGE_COPY_DST, own);
                } else {
                    encoder.writeToBuffer(indices.slice(), own);
                }
                indexType = state.indexType();
            }
            indexCount = state.indexCount();
        }
    }

    @Override
    public void close() {
        if (vertices != null) vertices.close();
        if (indices != null) indices.close();
        vertices = indices = null;
        indexCount = casting = 0;
    }



    /**
     * Indices that draw a buffer's quads last to first. Meshes are built west to east and north to south, so seen from
     * the south or east that is back to front, and see-through grass pays for every layer behind the first. A buffer of
     * n quads is drawn from {@code first(n)}.
     */
    static final class Backwards {
        private static GpuBuffer indices;
        private static int quads;

        static GpuBuffer get(int indexCount) {
            int need = indexCount / 6;
            if (indices != null && !indices.isClosed() && quads >= need) return indices;
            if (indices != null) indices.close();
            quads = Math.max(1 << 12, Integer.highestOneBit(Math.max(1, need - 1)) << 1);
            ByteBuffer data = MemoryUtil.memAlloc(quads * 24);
            try {
                for (int quad = quads - 1; quad >= 0; quad--) {
                    int v = quad * 4;
                    data.putInt(v).putInt(v + 1).putInt(v + 2).putInt(v + 2).putInt(v + 3).putInt(v);
                }
                data.flip();
                indices = RenderSystem.getDevice().createBuffer(() -> "Chunks3 quads last to first", GpuBuffer.USAGE_INDEX, data);
            } finally {
                MemoryUtil.memFree(data);
            }
            return indices;
        }

        /** Valid after {@link #get} for at least as many indices. */
        static int first(int indexCount) { return quads * 6 - indexCount; }
    }

    /** Indices 0 1 2 2 3 0 for every quad, as 32-bit ints, shared by every opaque layer and by far water ({@link FarWaterBuffers}). */
    static final class QuadIndices {
        static int name;
        static int capacity;

        static void ensure(int count) {
            if (name == 0) name = GlStateManager._glGenBuffers();
            // The game's device leaves its last vertex array bound; binding indices then would change its arrays.
            GlStateManager._glBindVertexArray(0);
            GlStateManager._glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, name);
            if (count <= capacity) return;
            int quads = Math.max(1 << 14, Integer.highestOneBit(Math.max(1, count / 6 - 1)) << 1);
            IntBuffer data = MemoryUtil.memAllocInt(quads * 6);
            try {
                for (int quad = 0; quad < quads; quad++) {
                    int v = quad * 4;
                    data.put(v).put(v + 1).put(v + 2).put(v + 2).put(v + 3).put(v);
                }
                data.flip();
                GL15C.glBufferData(GL15C.GL_ELEMENT_ARRAY_BUFFER, data, GL15C.GL_STATIC_DRAW);
            }
            finally {
                MemoryUtil.memFree(data);
            }
            capacity = quads * 6;
        }
    }
}
