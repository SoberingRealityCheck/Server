package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.OptionalDouble;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Far water's meshes, every column's surface and walls, in one vertex buffer per vertex format,
 * which a pass binds once and then draws column after column from.
 *
 * <p>Each column's water had a vertex array, vertex buffer and index buffer of its own (a
 * {@link CubeBuffer}), and each of far water's passes bound them before every column's draw: over
 * lakes and rivers thousands of binds and draws a frame, about 5 ms of the render thread under
 * Photon. A mesh here is a run of quads in a shared buffer, drawn with a base vertex into the shared
 * quad indices: the same corners in the same triangles, in the same order and with the same
 * uniforms as before. {@code -Dchunks3.far.sharedWater=false} gives each mesh a buffer of its
 * own again, bound before each of its draws. Everything here runs on the render thread.
 *
 * <p>A draw of its own for each mesh still set its place as a uniform each time, which under a shader pack costs about ten
 * microseconds on a Mac: 14 ms a frame on a flooded street with sea to the horizon. So a mesh's vertices count from an
 * anchor it shares with all others for a hundred kilometres around, and meshes with one anchor are one call. Where the
 * view reaches over a line between anchors, the squares on its two sides go out whole, the farther first: no water
 * behind the line can hide water before it, so the order is still from back to front.
 * {@code -Dchunks3.far.oneWater=false} draws each alone again.
 */
final class FarWaterBuffers {
    static final boolean SHARED = !"false".equals(System.getProperty("chunks3.far.sharedWater"));
    private static final boolean ONE = SHARED && !"false".equals(System.getProperty("chunks3.far.oneWater"));
    /**
     * How far apart anchors are, as a power of two: near water to a hundredth of a block, as single precision has it
     * there, and the coarse levels, kilometres off, to a sixteenth.
     */
    private static final int FINE = 17, BROAD = 20, BROAD_LEVEL = 5;

    private static int anchor(int level, int at) { return ONE ? at >> (level < BROAD_LEVEL ? FINE : BROAD) << (level < BROAD_LEVEL ? FINE : BROAD) : at; }

    /** A shared buffer's room at first, in quads; it doubles as it fills. */
    private static final int FIRST_QUADS = 1 << 14;

    /** One surface or wall: a run of quads in a buffer. */
    static final class Mesh {
        /** Null, with no range, for a mesh with no quads. */
        @Nullable private final Buffer buffer;
        @Nullable private final FarArenaRanges.Allocation range;
        private final int indexCount, baseVertex;
        /** What its vertices count from. */
        private int x, y, z;
        /** Whether it is of the coarse levels, with the wider squares. */
        private boolean broad;

        private Mesh(@Nullable Buffer buffer, @Nullable FarArenaRanges.Allocation range, int indexCount) {
            this.buffer = buffer;
            this.range = range;
            this.indexCount = indexCount;
            baseVertex = range == null ? 0 : range.start() * 4;
        }
    }

    /** Vertex buffers by format (two only while a shader pack comes or goes), each with its vertex array. */
    private final List<Buffer> buffers = new ArrayList<>();
    /** The vertex size of the last mesh put in; an emptied buffer of another is let go. */
    private int latest;
    /** Puts the built mesh of a column at a place in a buffer of its format, letting go of the one it replaces; null for none. */
    @Nullable Mesh upload(@Nullable Mesh old, @Nullable FarMesher.Part part, int level, int x, int y, int z) {
        free(old);
        if (part == null) return null;
        try {
            int ax = anchor(level, x), ay = ONE ? 0 : y, az = anchor(level, z);
            Mesh mesh = add(part.mesh(), x - ax, y - ay, z - az);
            mesh.x = ax; mesh.y = ay; mesh.z = az; mesh.broad = level >= BROAD_LEVEL;
            return mesh;
        } finally {
            part.memory().close();
        }
    }

    private Mesh add(MeshData mesh, int dx, int dy, int dz) {
        try (mesh) {
            RenderSystem.assertOnRenderThread();
            MeshData.DrawState state = mesh.drawState();
            if (state.primitiveTopology() != PrimitiveTopology.QUADS) throw new IllegalArgumentException("Far water holds quads, not " + state.primitiveTopology());
            // Drawn with the shared quad indices, in the order built, as CubeBuffer draws a mesh with no sorted indices of its own.
            if (mesh.indexBuffer() != null) throw new IllegalArgumentException("Far water's quads are not sorted");
            int quads = state.vertexCount() / 4;
            ByteBuffer vertices = mesh.vertexBuffer();
            // A builder given no quads gives no mesh, so not met in practice; drawn as nothing, as CubeBuffer drew it.
            if (quads == 0 || vertices == null) return new Mesh(null, null, 0);
            // Under a shader pack, Iris reads the terrain pipelines' vertices in its own wider format (see NearShaders).
            Object2IntMap<BlockState> ids = NearShaders.ids();
            ByteBuffer wide = null;
            if (ids != null) {
                IntArrayList span = new IntArrayList();
                NearShaders.span(span, state.vertexCount(), ids, Blocks.WATER.defaultBlockState(), true, 0, 0, 0, false);
                wide = NearShaders.extend(vertices, state.vertexCount(), span);
            }
            if (ONE) move(wide == null ? vertices : wide, state.vertexCount(), dx, dy, dz);
            try {
                return put(wide == null ? vertices : wide, quads, state.indexCount());
            } finally {
                if (wide != null) MemoryUtil.memFree(wide);
            }
        }
    }

    /** Both formats begin with the place, as three floats. */
    private static void move(ByteBuffer vertices, int count, int dx, int dy, int dz) {
        int stride = vertices.remaining() / count;
        long at = MemoryUtil.memAddress(vertices);
        for (int i = 0; i < count; i++, at += stride) {
            MemoryUtil.memPutFloat(at, MemoryUtil.memGetFloat(at) + dx);
            MemoryUtil.memPutFloat(at + 4, MemoryUtil.memGetFloat(at + 4) + dy);
            MemoryUtil.memPutFloat(at + 8, MemoryUtil.memGetFloat(at + 8) + dz);
        }
    }

    private Mesh put(ByteBuffer vertices, int quads, int indexCount) {
        int stride = vertices.remaining() / (quads * 4);
        if (stride != latest) {
            latest = stride;
            // A shader pack came or went: buffers of the old format are let go as they empty.
            for (Buffer buffer : List.copyOf(buffers)) letGoIfEmpty(buffer);
        }
        Buffer buffer = null;
        if (SHARED) for (Buffer candidate : buffers) if (candidate.stride == stride) { buffer = candidate; break; }
        if (buffer == null) {
            buffer = new Buffer(stride, SHARED ? Math.max(FIRST_QUADS, quads) : quads);
            buffers.add(buffer);
        }
        return buffer.add(vertices, quads, indexCount);
    }

    /** Lets go of a mesh's quads. */
    void free(@Nullable Mesh mesh) {
        if (mesh == null || mesh.buffer == null) return;
        mesh.buffer.ranges.release(mesh.range);
        letGoIfEmpty(mesh.buffer);
    }

    /** Deletes a buffer holding nothing, unless it is the shared one meshes of the latest format go to. */
    private void letGoIfEmpty(Buffer buffer) {
        if (buffer.ranges.allocationCount() > 0 || SHARED && buffer.stride == latest) return;
        buffers.remove(buffer);
        buffer.close();
    }

    // Water is drawn in a render pass of the game's GPU device with its translucent terrain pipeline, each
    // mesh with its own section uniforms: its place, and the view it is drawn with (see FarRenderer#drawWaterColumns).
    private final List<Mesh> queued = new ArrayList<>();
    /** Where in {@link #queued} each call ends; one place, and one view, for all of its meshes. */
    private final IntArrayList calls = new IntArrayList();
    private final List<DynamicUniforms.ChunkSectionInfo> places = new ArrayList<>();
    private final List<DynamicUniforms.Transform> transforms = new ArrayList<>();

    private boolean packed;
    /** For the performance log: meshes drawn last, and in how many calls. */
    static int pieces, passes;

    /** The meshes of one anchor, in the order they came: one call. */
    private record Square(int x, int z, boolean broad, List<Mesh> meshes) {
        /** Squares between it and the camera, along both axes together: never more for one in front than for one behind it. */
        private static int away(int x, int z, int size, Vec3 camera) { return Math.abs((x >> size) - ((int) Math.floor(camera.x) >> size)) + Math.abs((z >> size) - ((int) Math.floor(camera.z) >> size)); }
    }

    /** Meshes not yet in {@link #queued}, by anchor. */
    private final List<Square> squares = new ArrayList<>();
    private Matrix4f view = new Matrix4f();

    void begin(Matrix4f modelView) { queued.clear(); calls.clear(); places.clear(); transforms.clear(); squares.clear(); view = modelView; packed = NearShaders.ids() != null; }

    void draw(Mesh mesh) {
        if (mesh.indexCount == 0 || mesh.buffer == null) return;
        // Made before a shader pack came or went: left out until it is meshed again (see FarRenderer#shadersChanged).
        if ((mesh.buffer.stride != DefaultVertexFormat.BLOCK.getVertexSize()) != packed) return;
        if (!ONE) { queued.add(mesh); call(mesh.x, mesh.y, mesh.z); return; }
        for (int i = squares.size() - 1; i >= 0; i--) {
            Square square = squares.get(i);
            if (square.x == mesh.x && square.z == mesh.z && square.broad == mesh.broad) { square.meshes.add(mesh); return; }
        }
        squares.add(new Square(mesh.x, mesh.z, mesh.broad, new ArrayList<>(List.of(mesh))));
    }

    /** Puts what came since the last time behind nothing that comes after it: surfaces first, then walls. */
    void flush() {
        if (squares.isEmpty()) return;
        Vec3 camera = CubicClient.LevelFrame.camera.position();
        // By wide square first; in one of those, the coarse levels lie beyond the fine ones.
        squares.sort(Comparator.comparingInt((Square s) -> -Square.away(s.x, s.z, BROAD, camera)).thenComparingInt(s -> s.x >> BROAD).thenComparingInt(s -> s.z >> BROAD)
                .thenComparing(s -> !s.broad).thenComparingInt(s -> -Square.away(s.x, s.z, FINE, camera)));
        for (Square square : squares) { queued.addAll(square.meshes); call(square.x, 0, square.z); }
        squares.clear();
    }

    /** One call for all queued since the last. */
    private void call(int x, int y, int z) {
        calls.add(queued.size());
        GpuTextureView atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        if (packed) {
            // The program Iris puts in place of the terrain pipeline takes this instead (see CubeRenderer#draw).
            Vec3 camera = CubicClient.LevelFrame.camera.position();
            transforms.add(new DynamicUniforms.Transform(new Matrix4f(view), new Vector4f(1, 1, 1, 1),
                    new Vector3f((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z)), new Matrix4f()));
            return;
        }
        places.add(new DynamicUniforms.ChunkSectionInfo(new Matrix4f(view), x, y, z, 1.0F, atlas.getWidth(0), atlas.getHeight(0)));
    }

    void end() {
        flush();
        pieces = queued.size(); passes = calls.size();
        if (queued.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        int indices = 0;
        for (Mesh mesh : queued) indices = Math.max(indices, mesh.indexCount);
        GpuBufferSlice[] slices = packed
                ? RenderSystem.getDynamicUniforms().writeTransforms(transforms.toArray(new DynamicUniforms.Transform[0]))
                : RenderSystem.getDynamicUniforms().writeChunkSections(places.toArray(new DynamicUniforms.ChunkSectionInfo[0]));
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer quadIndices = quads.getBuffer(indices);
        RenderTarget target = ChunkSectionLayerGroup.TRANSLUCENT.outputTarget();
        GpuTextureView atlas = minecraft.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Chunks3 far water",
                target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("Sampler2", minecraft.gameRenderer.levelLightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setPipeline(RenderPipelines.TRANSLUCENT_TERRAIN);
            pass.bindTexture("Sampler0", atlas, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setIndexBuffer(quadIndices, quads.type());
            boolean many = RenderSystem.getDevice().getDeviceInfo().features().multiDrawDirectSeparate();
            for (int i = 0, from = 0; i < calls.size(); i++) {
                int end = calls.getInt(i);
                pass.setUniform(packed ? "DynamicTransforms" : "ChunkSection", slices[i]);
                pass.setVertexBuffer(0, queued.get(from).buffer.vertices.slice());
                if (!many || end - from == 1) for (; from < end; from++) pass.drawIndexed(queued.get(from).indexCount, 1, 0, queued.get(from).baseVertex, 0);
                else {
                    int count = end - from;
                    PointerBuffer firsts = MemoryUtil.memCallocPointer(count); // each from the first shared index
                    IntBuffer counts = MemoryUtil.memAllocInt(count), bases = MemoryUtil.memAllocInt(count);
                    try {
                        for (int k = 0; k < count; k++) { Mesh mesh = queued.get(from + k); counts.put(k, mesh.indexCount); bases.put(k, mesh.baseVertex); }
                        pass.multiDrawIndexed(firsts, counts, bases, count);
                    } finally {
                        MemoryUtil.memFree(firsts); MemoryUtil.memFree(counts); MemoryUtil.memFree(bases);
                    }
                    from = end;
                }
            }
        }
        queued.clear();
        places.clear();
        transforms.clear();
    }

    void close() {
        for (Buffer buffer : buffers) buffer.close();
        buffers.clear();
        latest = 0;
    }

    /** One vertex buffer of meshes of one format, and the vertex array reading it with the shared quad indices. */
    private static final class Buffer {
        final FarArenaRanges ranges;
        private final int stride;
        GpuBuffer vertices;
        private int quads;

        Buffer(int stride, int quads) {
            this.quads = quads;
            this.stride = stride;
            ranges = new FarArenaRanges(quads);
            vertices = create(quads);
        }

        private GpuBuffer create(int quads) {
            return RenderSystem.getDevice().createBuffer(() -> "Chunks3 far water", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC, bytes(quads));
        }

        private long bytes(int quads) { return (long) quads * 4 * stride; }

        Mesh add(ByteBuffer data, int quads, int indexCount) {
            FarArenaRanges.Allocation range = ranges.allocate(quads);
            if (range == null) {
                grow(quads);
                range = ranges.allocate(quads);
            }
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(vertices.slice(bytes(range.start()), data.remaining()), data);
            return new Mesh(this, range, indexCount);
        }

        private void grow(int quadsWanted) {
            int grown = Math.max(quads * 2, quads + quadsWanted);
            GpuBuffer bigger = create(grown);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.copyToBuffer(vertices.slice(0, bytes(quads)), bigger.slice(0, bytes(quads)));
            vertices.close();
            vertices = bigger;
            ranges.grow(grown);
            quads = grown;
        }

        void close() {
            if (vertices == null) return;
            vertices.close();
            vertices = null;
        }
    }
}
