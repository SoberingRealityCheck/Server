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
    /** Where an opaque layer's vertices are instead, when it has no buffer of its own. */
    @Nullable CubePages.Room room;
    @Nullable private final CubePages pages;
    int indexCount;
    /** How many of the indices, from the first, cast shadows. Only counted for a shader pack. */
    int casting;
    /** The quads by the way they face, or null when they are in no such order. */
    @Nullable FaceGroups groups;
    /** Whether the vertices are in a shader pack's wider format. */
    boolean extended;

    /** @param pages where to keep the vertices, or null for a buffer of its own */
    CubeBuffer(@Nullable CubePages pages) {
        this.pages = pages;
        RenderSystem.assertOnRenderThread();
    }

    /** Uploads the mesh of a cube with its corner there (and closes it). */
    void upload(MeshData mesh, @Nullable ByteBuffer wide, int x, int y, int z) {
        try (mesh) {
            RenderSystem.assertOnRenderThread();
            MeshData.DrawState state = mesh.drawState();
            if (state.primitiveTopology() != PrimitiveTopology.QUADS) throw new IllegalArgumentException("Cube buffers hold quads, not " + state.primitiveTopology());
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            extended = wide != null;
            ByteBuffer vertexData = extended ? wide : mesh.vertexBuffer();
            if (pages != null) {
                if (mesh.indexBuffer() != null) throw new IllegalArgumentException("Shared cube buffers hold no sorted quads");
                pages.free(room);
                room = null;
                indexCount = state.indexCount();
                if (state.vertexCount() > 0) room = pages.put(vertexData, state.vertexCount(), x, y, z);
                return;
            }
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
        if (pages != null) pages.free(room);
        room = null;
        if (vertices != null) vertices.close();
        if (indices != null) indices.close();
        vertices = indices = null;
        indexCount = casting = 0;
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
