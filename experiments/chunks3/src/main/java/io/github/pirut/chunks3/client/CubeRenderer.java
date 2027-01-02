package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.system.MemoryUtil;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.util.OptionalDouble;
import java.util.Optional;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayerGroup;
import net.minecraft.client.renderer.texture.TextureAtlas;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.pirut.chunks3.util.NamedThreads;
import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeKey;
import io.github.pirut.chunks3.Cubic;
import io.github.pirut.chunks3.Timings;
import io.github.pirut.chunks3.ViewOrder;
import io.github.pirut.chunks3.platform.ClientPlatform;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Compiles client cubes into vanilla block-format vertex buffers off thread and draws them with
 * the vanilla terrain shaders, the way LevelRenderer draws its own sections.
 */
public final class CubeRenderer {
    private static final int THREAD_COUNT = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 2));
    private static final ExecutorService POOL = Executors.newFixedThreadPool(THREAD_COUNT,
            NamedThreads.numbered("Cube mesher", Thread.NORM_PRIORITY - 1));
    private static final int MIN_IN_FLIGHT = 48, MAX_IN_FLIGHT = 512, MIN_UPLOADS_PER_FRAME = 48, NEIGHBOUR_WAIT_TICKS = 20;
    /** About how long one mesh takes a worker, to keep the workers busy for a whole frame. */
    private static final long MESH_NANOS = 5_000_000L;

    private final ClientCubeWorld world;
    private final Long2ObjectOpenHashMap<Mesh> meshes = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<byte[]> light = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet dirty = new LongOpenHashSet();
    private final Long2IntOpenHashMap dirtySince = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap versions = new Long2IntOpenHashMap();
    private final OpenSky skies;
    private final LongOpenHashSet building = new LongOpenHashSet();
    /** Cubes whose current contents have a mesh (or need none), so far terrain can leave them out. */
    private final LongOpenHashSet compiled = new LongOpenHashSet();
    private final OwnedResultQueue<CubeMesher.Built> built = new OwnedResultQueue<>(CubeMesher.Built::free);
    /**
     * Meshes of cubes the server has taken back, still drawn until the far terrain under them has
     * filled the hole it left for them, and the tick each must go by at the latest. Dropped at
     * once, a camera climbing out of the band of loaded cubes saw the whole ground beneath it vanish
     * until the far columns there had remeshed.
     */
    private final Long2ObjectOpenHashMap<Mesh> retiring = new Long2ObjectOpenHashMap<>();
    private final Long2IntOpenHashMap retireBy = new Long2IntOpenHashMap();
    private static final int RETIRE_TICKS = 100;
    private final List<Mesh> visible = new ArrayList<>();
    private final CubePages pages = new CubePages();
    private final TrackMeshes tracks = new TrackMeshes(pages);
    private final CubeSight sight = new CubeSight();
    private final CubeSight.Walk seen = sight.new Walk(), lit = sight.new Walk();
    private int inFrustum, castersInFrustum, casterCount;
    private int ticks, drawnFrame = -1, frame;
    /** The level passes (see {@link LevelPasses}) this renderer last culled for, and drew the translucent layers in. */
    private int culledPass = -1, translucentPass = -1;
    /** How long the last frame took, so meshing and uploads keep pace however low the frame rate goes. */
    private long frameStart = System.nanoTime(), frameNanos = 16_000_000L;
    private boolean closed;

    static final class Mesh {
        final long key;
        final int x, y, z;
        final AABB box;
        final CubeBuffer[] buffers = new CubeBuffer[CubeMesher.LAYERS.size()];
        double distance;
        boolean leaves, farLeaves;
        List<TextureAtlasSprite> moving = MovingTextures.NONE;
        Mesh(long key) {
            this.key = key; x = CubeKey.x(key) << 4; y = CubeKey.y(key) << 4; z = CubeKey.z(key) << 4;
            box = new AABB(x, y, z, x + 16, y + 16, z + 16);
        }
        /** Something else drawn with the cubes, its vertices counting from a block: see {@link TrackMeshes}. */
        Mesh(BlockPos from, AABB box) { key = 0; x = from.getX(); y = from.getY(); z = from.getZ(); this.box = box; loose = true; }
        boolean loose;
        void close() { for (int i = 0; i < buffers.length; i++) if (buffers[i] != null) { buffers[i].close(); buffers[i] = null; } }
        boolean empty() { for (CubeBuffer buffer : buffers) if (buffer != null) return false; return true; }
    }

    CubeRenderer(ClientCubeWorld world) {
        this.world = world;
        this.skies = new OpenSky(world, this::lightChanged);
    }

    public int meshCount() { return meshes.size(); }
    /** Cube meshes in the most recently rendered view, including retained transition meshes. */
    public int visibleMeshCount() { return visible.size(); }
    public int pendingCount() { return dirty.size() + building.size(); }

    /** Meshes in view (within 60 degrees of where the player looks) and behind, to see how the view fills in. */
    public int[] meshesByView(Vec3 camera, float yaw) {
        double lookX = ViewOrder.lookX(yaw), lookZ = ViewOrder.lookZ(yaw);
        int cx = (int) Math.floor(camera.x) >> 4, cz = (int) Math.floor(camera.z) >> 4;
        int[] counts = new int[2];
        for (long key : meshes.keySet()) counts[ViewOrder.later(CubeKey.x(key) - cx, CubeKey.z(key) - cz, lookX, lookZ, 1.5) > 1.0 ? 1 : 0]++;
        return counts;
    }
    /** Cubes whose current contents are drawn here; read only. */
    LongOpenHashSet compiledCubes() { return compiled; }

    /** Whether every cube about a block is here and drawn as it now is, so that a loading screen can go. */
    public boolean drawnAround(BlockPos pos, int wide, int high) {
        int cx = pos.getX() >> 4, cy = pos.getY() >> 4, cz = pos.getZ() >> 4;
        for (int dy = -high; dy <= high; dy++) for (int dz = -wide; dz <= wide; dz++) for (int dx = -wide; dx <= wide; dx++)
            if (!compiled.contains(CubeKey.pack(cx + dx, cy + dy, cz + dz))) return false;
        return true;
    }

    /** Counts up whenever a cube is compiled again or stops being drawn, so far terrain re-masks only then. */
    int compiledVersion() { return compiledVersion; }

    private int compiledVersion;

    // Dirty tracking -----------------------------------------------------------------------------

    private void markDirty(long key) {
        if (world.cube(key) == null) return;
        if (dirty.add(key)) dirtySince.put(key, ticks);
        versions.addTo(key, 1);
    }

    private void markAround(int cx, int cy, int cz, boolean all) {
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            if (!all && Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1) continue;
            markDirty(CubeKey.pack(cx + dx, cy + dy, cz + dz));
        }
    }

    void cubeArrived(long key) {
        skies.stale(CubeKey.x(key), CubeKey.z(key));
        markAround(CubeKey.x(key), CubeKey.y(key), CubeKey.z(key), false);
    }

    void drop(long key) {
        dirty.remove(key);
        dirtySince.remove(key);
        versions.remove(key);
        light.remove(key);
        compiled.remove(key);
        sight.put(key, CubeSight.OPEN);
        compiledVersion++;
        Mesh mesh = meshes.remove(key);
        if (mesh == null) return;
        Mesh older = retiring.put(key, mesh);
        if (older != null) older.close();
        retireBy.put(key, ticks + RETIRE_TICKS);
    }

    /** Stops drawing a dropped cube's mesh once far terrain covers its place, or once it has waited long enough. */
    private void retire() {
        if (retiring.isEmpty()) return;
        FarRenderer far = world.far();
        for (var it = retiring.long2ObjectEntrySet().fastIterator(); it.hasNext(); ) {
            var entry = it.next();
            long key = entry.getLongKey();
            if (ticks <= retireBy.get(key) && far != null && far.holeFor(key)) continue;
            entry.getValue().close();
            it.remove();
            retireBy.remove(key);
        }
    }

    /** A cube is drawn again: its old mesh, if still retiring, goes. */
    private void unretire(long key) {
        Mesh mesh = retiring.remove(key);
        if (mesh == null) return;
        mesh.close();
        retireBy.remove(key);
    }

    void blockChanged(BlockPos pos, BlockState old, BlockState state) {
        int cx = pos.getX() >> 4, cy = pos.getY() >> 4, cz = pos.getZ() >> 4;
        boolean lighting = old.getLightEmission() != state.getLightEmission()
                || old.getLightDampening() != state.getLightDampening();
        skies.stale(cx, cz);
        if (lighting) { markAround(cx, cy, cz, true); return; }
        markDirty(CubeKey.pack(cx, cy, cz));
        int lx = pos.getX() & 15, ly = pos.getY() & 15, lz = pos.getZ() & 15;
        if (lx == 0) markDirty(CubeKey.pack(cx - 1, cy, cz)); else if (lx == 15) markDirty(CubeKey.pack(cx + 1, cy, cz));
        if (ly == 0) markDirty(CubeKey.pack(cx, cy - 1, cz)); else if (ly == 15) markDirty(CubeKey.pack(cx, cy + 1, cz));
        if (lz == 0) markDirty(CubeKey.pack(cx, cy, cz - 1)); else if (lz == 15) markDirty(CubeKey.pack(cx, cy, cz + 1));
    }

    /** Meshes a cube again though its blocks are the same, as for a model that draws by distance. */
    public void refresh(int cx, int cy, int cz) { markDirty(CubeKey.pack(cx, cy, cz)); }

    void topsChanged(int cubeX, int cubeZ, int[] old, int[] now) {
        skies.stale(cubeX, cubeZ);
        lightChanged(cubeX, cubeZ, old, now);
    }

    private void lightChanged(int cubeX, int cubeZ, int[] old, int[] now) {
        if (old == null) { firstTops(cubeX, cubeZ); return; }
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i = 0; i < 256; i++) {
            if (old[i] == now[i]) continue;
            low = Math.min(low, Math.min(old[i], now[i]));
            high = Math.max(high, Math.max(old[i], now[i]));
        }
        if (low > high) return;
        for (int cy = (low >> 4) - 1; cy <= (high >> 4) + 1; cy++) {
            for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) markDirty(CubeKey.pack(cubeX + dx, cy, cubeZ + dz));
        }
    }

    /**
     * A column's tops came for the first time. Cubes beside it meshed before then, as those with a neighbour slow to
     * come are, took it for open sky at every height, and under water that lit the bed beside it in pale squares that
     * stayed: they are meshed again. Only cubes meshed or meshing, in the band the player is sent.
     */
    private void firstTops(int cubeX, int cubeZ) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        int cy = player.getBlockY() >> 4, reach = Cubic.VERTICAL_RADIUS + 1;
        for (int y = cy - reach; y <= cy + reach; y++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            long key = CubeKey.pack(cubeX + dx, y, cubeZ + dz);
            if (light.containsKey(key) || building.contains(key)) markDirty(key);
        }
    }

    /** Light the last compile computed for this position, or -1 when its cube is not lit yet. */
    int light(BlockPos pos, LightLayer layer) {
        byte[] values = light.get(CubeKey.ofBlock(pos));
        if (values == null) return -1;
        int packed = values[(pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | (pos.getX() & 15)];
        return layer == LightLayer.SKY ? packed >> 4 & 15 : packed & 15;
    }

    // Scheduling ---------------------------------------------------------------------------------

    public void tick() {
        ticks++;
        retire();
        skies.tick(ticks);
        if (FarLeaves.FROM > 0 && ticks % 5 == 0) {
            Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
            for (Mesh mesh : meshes.values()) {
                if (mesh.leaves && FarLeaves.stale(mesh.farLeaves, mesh.x >> 4, mesh.y >> 4, mesh.z >> 4, camera)) markDirty(mesh.key);
            }
        }
    }

    private boolean neighboursReady(long key) {
        int x = CubeKey.x(key), y = CubeKey.y(key), z = CubeKey.z(key);
        return world.cube(CubeKey.pack(x + 1, y, z)) != null && world.cube(CubeKey.pack(x - 1, y, z)) != null
                && world.cube(CubeKey.pack(x, y + 1, z)) != null && world.cube(CubeKey.pack(x, y - 1, z)) != null
                && world.cube(CubeKey.pack(x, y, z + 1)) != null && world.cube(CubeKey.pack(x, y, z - 1)) != null;
    }

    private void schedule(Vec3 camera, float yaw) {
        int limit = inFlight();
        if (dirty.isEmpty()) return;
        double lookX = ViewOrder.lookX(yaw), lookZ = ViewOrder.lookZ(yaw);
        int cx = (int) Math.floor(camera.x) >> 4, cy = (int) Math.floor(camera.y) >> 4, cz = (int) Math.floor(camera.z) >> 4;
        LongArrayList ready = new LongArrayList(), order = new LongArrayList();
        for (LongIterator it = dirty.iterator(); it.hasNext(); ) {
            long key = it.nextLong();
            if (building.contains(key)) continue;
            Cube cube = world.cube(key);
            if (cube == null) { it.remove(); dirtySince.remove(key); continue; }
            // Air needs no worker, so it never waits its turn: high in the sky every cube is air,
            // and a per-frame cap on them all held back the ground cubes behind thousands of them.
            if (cube.isEmpty()) { it.remove(); dirtySince.remove(key); compileEmpty(key); continue; }
            if (!neighboursReady(key) && ticks - dirtySince.get(key) < NEIGHBOUR_WAIT_TICKS) continue;
            long dx = CubeKey.x(key) - cx, dy = CubeKey.y(key) - cy, dz = CubeKey.z(key) - cz, distance = dx * dx + dy * dy * 2 + dz * dz;
            // Cubes out of view count as further off, so the view fills in first.
            if (ViewOrder.ON) {
                double later = ViewOrder.later(dx, dz, lookX, lookZ, 1.5);
                distance = (long) (distance * later * later);
            }
            // Distance in the high bits and the index below, so one primitive sort orders them.
            order.add(Math.min(distance, 1L << 40) << 22 | ready.size());
            ready.add(key);
        }
        int count = Math.min(ready.size(), limit - building.size());
        if (count <= 0) return;
        // Nearest first, counting the view; the picks can be hundreds.
        long[] sorted = order.toLongArray();
        if (count < sorted.length) Arrays.sort(sorted);
        for (int i = 0; i < count; i++) submit(ready.getLong((int) (sorted[i] & ((1 << 22) - 1))), camera);
    }

    private void compileEmpty(long key) {
        unretire(key);
        Mesh mesh = meshes.remove(key);
        if (mesh != null) mesh.close();
        light.remove(key);
        sight.put(key, CubeSight.OPEN);
        compiled.add(key);
        compiledVersion++;
    }

    @SuppressWarnings("unchecked")
    private void submit(long key, Vec3 camera) {
        Cube center = world.cube(key);
        int[][] skies = new int[9][];
        // First, as a column found to have changed marks the cubes around it dirty, this one too.
        if (center != null && !center.isEmpty()) for (int i = 0; i < 9; i++) skies[i] = this.skies.column(center.x + i % 3 - 1, center.z + i / 3 - 1);
        dirty.remove(key);
        dirtySince.remove(key);
        if (center == null) return;
        int x = center.x, y = center.y, z = center.z;
        if (center.isEmpty()) { compileEmpty(key); return; }
        PalettedContainer<BlockState>[] states = new PalettedContainer[27];
        PalettedContainerRO<Holder<Biome>>[] biomes = new PalettedContainerRO[27];
        for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            Cube cube = world.cube(CubeKey.pack(x + dx, y + dy, z + dz));
            int i = (dy + 1) * 9 + (dz + 1) * 3 + (dx + 1);
            if (cube == null) continue;
            states[i] = cube.section.getStates().copy();
            biomes[i] = cube.section.getBiomes();
        }
        int[][] tops = new int[9][];
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
            int[] column = world.columnTops(x + dx, z + dz);
            tops[(dz + 1) * 3 + (dx + 1)] = column == null ? null : column.clone();
        }
        carryOn(tops);
        carryOn(skies);
        int version = versions.get(key);
        CubeMesher.Snapshot snapshot = new CubeMesher.Snapshot(key, version, x, y, z, states, biomes, tops, skies,
                (float) camera.x, (float) camera.y, (float) camera.z,
                world.client().cardinalLighting(), Minecraft.getInstance().options.ambientOcclusion().get(),
                Minecraft.getInstance().options.cutoutLeaves().get(), FarLeaves.light(x, y, z, camera),
                center.blockEntities().isEmpty() ? Map.of() : new HashMap<>(center.blockEntities()), shaderIds);
        building.add(key);
        POOL.execute(() -> {
            if (built.isClosed()) return;
            long start = System.nanoTime();
            try {
                built.add(CubeMesher.build(snapshot));
                Timings.CUBE_MESH.since(start);
            }
            catch (Throwable failure) {
                Cubic.LOGGER.error("Cube mesh build failed for {}", CubeKey.toString(key), failure);
                built.add(new CubeMesher.Built(key, -1, List.of(), null, false, false, MovingTextures.NONE, CubeSight.OPEN));
            }
        });
    }

    /**
     * Past the edge of the loaded cubes the ground carries on at the height it has here. Read as open sky, daylight came
     * in sideways there and lit lake beds in a pale band around the player.
     */
    private static void carryOn(int[][] tops) {
        int[] own = tops[4];
        if (own != null) for (int i = 0; i < 9; i++) {
            if (tops[i] != null) continue;
            int[] column = new int[256];
            for (int c = 0; c < 256; c++) {
                int cx = i % 3 == 0 ? 0 : i % 3 == 2 ? 15 : c & 15, cz = i / 3 == 0 ? 0 : i / 3 == 2 ? 15 : c >> 4;
                column[c] = own[cz << 4 | cx];
            }
            tops[i] = column;
        }
    }

    /** Uploads finished meshes: a few every frame, and more while an eighth of the last frame's time lasts. */
    private void upload() { upload(false); }

    private void upload(boolean all) {
        long deadline = System.nanoTime() + frameNanos / 8;
        for (int n = 0; all || n < MIN_UPLOADS_PER_FRAME || System.nanoTime() < deadline; n++) {
            CubeMesher.Built result = built.poll();
            if (result == null) return;
            building.remove(result.key());
            if (closed || world.cube(result.key()) == null || result.version() < 0) { result.free(); continue; }
            if (result.light() != null) light.put(result.key(), result.light());
            compiled.add(result.key());
            sight.put(result.key(), result.openings());
            compiledVersion++;
            unretire(result.key());
            Mesh mesh = meshes.get(result.key());
            if (mesh == null) { mesh = new Mesh(result.key()); meshes.put(result.key(), mesh); }
            mesh.leaves = result.leaves();
            mesh.farLeaves = result.farLeaves();
            mesh.moving = result.moving();
            boolean[] present = new boolean[mesh.buffers.length];
            for (CubeMesher.Layer layer : result.layers()) {
                CubeBuffer buffer = mesh.buffers[layer.index()];
                if (buffer == null) buffer = mesh.buffers[layer.index()] = new CubeBuffer(CubePages.ON && CubeMesher.LAYERS.get(layer.index()) != ChunkSectionLayer.TRANSLUCENT ? pages : null);
                buffer.upload(layer.mesh(), layer.extended(), mesh.x, mesh.y, mesh.z);
                buffer.casting = layer.casting();
                buffer.groups = layer.groups();
                layer.memory().close();
                MemoryUtil.memFree(layer.extended());
                present[layer.index()] = true;
            }
            for (int i = 0; i < present.length; i++) {
                if (!present[i] && mesh.buffers[i] != null) { mesh.buffers[i].close(); mesh.buffers[i] = null; }
            }
            if (mesh.empty()) meshes.remove(result.key());
        }
    }

    // Drawing ------------------------------------------------------------------------------------

    /**
     * Before the first layer: once a frame, uploads finished meshes and queues more; once each time
     * the level is drawn, culls for that pass's camera. A VR mod draws the level for each eye, and the
     * first eye's list left the other eye's edges empty and its nearest-first order wrong.
     */
    private void prepare(Camera camera, Frustum frustum) {
        Vec3 position = camera.position();
        if (drawnFrame != frame) {
            drawnFrame = frame;
            checkShaderPack();
            long start = System.nanoTime();
            upload();
            Timings.CUBE_UPLOAD.since(start);
            schedule(position, camera.yRot());
        }
        if (culledPass == LevelPasses.current()) return;
        culledPass = LevelPasses.current();
        visible.clear();
        hidden.clear();
        inFrustum = 0;
        // From inside a block, as a spectator can be, everything shows.
        if (!Minecraft.getInstance().smartCull || world.getBlockState(BlockPos.containing(position)).isSolidRender()) seen.everything();
        else seen.fromCamera(position, this::bounds);
        enclosed = ENCLOSED && Minecraft.getInstance().smartCull && light(BlockPos.containing(position), LightLayer.SKY) <= 0
                && !world.getBlockState(BlockPos.containing(position)).isSolidRender() && sight.enclosed(position, frustum, compiled);
        for (Mesh mesh : meshes.values()) see(mesh, frustum, position);
        for (Mesh mesh : retiring.values()) see(mesh, frustum, position);
        for (Mesh mesh : tracks.meshes()) see(mesh, frustum, position);
        visible.sort(Comparator.comparingDouble(mesh -> mesh.distance));
        for (Mesh mesh : visible) MovingTextures.show(mesh.moving);
        MovingTextures.show(MovingTextures.of(FAR_WATER)); // far terrain draws it whether or not a cube does
    }

    /**
     * Far terrain is left out where none of it can show, in caves and stations ({@code -Dchunks3.far.enclosed=false} draws it):
     * it costs the graphics chip as much there as in the open.
     */
    private static final boolean ENCLOSED = !"false".equals(System.getProperty("chunks3.far.enclosed"));
    private boolean enclosed;

    /** Whether the walls around the camera hide all far terrain in this pass. */
    boolean enclosed() { return enclosed; }

    private static final List<BlockState> FAR_WATER = List.of(Blocks.WATER.defaultBlockState());

    /** The pack's block ids the current meshes are made with; null without a shader pack. */
    private Object2IntMap<BlockState> shaderIds;

    /** A shader pack came, went or changed: every cube is meshed again, in the vertex format it now needs. */
    private void checkShaderPack() {
        Object2IntMap<BlockState> ids = NearShaders.ids();
        if (ids == shaderIds) return;
        shaderIds = ids;
        for (long key : compiled) markDirty(key);
        for (long key : building) markDirty(key);
    }

    /**
     * A shader pack's shadow map: the cubes inside Iris's shadow frustum, seen from the light. Not limited to what the
     * camera sees, since what lies outside the view still shades what is in it.
     */
    void drawShadow(boolean opaque, Camera camera) {
        long start = System.nanoTime();
        checkShaderPack();
        Frustum frustum = NearShaders.shadowFrustum();
        Vec3 position = camera.position();
        Matrix4f modelView = NearShaders.shadowModelView();
        // What no light gets to throws no shadow: under the ground that is nearly everything.
        lit.fromLight(modelView.m02(), modelView.m12(), modelView.m22(), this::bounds);
        List<Mesh> casters = new ArrayList<>();
        castersInFrustum = 0;
        unlit.clear();
        for (Mesh mesh : meshes.values()) cast(casters, mesh, frustum);
        for (Mesh mesh : retiring.values()) cast(casters, mesh, frustum);
        for (Mesh mesh : tracks.meshes()) cast(casters, mesh, frustum);
        casterCount = casters.size();
        for (int i = 0; i < CubeMesher.LAYERS.size(); i++) {
            if ((CubeMesher.LAYERS.get(i) == ChunkSectionLayer.TRANSLUCENT) != opaque) draw(casters, i, position, modelView, false, true);
        }
        Timings.CUBE_SHADOW.since(start);
        if (CHECK_SIGHT && opaque && frame % 10 == 0) checkSight("shadows", unlit, position, modelView, true);
    }

    private void cast(List<Mesh> casters, Mesh mesh, Frustum frustum) {
        if (!frustum.isVisible(mesh.box)) return;
        castersInFrustum++;
        if (mesh.loose || lit.found(mesh.x >> 4, mesh.y >> 4, mesh.z >> 4)) casters.add(mesh);
        else if (CHECK_SIGHT) unlit.add(mesh);
    }

    /** Cubes drawn of those in view, and the same for the shadow map. */
    public String sightInfo() {
        return visible.size() + " of " + inFrustum + " cubes in view" + (castersInFrustum == 0 ? "" : ", " + casterCount + " of " + castersInFrustum + " in shadows");
    }

    /** The lowest and highest cubes that are drawn. */
    private int[] bounds() {
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Mesh mesh : meshes.values()) {
            int x = mesh.x >> 4, y = mesh.y >> 4, z = mesh.z >> 4;
            box[0] = Math.min(box[0], x); box[1] = Math.min(box[1], y); box[2] = Math.min(box[2], z);
            box[3] = Math.max(box[3], x); box[4] = Math.max(box[4], y); box[5] = Math.max(box[5], z);
        }
        return box;
    }

    private void see(Mesh mesh, Frustum frustum, Vec3 position) {
        if (!frustum.isVisible(mesh.box)) return;
        inFrustum++;
        if (!mesh.loose && !seen.found(mesh.x >> 4, mesh.y >> 4, mesh.z >> 4)) {
            if (CHECK_SIGHT) hidden.add(mesh);
            return;
        }
        Vec3 middle = mesh.box.getCenter();
        double dx = middle.x - position.x, dy = middle.y - position.y, dz = middle.z - position.z;
        mesh.distance = dx * dx + dy * dy + dz * dz;
        visible.add(mesh);
    }

    /** For a flawless frame: uploads every finished mesh and starts more; returns how many are still being meshed. */
    int settle(Vec3 camera, float yaw) {
        upload(true);
        schedule(camera, yaw);
        return building.size();
    }

    public void beginFrame() {
        frame++;
        pages.frame();
        sight.frame();
        long now = System.nanoTime();
        frameNanos = Math.min(now - frameStart, 1_000_000_000L);
        frameStart = now;
    }

    /**
     * Meshes started per frame: enough to keep the workers busy until the next frame. A fixed 12
     * (then 48) meant a frame rate of 1 under a shader pack built 12 cubes a second.
     */
    private int inFlight() {
        long perFrame = frameNanos * THREAD_COUNT / MESH_NANOS;
        return (int) Math.clamp(perFrame, MIN_IN_FLIGHT, MAX_IN_FLIGHT);
    }

    public void drawOpaque(Camera camera, Frustum frustum, Matrix4f modelView, Matrix4f projection) {
        prepare(camera, frustum);
        long start = System.nanoTime();
        for (int i = 0; i < CubeMesher.LAYERS.size(); i++) {
            var type = CubeMesher.LAYERS.get(i);
            if (type == ChunkSectionLayer.TRANSLUCENT) continue;
            draw(visible, i, camera.position(), modelView, false, false);
        }
        Timings.CUBE_DRAW.since(start);
        if (CHECK_SIGHT && frame % 10 == 0) checkSight("view", hidden, camera.position(), modelView, false);
    }

    /**
     * Whether to count what the cubes left out would have shown (-Dchunks3.cubes.checkSight=true): after the rest they are drawn
     * against its depth, and the pixels that pass are logged. It waits for the GPU, so it is for tests only.
     */
    private static final boolean CHECK_SIGHT = Boolean.getBoolean("chunks3.cubes.checkSight");
    private final List<Mesh> hidden = new ArrayList<>(), unlit = new ArrayList<>();
    private int sightQuery;

    private void checkSight(String what, List<Mesh> others, Vec3 position, Matrix4f modelView, boolean shadow) {
        if (sightQuery == 0) sightQuery = GL15C.glGenQueries();
        GL15C.glBeginQuery(GL15C.GL_SAMPLES_PASSED, sightQuery);
        for (int i = 0; i < CubeMesher.LAYERS.size(); i++) {
            if (CubeMesher.LAYERS.get(i) != ChunkSectionLayer.TRANSLUCENT) draw(others, i, position, modelView, false, shadow);
        }
        GL15C.glEndQuery(GL15C.GL_SAMPLES_PASSED);
        Cubic.LOGGER.info("cube sight: {}: {}, {} pixels of the others would show, nearest solid block {} away", what, sightInfo(), GL15C.glGetQueryObjecti(sightQuery, GL15C.GL_QUERY_RESULT), solidNear(position));
        if (others.size() == 1 || GL15C.glGetQueryObjecti(sightQuery, GL15C.GL_QUERY_RESULT) == 0) return;
        for (Mesh mesh : others) { // which of them
            GL15C.glBeginQuery(GL15C.GL_SAMPLES_PASSED, sightQuery);
            for (int i = 0; i < CubeMesher.LAYERS.size(); i++) {
                if (CubeMesher.LAYERS.get(i) != ChunkSectionLayer.TRANSLUCENT) draw(List.of(mesh), i, position, modelView, false, shadow);
            }
            GL15C.glEndQuery(GL15C.GL_SAMPLES_PASSED);
            int pixels = GL15C.glGetQueryObjecti(sightQuery, GL15C.GL_QUERY_RESULT);
            if (pixels == 0) continue;
            java.util.Map<String, Integer> blocks = new java.util.TreeMap<>();
            for (BlockPos at : BlockPos.betweenClosed(mesh.x, mesh.y, mesh.z, mesh.x + 15, mesh.y + 15, mesh.z + 15))
                blocks.merge(world.getBlockState(at).toString() + (world.getBlockState(at).isSolidRender() ? "#" : ""), 1, Integer::sum);
            Cubic.LOGGER.info("cube sight: {} pixels at {} {} {}, retiring {}, camera {}, openings {}, blocks {}", pixels, mesh.x, mesh.y, mesh.z,
                    retiring.containsValue(mesh), position, Long.toBinaryString(sight.of(mesh.x >> 4, mesh.y >> 4, mesh.z >> 4)), blocks);
        }
    }

    /** How near the camera the closest solid block is, within a block of it: closer than the near plane shows through walls. */
    private double solidNear(Vec3 position) {
        double nearest = 9;
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(position).offset(-1, -1, -1), BlockPos.containing(position).offset(1, 1, 1)))
            if (world.getBlockState(at).isSolidRender()) nearest = Math.min(nearest, new net.minecraft.world.phys.AABB(at).distanceToSqr(position));
        return Math.sqrt(nearest);
    }

    public void drawTranslucent(Camera camera, Frustum frustum, Matrix4f modelView, Matrix4f projection) {
        // Once per pass, not once per frame, or a second eye got no water or glass.
        if (translucentPass == LevelPasses.current()) return;
        translucentPass = LevelPasses.current();
        prepare(camera, frustum);
        draw(visible, ChunkSectionLayer.TRANSLUCENT.ordinal(), camera.position(), modelView, true, false);
    }

    /**
     * Draws one layer of the given cubes. With the game's own shaders each cube is a {@code ChunkSection}, as the game's
     * sections are. Under a shader pack the program Iris puts in place of a pipeline takes {@code DynamicTransforms}
     * instead, as for a moving block, so each cube is drawn with the block pipelines and its offset from the camera.
     */
    private void draw(List<Mesh> from, int layer, Vec3 camera, Matrix4f modelView, boolean backToFront, boolean shadow) {
        boolean pack = shaderIds != null;
        boolean any = false;
        for (Mesh mesh : from) if (drawable(mesh.buffers[layer], pack, shadow)) { any = true; break; }
        if (!any) return;
        ChunkSectionLayer type = CubeMesher.LAYERS.get(layer);
        Minecraft minecraft = Minecraft.getInstance();
        GpuTextureView atlas = minecraft.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getTextureView();
        int width = atlas.getWidth(0), height = atlas.getHeight(0);
        String uniform = pack ? "DynamicTransforms" : "ChunkSection";
        List<DynamicUniforms.ChunkSectionInfo> infos = new ArrayList<>();
        List<DynamicUniforms.Transform> transforms = new ArrayList<>();
        List<RenderPass.Draw<GpuBufferSlice[]>> draws = new ArrayList<>();
        List<CubePages.Batch> batches = new ArrayList<>();
        int[] sequential = {0};
        int lit = shadow ? FaceGroups.lit(modelView) : 0;
        for (int n = 0; n < from.size(); n++) {
            Mesh mesh = from.get(backToFront ? from.size() - 1 - n : n);
            CubeBuffer buffer = mesh.buffers[layer];
            if (!drawable(buffer, pack, shadow)) continue;
            int count = shadow ? buffer.casting : buffer.indexCount;
            FaceGroups groups = buffer.groups;
            if (buffer.room != null) {
                FaceGroups.Range add = (first, quads) -> { sequential[0] = Math.max(sequential[0], quads * 6); CubePages.add(batches, buffer.room, first, quads); };
                if (groups == null) add.draw(0, count / 6);
                else groups.ranges(shadow ? lit : groups.seenFrom(camera.x - mesh.x, camera.y - mesh.y, camera.z - mesh.z), shadow, add);
                continue;
            }
            int slot = pack ? transforms.size() : infos.size(), before = draws.size();
            if (groups == null) {
                if (buffer.indices == null) sequential[0] = Math.max(sequential[0], count);
                draws.add(new RenderPass.Draw<>(0, buffer.vertices, buffer.indices, buffer.indexType, 0, count, 0,
                        (slices, uploader) -> uploader.upload(uniform, slices[slot])));
            } else {
                int seen = shadow ? lit : groups.seenFrom(camera.x - mesh.x, camera.y - mesh.y, camera.z - mesh.z);
                groups.ranges(seen, shadow, (first, quads) -> {
                    // The quad indices are the same for every quad, so a run starts at its first vertex, not its first index.
                    sequential[0] = Math.max(sequential[0], quads * 6);
                    draws.add(new RenderPass.Draw<>(0, buffer.vertices, null, null, 0, quads * 6, first * 4,
                            (slices, uploader) -> uploader.upload(uniform, slices[slot])));
                });
            }
            if (draws.size() == before) continue;
            if (pack) transforms.add(placed(modelView, mesh.x, mesh.y, mesh.z, camera));
            else infos.add(new DynamicUniforms.ChunkSectionInfo(modelView, mesh.x, mesh.y, mesh.z, 1.0F, width, height));
        }
        for (CubePages.Batch batch : batches) {
            if (pack) transforms.add(placed(modelView, batch.x, batch.y, batch.z, camera));
            else infos.add(new DynamicUniforms.ChunkSectionInfo(modelView, batch.x, batch.y, batch.z, 1.0F, width, height));
        }
        if (draws.isEmpty() && batches.isEmpty()) return;
        GpuBufferSlice[] slices = pack
                ? RenderSystem.getDynamicUniforms().writeTransforms(transforms.toArray(new DynamicUniforms.Transform[0]))
                : RenderSystem.getDynamicUniforms().writeChunkSections(infos.toArray(new DynamicUniforms.ChunkSectionInfo[0]));
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        GpuBuffer quadIndices = sequential[0] == 0 ? null : quads.getBuffer(sequential[0]);
        RenderTarget target = (type == ChunkSectionLayer.TRANSLUCENT ? ChunkSectionLayerGroup.TRANSLUCENT : ChunkSectionLayerGroup.OPAQUE).outputTarget();
        RenderPipeline pipeline = !pack || type == ChunkSectionLayer.TRANSLUCENT ? type.pipeline()
                : type == ChunkSectionLayer.SOLID ? RenderPipelines.SOLID_BLOCK : RenderPipelines.CUTOUT_BLOCK;
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Chunks3 cubes " + type.label(),
                target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            pass.bindTexture("Sampler2", minecraft.gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.setPipeline(pipeline);
            // The sampler the game drew its own sections of this group with.
            pass.bindTexture("Sampler0", atlas, CubicClient.LevelFrame.sampler);
            if (!draws.isEmpty()) pass.drawMultipleIndexed(draws, quadIndices, sequential[0] == 0 ? null : quads.type(), List.of(uniform), slices);
            if (!batches.isEmpty()) pass.setIndexBuffer(quadIndices, quads.type());
            for (int i = 0; i < batches.size(); i++) {
                pass.setUniform(uniform, slices[slices.length - batches.size() + i]);
                batches.get(i).draw(pass);
            }
            calls[shadow ? 1 : 0] += draws.size() + batches.size();
        }
    }

    /** For the performance log: draw calls since it last looked, in the view and in the shadow map. */
    static final int[] calls = new int[2];

    private static DynamicUniforms.Transform placed(Matrix4f modelView, int x, int y, int z, Vec3 camera) {
        return new DynamicUniforms.Transform(new Matrix4f(modelView), new Vector4f(1, 1, 1, 1), new Vector3f((float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z)), new Matrix4f());
    }

    /** A buffer made for the other vertex format waits for its cube to be meshed again. */
    private static boolean drawable(CubeBuffer buffer, boolean pack, boolean shadow) {
        return buffer != null && (buffer.vertices != null || buffer.room != null) && (shadow ? buffer.casting : buffer.indexCount) > 0 && buffer.extended == pack;
    }

    /**
     * Block entities with their own renderers (chests, signs, beds...), added to those the game draws with its own,
     * with their break animation.
     */
    void extractBlockEntities(List<BlockEntityRenderState> into, Camera camera, float partialTick) {
        BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        Frustum frustum = camera.getCullFrustum();
        Vec3 eye = camera.position();
        tracks.begin();
        for (Cube cube : world.cubes()) {
            if (cube.blockEntities().isEmpty()) continue;
            for (BlockEntity entity : cube.blockEntities().values()) {
                BlockEntityRenderer<BlockEntity, BlockEntityRenderState> renderer = dispatcher.getRenderer(entity);
                if (renderer == null) continue;
                boolean offScreen = renderer.shouldRenderOffScreen();
                BlockPos pos = entity.getBlockPos();
                if (!offScreen && !frustum.isVisible(new AABB(pos).inflate(1.0))) continue;
                if (offScreen && tracks.holds(entity, renderer, partialTick, ticks, shaderIds)) continue;
                if (offScreen && LongTracks.unseen(entity, pos, frustum, this)) continue;
                BlockEntityRenderState state = dispatcher.tryExtractRenderState(entity, partialTick, crumbling(pos, eye), offScreen);
                if (state != null) into.add(state);
            }
        }
        tracks.end();
    }

    /** The crack overlay of a block being broken, as vanilla makes it for its own block entities. */
    @javax.annotation.Nullable
    private ModelFeatureRenderer.CrumblingOverlay crumbling(BlockPos pos, Vec3 eye) {
        var progress = world.client().destructionProgress().get(pos.asLong());
        if (progress == null || progress.isEmpty()) return null;
        BlockDestructionProgress last = progress.last();
        // The key is BlockPos.asLong, whose Y wraps: check the real position.
        if (!last.getPos().equals(pos)) return null;
        PoseStack pose = new PoseStack();
        pose.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
        return new ModelFeatureRenderer.CrumblingOverlay(last.getProgress(), pose.last());
    }

    void close() {
        closed = true;
        built.close();
        for (Mesh mesh : meshes.values()) mesh.close();
        meshes.clear();
        for (Mesh mesh : retiring.values()) mesh.close();
        retiring.clear();
        tracks.close();
        pages.close();
        retireBy.clear();
        light.clear();
        compiled.clear();
        compiledVersion++;
        dirty.clear();
    }
}
