package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.Cubic;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.pirut.chunks3.far.Far;
import java.nio.FloatBuffer;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Far terrain on the GPU, the way Voxy keeps it: every column's faces live in a few large buffer
 * textures, 16 bytes a face, and one multi-draw per buffer draws every visible group of faces with
 * the far terrain's own shader. These are raw OpenGL calls, so only the OpenGL backend draws far terrain. A face is four ints:
 * <ol>
 *   <li>x and z in voxels (5 bits each), direction (3), width in voxels less one (4), light (block
 *       level in the high nibble, sky in the low; 8), and the low 7 bits of the column slot;</li>
 *   <li>its bottom (sides) or height (tops and bottoms) above the column's base, in 1/16 blocks,
 *       or for smooth ground (directions 6 and 7, see {@link FarMesher}) the texel its points start at;</li>
 *   <li>its height in 1/16 blocks (sides) or depth in voxels less one (tops and bottoms; 20 bits),
 *       and the rest of the column slot;</li>
 *   <li>its look in {@link FarLooks} (20 bits) and its ground slope's normal
 *       (12 bits, see {@link FarMesher#normalCode}).</li>
 * </ol>
 * A column slot holds the column's origin and level. Everything here runs on the render thread.
 */
final class FarGpu {
    private static final int QUAD_UNIT = 3, LOOK_UNIT = 4, COLUMN_UNIT = 5, ATLAS_UNIT = 0, LIGHT_UNIT = 2, BLOCKS_UNIT = 1;
    /** Faces per buffer texture: 64 MB each. */
    private static final int ARENA_QUADS = 1 << 22;

    private final int vao;
    /**
     * Quad indices (0 1 2 0 2 3 for each face's four corners) for {@link #INDEXED} draws: with them a
     * face's corners are worked out four times instead of six, the GPU reusing the two that its
     * triangles share. Ranges longer than this split, which changes nothing drawn.
     */
    private int indices;
    static final int INDEX_QUADS = 1 << 16;
    /** Draws faces by index; -Dchunks3.far.indexed=false draws six corners per face as before build 52. */
    static final boolean INDEXED = !"false".equals(System.getProperty("chunks3.far.indexed"));
    private static final boolean INDEXED_ALLOCATOR = !"false".equals(System.getProperty("chunks3.far.indexedAllocator"));
    private final int arenaQuads;
    private final List<Arena> arenas = new ArrayList<>();
    private final TextureBuffer columns = new TextureBuffer(GL30C.GL_RGBA32I, 4096, true);
    /**
     * Uploads the fade stamps selection writes once it ends, adjacent slots in one call;
     * -Dchunks3.far.batchStamps=false uploads each stamp as it is written, as before build 61.
     */
    private static final boolean BATCH_STAMPS = !"false".equals(System.getProperty("chunks3.far.batchStamps"));
    private final DirtyTexels stamped = new DirtyTexels();
    private boolean stamping;
    private final TextureBuffer looks = new TextureBuffer(GL30C.GL_RGBA32UI, 8192, true);
    private final it.unimi.dsi.fastutil.ints.IntArrayList freeSlots = new it.unimi.dsi.fastutil.ints.IntArrayList();
    private int nextSlot, looksUploaded, looksRebinds;
    private final String version;
    /** Programs by fade ({@link #NO_FADE}, {@link #FADE_OUT}, {@link #FADE_IN}); a fade's program is built when first asked for. */
    private final Program[] vanilla = new Program[3];
    private final boolean[] vanillaFailed = new boolean[3];
    /** The same three, drawing only where the game drew none of its blocks (see {@link FarShaders#GROUND}). */
    private final Program[] vanillaGround = new Program[3];
    private final boolean[] vanillaGroundFailed = new boolean[3];
    /** The same three through a shader pack's Voxy code, built for one pack pipeline (see {@link #pack}). */
    private final Program[] packed = new Program[3];
    private final boolean[] packedFailed = new boolean[3];
    private final FarIris.Uniforms[] packUniforms = new FarIris.Uniforms[3];
    @Nullable private FarPack.Patch pack;
    @Nullable private Object packPipeline;
    @Nullable private FarIris.Uniforms applied;
    /** How the atlas and the lightmap are sampled: the game keeps filtering in sampler objects, not in its textures. */
    private final int atlasSampler, lightSampler;
    private long quadBytes;

    /** Faces drawn whole; faces fading out over the outer ring of their level; faces of the coarser level fading in there. */
    static final int NO_FADE = 0, FADE_OUT = 1, FADE_IN = 2;
    /** The top bit of a column slot's stamp: its fade is a merge, the coarser level taking back over (see {@link #stamp}). */
    static final int MERGING = 1 << 31;

    /** A column's faces in one arena: {@code counts} faces per group, starting at {@code start}. */
    /** A column's faces in an arena; smooth when they include smooth ground, whose slopes can face the camera from below. */
    record Allocation(Arena arena, FarArenaRanges.Allocation range, int start, int size, int[] counts, int[] firsts, boolean smooth) {}

    FarGpu() {
        RenderSystem.assertOnRenderThread();
        vao = GL30C.glGenVertexArrays();
        if (INDEXED) {
            indices = GL15C.glGenBuffers();
            IntBuffer quad = MemoryUtil.memAllocInt(INDEX_QUADS * 6);
            try {
                for (int q = 0; q < INDEX_QUADS; q++) {
                    int c = q * 4;
                    quad.put(c).put(c + 1).put(c + 2).put(c).put(c + 2).put(c + 3);
                }
                quad.flip();
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, indices);
                GL15C.glBufferData(GL31C.GL_COPY_WRITE_BUFFER, quad, GL15C.GL_STATIC_DRAW);
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
            } finally {
                MemoryUtil.memFree(quad);
            }
        }
        int max = GL11C.glGetInteger(GL31C.GL_MAX_TEXTURE_BUFFER_SIZE);
        arenaQuads = Math.max(1 << 16, Math.min(ARENA_QUADS, max));
        version = glslVersion() + (INDEXED ? "#define EARTH_INDEXED\n" : "");
        atlasSampler = sampler(GL11C.GL_NEAREST_MIPMAP_LINEAR, GL11C.GL_NEAREST);
        lightSampler = sampler(GL11C.GL_LINEAR, GL11C.GL_LINEAR);
    }

    private static int sampler(int minify, int magnify) {
        int sampler = GL33C.glGenSamplers();
        GL33C.glSamplerParameteri(sampler, GL11C.GL_TEXTURE_MIN_FILTER, minify);
        GL33C.glSamplerParameteri(sampler, GL11C.GL_TEXTURE_MAG_FILTER, magnify);
        GL33C.glSamplerParameteri(sampler, GL11C.GL_TEXTURE_WRAP_S, GL13C.GL_CLAMP_TO_EDGE);
        GL33C.glSamplerParameteri(sampler, GL11C.GL_TEXTURE_WRAP_T, GL13C.GL_CLAMP_TO_EDGE);
        return sampler;
    }

    /** True when this GL can draw far terrain at all (OpenGL 3.3). */
    static boolean supported() {
        // Raw GL calls: nothing to draw with under the Vulkan backend, and no GL context to ask.
        if (!"OpenGL".equalsIgnoreCase(RenderSystem.getDevice().getDeviceInfo().backendName())) return false;
        return GL.getCapabilities().OpenGL33;
    }

    private static String glslVersion() {
        GLCapabilities caps = GL.getCapabilities();
        String number = caps.OpenGL46 ? "460" : caps.OpenGL45 ? "450" : caps.OpenGL44 ? "440" : caps.OpenGL43 ? "430"
                : caps.OpenGL42 ? "420" : caps.OpenGL41 ? "410" : caps.OpenGL40 ? "400" : "330";
        return "#version " + number + " core\n";
    }

    long quadBytes() { return quadBytes; }

    // Columns ------------------------------------------------------------------------------------

    /** A slot for a column whose faces start at block (x0, baseY, z0) and whose voxels are 2^level blocks. */
    int slot(int x0, int baseY, int z0, int level) {
        int slot = freeSlots.isEmpty() ? nextSlot++ : freeSlots.popInt();
        columns.ensure(slot + 1);
        columns.upload(slot, new int[] {x0, baseY, z0, level});
        return slot;
    }

    void freeSlot(int slot) { freeSlots.add(slot); }

    /** Now on the fade clock: hundredths of a second, wrapping in 27 bits; never 0, which stands for "not fading". */
    static int now() {
        if (Flawless.active()) return Flawless.clock();
        int now = (int) (System.nanoTime() / 10_000_000L) & 0x7FFFFFF;
        return now == 0 ? 1 : now;
    }

    /**
     * Marks when a column's faces in a slot began to fade in or out over another level's (see
     * {@link FarShaders#fade}), or with 0 clears the mark. A merging fade runs the other way: the
     * coarser level takes back over from the finer one.
     */
    void stamp(int slot, int now, boolean merging) {
        if (slot < 0) return;
        if (stamping) {
            int at = slot * 4 + 3;
            columns.contents[at] = columns.contents[at] & 15 | now << 4 | (merging && now != 0 ? MERGING : 0);
            stamped.mark(slot);
            return;
        }
        int[] texel = columns.texel(slot);
        texel[3] = texel[3] & 15 | now << 4 | (merging && now != 0 ? MERGING : 0);
        columns.upload(slot, texel);
    }

    /**
     * From here until {@link #endStamps}, {@link #stamp} only writes the column table's CPU mirror. Nothing draws
     * with the table in between, so the GPU ends up with the same records as with one upload per stamp.
     */
    void beginStamps() {
        if (!BATCH_STAMPS) return;
        if (stamping) throw new IllegalStateException("Column stamp batch already open");
        stamping = true;
    }

    /** Uploads the stamps written since {@link #beginStamps}, each run of adjacent slots in one call. */
    void endStamps() {
        if (!BATCH_STAMPS) return;
        if (!stamping) throw new IllegalStateException("Column stamp batch not open");
        stamping = false;
        stamped.flush(columns::uploadRange);
    }

    /**
     * Uploads a column's faces, grouped, and the points of its smooth ground right after them (one
     * texel each; its faces are pointed at them), or null when there are none.
     */
    @Nullable Allocation upload(int[] quads, int[] counts, @Nullable int[] grid) {
        int faces = quads.length / 4, size = faces + (grid == null ? 0 : grid.length / 4);
        if (faces == 0) return null;
        Arena arena = null;
        FarArenaRanges.Allocation range = null;
        for (Arena candidate : arenas) if ((range = candidate.allocate(size)) != null) { arena = candidate; break; }
        if (arena == null) {
            arena = new Arena(arenaQuads);
            arenas.add(arena);
            range = arena.allocate(size);
            if (range == null) return null;
        }
        int start = range.start();
        if (grid != null) {
            for (int i = 0; i < quads.length; i += 4) if ((quads[i] >> 10 & 7) >= FarMesher.SMOOTH_TOP) quads[i + 1] = start + faces;
            arena.buffer.upload(start + faces, grid);
        }
        arena.buffer.upload(start, quads);
        int[] firsts = new int[counts.length];
        for (int i = 0, at = start; i < counts.length; at += counts[FarMesher.STORED[i]], i++) firsts[FarMesher.STORED[i]] = at;
        quadBytes += size * 16L;
        return new Allocation(arena, range, start, size, counts.clone(), firsts, grid != null);
    }

    void free(@Nullable Allocation allocation) {
        if (allocation == null) return;
        if (NO_WAITS) freed.add(allocation);
        else allocation.arena.release(allocation.range);
        quadBytes -= allocation.size * 16L;
    }

    /**
     * Whether changing what the GPU reads never waits for the frames it is still drawing.
     * {@code -Dchunks3.far.noWaits=false} changes it in place, as before.
     */
    private static final boolean NO_WAITS = !"false".equals(System.getProperty("chunks3.far.noWaits"));
    /** Faces freed since the last frame began, and those freed before it by the fence the GPU passes once it is done with them. */
    private List<Allocation> freed = new ArrayList<>();
    private final java.util.ArrayDeque<Leaving> leaving = new java.util.ArrayDeque<>();

    private record Leaving(long fence, List<Allocation> faces) {}

    /** At the start of a frame: lets go of freed faces' room once every frame that could draw them is done. */
    void frame() {
        while (!leaving.isEmpty() && GL32C.glClientWaitSync(leaving.peek().fence, 0, 0) != GL32C.GL_TIMEOUT_EXPIRED) {
            Leaving done = leaving.poll();
            GL32C.glDeleteSync(done.fence);
            for (Allocation allocation : done.faces) allocation.arena.release(allocation.range);
        }
        if (freed.isEmpty()) return;
        leaving.add(new Leaving(GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), freed));
        freed = new ArrayList<>();
    }

    // Drawing ------------------------------------------------------------------------------------

    /**
     * Starts a far terrain draw, into the bound framebuffer with the level's projection. With {@code ground} it draws only
     * where the game drew none of its blocks, from the copy of its depth {@link FarBlockDepth} made this frame, or as
     * before if that program does not build. Returns false when there is nothing usable to draw with.
     */
    boolean begin(Matrix4f modelView, Matrix4f projection, Vec3 camera, float[] shade, boolean ground) {
        this.ground = ground;
        Program program = program(NO_FADE);
        if (program == null && ground) {
            this.ground = false;
            program = program(NO_FADE);
        }
        if (program == null) return false;
        uploadLooks();
        looks.refresh();
        columns.refresh();
        this.modelView = modelView;
        this.projection = projection;
        this.camera = camera;
        this.shade = shade;
        previousProgram = GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM);
        use(program);

        previousActive = Gl.activeTexture();
        bind2d(ATLAS_UNIT, Gl.blockAtlas(), atlasSampler);
        bind2d(LIGHT_UNIT, Gl.lightmap(), lightSampler);
        // The depth copy is read texel by texel, with its own nearest filtering.
        if (this.ground) bind2d(BLOCKS_UNIT, FarBlockDepth.texture(), 0);
        bindBuffer(LOOK_UNIT, looks.texture);
        bindBuffer(COLUMN_UNIT, columns.texture);
        GlStateManager._activeTexture(previousActive);
        previousVao = GL11C.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
        GL30C.glBindVertexArray(vao);
        // Bound again every draw, as the near cubes' are, so nothing outside can leave another there.
        if (INDEXED) GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, indices);
        for (Arena arena : arenas) arena.clearDraws();
        ranges = 0;
        drawingFade = NO_FADE;
        return true;
    }

    /**
     * Draws what is queued so far, then switches to the program for a fade (see {@link FarShaders}).
     * Returns false when that fade's program does not build: faces fading out are then drawn whole
     * by the plain program, and faces fading in should be left out.
     */
    boolean fade(int fade) {
        flush();
        drawingFade = fade;
        Program program = program(fade);
        boolean built = program != null;
        if (program == null) program = program(NO_FADE);
        if (program != null && program != current) use(program);
        return built;
    }

    private boolean ground;
    private Matrix4f modelView, projection;
    private Vec3 camera;
    private float[] shade;
    /** Each level's fade length this frame, in hundredths of a second (see {@link FarFade}). */
    private float[] fadeTicks = new FarFade().table();

    /** Sets the fade lengths the next programs put in use draw with. */
    void fadeTicks(float[] ticks) { fadeTicks = ticks; }

    /** Pixels a far face reaches past its edges, enough to close the pinholes where merged faces meet mid-edge. */
    static final double GROW_PIXELS = 0.46;
    /** The most a face reaches past its edges per block of distance. */
    private static final double MAX_GROW = 0.0006;

    /**
     * How far a far face reaches past its edges per block of distance: {@link #GROW_PIXELS} on screen,
     * from the projection's field of view and the screen's height in pixels. A fixed share of the
     * distance was half a pixel at a normal field of view, but a zoom (a narrow field of view) made it
     * many pixels, so faces reached visibly through each other and flickered. Never more than
     * {@link #MAX_GROW}.
     */
    static float grow(Matrix4f projection) {
        int height = Math.max(1, Minecraft.getInstance().gameRenderer.mainRenderTarget().height);
        double focal = Math.abs(projection.m11());
        if (!(focal > 0.0)) return (float) MAX_GROW;
        return (float) Math.min(MAX_GROW, GROW_PIXELS * 2.0 / (focal * height));
    }

    /** Puts a program in use with this draw's uniforms. */
    private void use(Program program) {
        GlStateManager._glUseProgram(program.id);
        current = program;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer matrix = stack.mallocFloat(16);
            GL20C.glUniformMatrix4fv(program.location("earth_ModelView"), false, modelView.get(matrix));
            GL20C.glUniformMatrix4fv(program.location("earth_Projection"), false, projection.get(matrix));
            GL20C.glUniform1fv(program.location("earth_Shade"), shade);
        }
        int bx = (int) Math.floor(camera.x), by = (int) Math.floor(camera.y), bz = (int) Math.floor(camera.z);
        GL20C.glUniform3i(program.location("earth_CameraBlock"), bx, by, bz);
        GL20C.glUniform3f(program.location("earth_CameraFraction"), (float) (camera.x - bx), (float) (camera.y - by), (float) (camera.z - bz));
        GL20C.glUniform1f(program.location("earth_Grow"), grow(projection));
        GL20C.glUniform1i(program.location("earth_FogShape"), Gl.fogShape());
        GL20C.glUniform1f(program.location("earth_FogStart"), Gl.fogStart());
        GL20C.glUniform1f(program.location("earth_FogEnd"), Gl.fogEnd());
        float[] fog = Gl.fogColor(), colour = Gl.shaderColor();
        GL20C.glUniform4f(program.location("earth_FogColor"), fog[0], fog[1], fog[2], fog[3]);
        GL20C.glUniform4f(program.location("earth_ColorModulator"), colour[0], colour[1], colour[2], colour[3]);
        GL20C.glUniform1i(program.location("earth_Quads"), QUAD_UNIT);
        GL20C.glUniform1i(program.location("earth_Looks"), LOOK_UNIT);
        GL20C.glUniform1i(program.location("earth_Columns"), COLUMN_UNIT);
        GL20C.glUniform1i(program.location("earth_Atlas"), ATLAS_UNIT);
        GL20C.glUniform1i(program.location("earth_Lightmap"), LIGHT_UNIT);
        GL20C.glUniform1i(program.location("earth_Blocks"), BLOCKS_UNIT);
        GL20C.glUniform1f(program.location("earth_FadeHole"), Far.hole());
        GL30C.glUniform1ui(program.location("earth_Now"), now());
        GL20C.glUniform1fv(program.location("earth_FadeTicks"), fadeTicks);
        packDone();
        if (pack != null) {
            for (int i = 0; i < packed.length; i++) if (packed[i] == program) applied = packUniforms[i];
            if (applied != null) applied.apply();
        }
    }

    /** Draws every group as a range of its own, as before build 52, to compare the two (-Dchunks3.far.splitRanges=true). */
    private static final boolean SPLIT_RANGES = Boolean.getBoolean("chunks3.far.splitRanges");

    /** Ranges drawn since {@link #begin}: each is a draw of its own inside the multi-draws. */
    int ranges;

    private Program current;
    private int previousProgram, previousVao, previousActive;
    private final int[] previous2d = new int[16], previousSampler = new int[16];

    /**
     * Queues the groups of a column's faces in a mask (bit per group), as few ranges as they make
     * in the order they are stored: an empty group between two wanted ones joins them. Each range
     * is a draw of its own in the multi-draw, and those cost the driver and the GPU more than the
     * faces in them at far terrain's sizes.
     */
    void add(Allocation allocation, int groups) {
        Arena arena = allocation.arena;
        if (SPLIT_RANGES) {
            for (int group = 0; group < FarMesher.GROUPS; group++) {
                int size = allocation.counts[group];
                if ((groups & 1 << group) != 0 && size > 0) arena.queue(allocation.firsts[group], size);
            }
            return;
        }
        // Each group starts where the ones stored before it end (see #upload): worked out here rather
        // than read from the allocation's firsts, an object of its own for every column.
        int first = -1, count = 0, at = allocation.start;
        int[] counts = allocation.counts;
        for (int group : FarMesher.STORED) {
            int size = counts[group];
            if ((groups & 1 << group) != 0 || size == 0 && first >= 0) {
                if (first < 0) first = at;
                count += size;
            } else if (first >= 0) {
                if (count > 0) arena.queue(first, count);
                first = -1;
                count = 0;
            }
            at += size;
        }
        if (first >= 0 && count > 0) arena.queue(first, count);
    }

    /**
     * The same for faces whose counts per group sit in a table, in the order the groups are stored
     * (see {@link FarMesher#STORED}), from {@code at}: the pick keeps them so for the columns it
     * draws (see FarRenderer#info), and queueing a column then reaches no objects of its own.
     */
    void add(Arena arena, int start, int[] stored, int at, int groups) {
        if (SPLIT_RANGES) {
            int[] firsts = new int[FarMesher.GROUPS], sizes = new int[FarMesher.GROUPS];
            for (int k = 0, first = start; k < FarMesher.GROUPS; first += stored[at + k], k++) {
                firsts[FarMesher.STORED[k]] = first;
                sizes[FarMesher.STORED[k]] = stored[at + k];
            }
            for (int group = 0; group < FarMesher.GROUPS; group++) {
                if ((groups & 1 << group) != 0 && sizes[group] > 0) arena.queue(firsts[group], sizes[group]);
            }
            return;
        }
        int first = -1, count = 0, from = start;
        for (int k = 0; k < FarMesher.GROUPS; k++) {
            int size = stored[at + k];
            if ((groups & 1 << FarMesher.STORED[k]) != 0 || size == 0 && first >= 0) {
                if (first < 0) first = from;
                count += size;
            } else if (first >= 0) {
                if (count > 0) arena.queue(first, count);
                first = -1;
                count = 0;
            }
            from += size;
        }
        if (first >= 0 && count > 0) arena.queue(first, count);
    }

    /** Draws everything queued, ends any recording, and puts GL back as it was. */
    void end() {
        flush();
        packDone();
        recording = null;
        for (int unit : new int[] {QUAD_UNIT, LOOK_UNIT, COLUMN_UNIT}) bindBuffer(unit, 0);
        restore2d(ATLAS_UNIT);
        restore2d(LIGHT_UNIT);
        if (ground) restore2d(BLOCKS_UNIT);
        GlStateManager._activeTexture(previousActive);
        GL30C.glBindVertexArray(previousVao);
        Gl.invalidate();
        GlStateManager._glUseProgram(previousProgram);
        current = null;
    }

    /** Draws everything queued, one multi-draw per buffer. */
    private void flush() {
        for (Arena arena : arenas) {
            if (arena.draws == 0) continue;
            if (recording != null) keep(recording, arena);
            GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + QUAD_UNIT);
            GL11C.glBindTexture(GL31C.GL_TEXTURE_BUFFER, arena.buffer.texture);
            GlStateManager._activeTexture(previousActive);
            arena.draw();
            ranges += arena.draws;
            arena.clearDraws();
        }
    }

    /** The fade whose program draws what is queued now. */
    private int drawingFade;
    /** Where what is drawn now is recorded, until {@link #end}; null when nothing is. */
    @Nullable private Recording recording;

    /**
     * What a pass drew, multi-draw by multi-draw, with the fade each was drawn with, for drawing it
     * again (see {@link #play}), and what the caller drew it for (see {@link #drew}).
     */
    static final class Recording {
        private final List<Kept> draws = new ArrayList<>();
        private int count;
        private int pick = -1;
        private long setting;

        /** Notes what the pass now recorded was drawn for: the caller's pick and setting. */
        void drew(int pick, long setting) {
            this.pick = pick;
            this.setting = setting;
        }

        /** Whether this holds a whole pass drawn for this pick and setting. */
        boolean holds(int pick, long setting) { return pick != -1 && this.pick == pick && this.setting == setting; }

        void close() {
            draws.clear();
            count = 0;
            pick = -1;
        }
    }

    private static final class Kept {
        Arena arena;
        int fade, draws;
        int[] firsts = new int[256], counts = new int[256];
    }

    /** Records what is drawn from now until {@link #end}, in place of what the recording held. */
    void record(Recording recording) {
        recording.count = 0;
        recording.pick = -1;
        this.recording = recording;
    }

    private void keep(Recording recording, Arena arena) {
        if (recording.count == recording.draws.size()) recording.draws.add(new Kept());
        Kept draw = recording.draws.get(recording.count++);
        if (draw.firsts.length < arena.draws) {
            draw.firsts = new int[arena.draws];
            draw.counts = new int[arena.draws];
        }
        System.arraycopy(arena.firsts, 0, draw.firsts, 0, arena.draws);
        System.arraycopy(arena.counts, 0, draw.counts, 0, arena.draws);
        draw.arena = arena;
        draw.fade = drawingFade;
        draw.draws = arena.draws;
    }

    /**
     * After {@link #begin}: draws what a recording holds, switching fades where it did, then ends as
     * {@link #end} does. False, drawing nothing, when it holds nothing (the caller then queues the
     * columns itself). The recording stays, to be drawn again.
     */
    boolean play(Recording recording) {
        if (recording.count == 0) return false;
        for (int i = 0; i < recording.count; i++) {
            Kept draw = recording.draws.get(i);
            if (draw.fade != drawingFade) fade(draw.fade);
            Arena arena = draw.arena;
            arena.clearDraws();
            if (arena.firsts.length < draw.draws) {
                arena.firsts = new int[draw.draws];
                arena.counts = new int[draw.draws];
            }
            System.arraycopy(draw.firsts, 0, arena.firsts, 0, draw.draws);
            System.arraycopy(draw.counts, 0, arena.counts, 0, draw.draws);
            arena.draws = draw.draws;
            flush();
        }
        end();
        return true;
    }

    private void bind2d(int unit, int texture, int sampler) {
        GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + unit);
        previous2d[unit] = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        GlStateManager._bindTexture(texture);
        // The game's passes leave their sampler objects on the units.
        previousSampler[unit] = GL11C.glGetInteger(GL33C.GL_SAMPLER_BINDING);
        GL33C.glBindSampler(unit, sampler);
    }

    private void restore2d(int unit) {
        GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + unit);
        GlStateManager._bindTexture(previous2d[unit]);
        GL33C.glBindSampler(unit, previousSampler[unit]);
    }

    private static void bindBuffer(int unit, int texture) {
        GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + unit);
        GL11C.glBindTexture(GL31C.GL_TEXTURE_BUFFER, texture);
    }

    private void uploadLooks(FarLooks source) {
        // After a rebind every look's pack block id may differ, so all of them go up again. One that
        // lands while this copies leaves looksRebinds behind, and the next frame uploads them all.
        int rebinds = source.rebinds(), from = rebinds == looksRebinds ? looksUploaded : 0;
        int count = source.count();
        looksRebinds = rebinds;
        if (count == from) return;
        looks.ensure(count * 2);
        looks.upload(from * 2, source.copy(from, count));
        looksUploaded = count;
    }

    private FarLooks lookSource;

    void looks(FarLooks source) { lookSource = source; }

    private void uploadLooks() { if (lookSource != null) uploadLooks(lookSource); }

    // Programs -----------------------------------------------------------------------------------

    /** Draws through this pack code until set otherwise, or with null without a pack. */
    void pack(@Nullable FarPack.Patch patch) {
        Object pipeline = patch == null ? null : FarIris.pipelineKey();
        if (patch != null && (patch != pack && pack != null || pipeline != packPipeline && packPipeline != null)) closePack();
        pack = patch;
        if (patch != null) packPipeline = pipeline;
    }

    private void closePack() {
        for (int i = 0; i < packed.length; i++) {
            if (packUniforms[i] != null) packUniforms[i].close();
            if (packed[i] != null) packed[i].close();
            packUniforms[i] = null;
            packed[i] = null;
            packedFailed[i] = false;
        }
        pack = null;
        packPipeline = null;
    }

    @Nullable private Program packProgram(int fade) {
        if (packed[fade] == null && !packedFailed[fade]) {
            String header = version + FarShaders.fade(fade);
            try {
                packed[fade] = Program.link(header + FarIris.jitter(pack.taaOffset()) + FarShaders.VERTEX,
                        FarShaders.packFragment(header, pack.fragment(), pack.drawBuffers().size()), "far terrain with the shader pack's Voxy code");
                packUniforms[fade] = FarIris.Uniforms.create(packed[fade].id);
            } catch (RuntimeException failure) {
                packedFailed[fade] = true;
                Cubic.LOGGER.warn("Far terrain's shader pack program failed to build", failure);
                if (fade == NO_FADE) FarIris.failed(pack);
            }
        }
        return packed[fade];
    }

    @Nullable FarPack.Patch packed() { return pack; }

    private void packDone() {
        if (applied != null) applied.done();
        applied = null;
    }

    @Nullable private Program program(int fade) {
        if (pack != null) return packProgram(fade);
        if (ground) return groundProgram(fade);
        if (vanilla[fade] == null && !vanillaFailed[fade]) {
            String header = version + FarShaders.fade(fade);
            try { vanilla[fade] = Program.link(header + FarShaders.VERTEX, header + FarShaders.FRAGMENT, "far terrain"); }
            catch (IllegalStateException failure) {
                vanillaFailed[fade] = true;
                if (fade == NO_FADE) Cubic.LOGGER.error("Far terrain shader failed to build; far terrain is off", failure);
                else Cubic.LOGGER.warn("Far terrain's fade between levels failed to build; levels meet without it", failure);
            }
        }
        return vanilla[fade];
    }

    /** The vanilla program drawing only where the game drew none of its blocks (see {@link FarShaders#GROUND}). */
    @Nullable private Program groundProgram(int fade) {
        if (vanillaGround[fade] == null && !vanillaGroundFailed[fade]) {
            String header = version + FarShaders.GROUND + FarShaders.fade(fade);
            try { vanillaGround[fade] = Program.link(header + FarShaders.VERTEX, header + FarShaders.FRAGMENT, "far terrain under the game's blocks"); }
            catch (IllegalStateException failure) {
                vanillaGroundFailed[fade] = true;
                if (fade == NO_FADE) Cubic.LOGGER.warn("Far terrain that leaves the game's blocks alone failed to build; it may cover them while they load", failure);
            }
        }
        return vanillaGround[fade];
    }

    void close() {
        RenderSystem.assertOnRenderThread();
        for (Arena arena : arenas) arena.close();
        arenas.clear();
        columns.close();
        for (Leaving left : leaving) GL32C.glDeleteSync(left.fence);
        leaving.clear();
        freed.clear();
        looks.close();
        closePack();
        for (Program[] programs : new Program[][] {vanilla, vanillaGround})
            for (Program program : programs) if (program != null) program.close();
        GL33C.glDeleteSamplers(atlasSampler);
        GL33C.glDeleteSamplers(lightSampler);
        GL30C.glDeleteVertexArrays(vao);
        if (indices != 0) GL15C.glDeleteBuffers(indices);
    }

    /** A linked program and its uniform locations. */
    private static final class Program {
        final int id;
        private final Map<String, Integer> locations = new java.util.HashMap<>();
        private Program(int id) { this.id = id; }

        int location(String name) { return locations.computeIfAbsent(name, key -> GL20C.glGetUniformLocation(id, key)); }

        static Program link(String vertexSource, String fragmentSource, String name) {
            return new Program(GlShaders.link(vertexSource, fragmentSource, name));
        }

        void close() {
            GL20C.glDeleteProgram(id);
        }
    }

    /**
     * A GL buffer seen by shaders as a buffer texture of 16-byte texels, with a copy of its contents
     * kept here: it grows by uploading that copy into a bigger buffer. Copying on the GPU with
     * glCopyBufferSubData did nothing on Apple's OpenGL ("gldCopyBufferSubData: NEEDS
     * IMPLEMENTATION" in the log), so once the column table outgrew its first size every far column
     * read zeros or junk for its place and scale and drew as stretched, slanted sheets.
     */
    private static final class TextureBuffer {
        /** Whether what a buffer that grows holds has changed since the GPU was given it (see {@link #refresh}). */
        private boolean stale;
        final int format;
        int buffer, texture, capacity;
        /** What the buffer holds, for one that grows; null for a fixed-size one (the face arenas). */
        @Nullable private int[] contents;

        TextureBuffer(int format, int capacity, boolean grows) {
            this.format = format;
            this.capacity = capacity;
            if (grows) contents = new int[capacity * 4];
            buffer = GL15C.glGenBuffers();
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, buffer);
            GL15C.glBufferData(GL31C.GL_COPY_WRITE_BUFFER, capacity * 16L, GL15C.GL_DYNAMIC_DRAW);
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
            texture = GL11C.glGenTextures();
            attach();
        }

        private void attach() {
            int active = Gl.activeTexture();
            GlStateManager._activeTexture(GL13C.GL_TEXTURE0 + QUAD_UNIT);
            GL11C.glBindTexture(GL31C.GL_TEXTURE_BUFFER, texture);
            GL31C.glTexBuffer(GL31C.GL_TEXTURE_BUFFER, format, buffer);
            GL11C.glBindTexture(GL31C.GL_TEXTURE_BUFFER, 0);
            GlStateManager._activeTexture(active);
        }

        void ensure(int texels) {
            if (texels <= capacity) return;
            if (contents == null) throw new IllegalStateException("A fixed-size far buffer cannot grow");
            int grown = Math.max(texels, capacity * 2);
            contents = Arrays.copyOf(contents, grown * 4);
            int bigger = GL15C.glGenBuffers();
            IntBuffer ints = MemoryUtil.memAllocInt(contents.length);
            try {
                ints.put(contents).flip();
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, bigger);
                GL15C.glBufferData(GL31C.GL_COPY_WRITE_BUFFER, ints, GL15C.GL_DYNAMIC_DRAW);
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
            } finally {
                MemoryUtil.memFree(ints);
            }
            GL15C.glDeleteBuffers(buffer);
            buffer = bigger;
            capacity = grown;
            attach();
        }

        /** A copy of one texel's ints, of a buffer that grows. */
        int[] texel(int texel) { return Arrays.copyOfRange(contents, texel * 4, texel * 4 + 4); }

        /** Writes ints starting at a texel. */
        void upload(int texel, int[] data) {
            if (NO_WAITS && contents != null) {
                System.arraycopy(data, 0, contents, texel * 4, data.length);
                stale = true;
                return;
            }
            IntBuffer ints = MemoryUtil.memAllocInt(data.length);
            try {
                ints.put(data).flip();
                if (contents != null) System.arraycopy(data, 0, contents, texel * 4, data.length);
                write(texel, ints);
            } finally {
                MemoryUtil.memFree(ints);
            }
        }

        /**
         * Writes faces no draw still running reads: a range is handed out again only once the GPU is
         * done with the frames that drew it (see {@link FarGpu#frame}), so the driver need not wait for them.
         */
        private void write(int texel, IntBuffer ints) {
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, buffer);
            ByteBuffer mapped = NO_WAITS && contents == null ? GL30C.glMapBufferRange(GL31C.GL_COPY_WRITE_BUFFER, texel * 16L, ints.remaining() * 4L,
                    GL30C.GL_MAP_WRITE_BIT | GL30C.GL_MAP_INVALIDATE_RANGE_BIT | GL30C.GL_MAP_UNSYNCHRONIZED_BIT) : null;
            boolean written = false;
            if (mapped != null) {
                MemoryUtil.memCopy(MemoryUtil.memAddress(ints), MemoryUtil.memAddress(mapped), ints.remaining() * 4L);
                // False when the driver lost what was written, which it then has to be given again.
                written = GL15C.glUnmapBuffer(GL31C.GL_COPY_WRITE_BUFFER);
            }
            if (!written) GL15C.glBufferSubData(GL31C.GL_COPY_WRITE_BUFFER, texel * 16L, ints);
            GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
        }

        /**
         * Gives the GPU all a buffer that grows holds, if it has changed, before a draw. As new storage:
         * changing a few texels in place made the driver wait until the frame before was done with them,
         * 12 to 24 ms at a time on Apple's OpenGL, and the whole table is only some hundred kilobytes.
         */
        void refresh() {
            if (!stale) return;
            stale = false;
            IntBuffer ints = MemoryUtil.memAllocInt(contents.length);
            try {
                ints.put(contents).flip();
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, buffer);
                GL15C.glBufferData(GL31C.GL_COPY_WRITE_BUFFER, ints, GL15C.GL_STREAM_DRAW);
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
            } finally {
                MemoryUtil.memFree(ints);
            }
            attach();
        }

        /** Uploads texels first up to end from what a buffer that grows holds. */
        void uploadRange(int first, int end) {
            if (NO_WAITS) { stale = true; return; }
            IntBuffer ints = MemoryUtil.memAllocInt((end - first) * 4);
            try {
                ints.put(contents, first * 4, (end - first) * 4).flip();
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, buffer);
                GL15C.glBufferSubData(GL31C.GL_COPY_WRITE_BUFFER, first * 16L, ints);
                GL15C.glBindBuffer(GL31C.GL_COPY_WRITE_BUFFER, 0);
            } finally {
                MemoryUtil.memFree(ints);
            }
        }

        void close() {
            GL11C.glDeleteTextures(texture);
            GL15C.glDeleteBuffers(buffer);
        }
    }

    /** One buffer texture of faces, with indexed free ranges and its queued draws. */
    static final class Arena {
        final TextureBuffer buffer;
        private final FarArenaRanges free;
        /**
         * Queued ranges: first face and face count. Plain arrays: a direct buffer checked its bounds and memory session on
         * every one of the many reads and writes a frame.
         */
        int[] firsts = new int[1024], counts = new int[1024];
        /** The same ranges as the multi-draw takes them: corner counts, and where each range starts. */
        private IntBuffer drawCounts = MemoryUtil.memAllocInt(1024), drawStarts = MemoryUtil.memAllocInt(1024);
        private PointerBuffer offsets = MemoryUtil.memAllocPointer(1024);
        int draws;

        Arena(int quads) {
            buffer = new TextureBuffer(GL30C.GL_RGBA32UI, quads, false);
            free = new FarArenaRanges(quads, INDEXED_ALLOCATOR);
        }

        @Nullable FarArenaRanges.Allocation allocate(int size) { return free.allocate(size); }

        void release(FarArenaRanges.Allocation range) { free.release(range); }

        void clearDraws() { draws = 0; }

        /** Queues a range of faces. */
        void queue(int first, int count) {
            // Right after the last range, as the next column's faces often are: one longer range.
            if (!SPLIT_RANGES && draws > 0 && firsts[draws - 1] + counts[draws - 1] == first
                    && (!INDEXED || counts[draws - 1] + count <= INDEX_QUADS)) {
                counts[draws - 1] += count;
                return;
            }
            // An indexed range reaches only as far as the quad indices do.
            while (INDEXED && count > INDEX_QUADS) {
                queue(first, INDEX_QUADS);
                first += INDEX_QUADS;
                count -= INDEX_QUADS;
            }
            if (draws == firsts.length) {
                firsts = java.util.Arrays.copyOf(firsts, draws * 2);
                counts = java.util.Arrays.copyOf(counts, draws * 2);
            }
            firsts[draws] = first;
            counts[draws] = count;
            draws++;
        }

        /** Draws the queued ranges in one multi-draw, with the far program and this arena's faces bound. */
        void draw() {
            if (drawCounts.capacity() < draws) {
                drawCounts = MemoryUtil.memRealloc(drawCounts, firsts.length);
                drawStarts = MemoryUtil.memRealloc(drawStarts, firsts.length);
                offsets = MemoryUtil.memRealloc(offsets, firsts.length);
            }
            drawCounts.clear().limit(draws);
            drawStarts.clear().limit(draws);
            for (int i = 0; i < draws; i++) {
                drawCounts.put(i, counts[i] * 6);
                // Indexed, a range's corners count from its first face's (gl_VertexID adds the base); else its six per face.
                drawStarts.put(i, INDEXED ? firsts[i] * 4 : firsts[i] * 6);
            }
            if (INDEXED) {
                offsets.clear().limit(draws);
                for (int i = 0; i < draws; i++) offsets.put(i, 0L);
                GL32C.glMultiDrawElementsBaseVertex(GL11C.GL_TRIANGLES, drawCounts, GL11C.GL_UNSIGNED_INT, offsets, drawStarts);
            }
            else GL14C.glMultiDrawArrays(GL11C.GL_TRIANGLES, drawStarts, drawCounts);
        }

        void close() {
            buffer.close();
            MemoryUtil.memFree(drawCounts);
            MemoryUtil.memFree(drawStarts);
            MemoryUtil.memFree(offsets);
        }
    }
}
