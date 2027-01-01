package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.pirut.chunks3.CubeLight;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.mixin.BufferBuilderAccess;
import io.github.pirut.chunks3.platform.ClientPlatform;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.FluidStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.WeightedVariants;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * Off-thread cube compile: lights the 48-block neighbourhood with {@link CubeLight} and
 * tessellates the centre cube with the vanilla block and fluid renderers, as vanilla's
 * SectionCompiler does. Block models choose a layer per quad.
 */
final class CubeMesher {
    private static final int SIZE = CubeLight.SIZE;
    static final List<ChunkSectionLayer> LAYERS = List.of(ChunkSectionLayer.values());
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Copied on the client thread; the worker only reads it. {@code skies}: the tops as {@link OpenSky} has them, to light it by. */
    record Snapshot(long key, int version, int cx, int cy, int cz,
                    @Nullable PalettedContainer<BlockState>[] states, @Nullable PalettedContainerRO<Holder<Biome>>[] biomes,
                    @Nullable int[][] tops, @Nullable int[][] skies, float camX, float camY, float camZ, CardinalLighting cardinalLighting,
                    boolean ambientOcclusion, boolean cutoutLeaves, boolean farLeaves, Map<BlockPos, BlockEntity> blockEntities,
                    @Nullable Object2IntMap<BlockState> shaderIds) {}

    /** {@code extended}: the vertices again in a shader pack's format, or null without a pack. */
    /**
     * @param casting how many of the indices, from the first, cast shadows
     * @param groups  the quads by the way they face, or null when they are in the order built
     */
    record Layer(int index, MeshData mesh, ByteBufferBuilder memory, @Nullable ByteBuffer extended, int casting, @Nullable FaceGroups groups) {}
    /** {@code leaves}: whether there are any, and {@code farLeaves}: whether they are meshed as {@link FarLeaves} does. {@code moving}: see {@link MovingTextures}, {@code openings}: {@link CubeSight}. */
    record Built(long key, int version, List<Layer> layers, byte[] light, boolean leaves, boolean farLeaves, List<TextureAtlasSprite> moving, long openings) {
        void free() { for (Layer layer : layers) { layer.mesh.close(); layer.memory.close(); MemoryUtil.memFree(layer.extended); } }
    }

    /**
     * A block whose six faces vanilla's own face check hides, and whose model is one of vanilla's plain kinds with no
     * faces that are never hidden, draws nothing: it is left out before the model pass. Below the ground that is nearly
     * every block. {@code false} sends every block through the model pass, for comparing.
     */
    private static final boolean SKIP_BURIED = !"false".equals(System.getProperty("chunks3.cubes.skipBuried"));

    static Built build(Snapshot s) {
        CubeLight.Field field = CubeLight.light(s.states, s.skies, s.cy, CubeLight.FAST_LIGHT);
        View view = new View(s, field);
        NearShaders.skipExtension(true);
        FarLeaves.meshing(s.farLeaves);
        try {
            return new Built(s.key, s.version, mesh(s, field, view), CubeLight.centre(field), leaves(field), s.farLeaves, moving(field), openings(field));
        } finally {
            FarLeaves.meshing(false);
            NearShaders.skipExtension(false);
        }
    }

    private static List<TextureAtlasSprite> moving(CubeLight.Field field) {
        Set<BlockState> states = Collections.newSetFromMap(new IdentityHashMap<>());
        BlockState last = AIR;
        for (int y = 16; y < 32; y++) for (int z = 16; z < 32; z++) for (int x = 16; x < 32; x++) {
            BlockState state = field.states[CubeLight.index(x, y, z)];
            if (state != last && !state.isAir()) states.add(state);
            last = state;
        }
        return states.isEmpty() ? MovingTextures.NONE : MovingTextures.of(states);
    }

    private static long openings(CubeLight.Field field) {
        CubeSight.Graph graph = new CubeSight.Graph();
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            if (field.states[CubeLight.index(x + 16, y + 16, z + 16)].isSolidRender()) graph.solid(x, y, z);
        }
        return graph.openings();
    }

    private static boolean leaves(CubeLight.Field field) {
        if (FarLeaves.FROM <= 0) return false;
        for (int y = 16; y < 32; y++) for (int z = 16; z < 32; z++) for (int x = 16; x < 32; x++) {
            if (field.states[CubeLight.index(x, y, z)].getBlock() instanceof LeavesBlock) return true;
        }
        return false;
    }

    private static List<Layer> mesh(Snapshot s, CubeLight.Field field, View view) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockStateModelSet models = minecraft.getModelManager().getBlockStateModelSet();
        FluidStateModelSet fluids = minecraft.getModelManager().getFluidStateModelSet();
        // Neither renderer is shared between threads: the model renderer keeps scratch state.
        ModelBlockRenderer blockRenderer = new ModelBlockRenderer(s.ambientOcclusion, true, minecraft.getBlockColors());
        FluidRenderer fluidRenderer = new FluidRenderer(fluids);
        BufferBuilder[] builders = new BufferBuilder[LAYERS.size()];
        ByteBufferBuilder[] memory = new ByteBufferBuilder[LAYERS.size()];
        BlockQuadOutput quads = (x, y, z, quad, instance) ->
                builder(builders, memory, quad.materialInfo().layer()).putBlockBakedQuad(x, y, z, quad, instance);
        BlockQuadOutput opaque = (x, y, z, quad, instance) ->
                builder(builders, memory, ChunkSectionLayer.SOLID).putBlockBakedQuad(x, y, z, quad, instance);
        ClientPlatform.ModelPainter painter = null;
        FluidRenderer.Output fluidOutput = layer -> builder(builders, memory, layer);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(), near = new BlockPos.MutableBlockPos();
        RandomSource random = RandomSource.createThreadLocalInstance(0L);
        List<BlockStateModelPart> parts = new ArrayList<>();
        int x0 = s.cx << 4, y0 = s.cy << 4, z0 = s.cz << 4;
        // Under a shader pack, which block wrote which vertices of each layer.
        IntArrayList[] spans = s.shaderIds == null ? null : new IntArrayList[LAYERS.size()];
        BlockModelLighter.enableCaching();
        try {
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState state = field.states[CubeLight.index(x + 16, y + 16, z + 16)];
                if (state.isAir()) continue;
                pos.set(x0 + x, y0 + y, z0 + z);
                FluidState fluid = state.getFluidState();
                if (!fluid.isEmpty()) {
                    fluidRenderer.tesselate(view, pos, fluidOutput, state, fluid);
                    if (spans != null) note(spans, builders, s.shaderIds, fluid.createLegacyBlock(), true, x, y, z);
                }
                if (state.getRenderShape() != RenderShape.MODEL) continue;
                BlockStateModel model = models.get(state);
                long seed = state.getSeed(pos);
                boolean plain = plain(model);
                if (!plain && state.getBlock() instanceof LeavesBlock) {
                    model = ClientPlatform.INSTANCE.nearModel(model, view.getBiomeFabric(pos));
                    plain = plain(model);
                }
                if (SKIP_BURIED && plain && buried(state, view, pos, near)) {
                    // Every face is hidden, so only the quads no face hides could show.
                    random.setSeed(seed);
                    parts.clear();
                    model.collectParts(random, parts);
                    if (noUnculled(parts)) continue;
                }
                boolean solid = ModelBlockRenderer.forceOpaque(s.cutoutLeaves && !(s.farLeaves && FarLeaves.SOLID), state);
                if (plain || solid) {
                    blockRenderer.tesselateBlock(solid ? opaque : quads, x, y, z, view, pos, state, model, seed);
                } else {
                    if (painter == null) painter = ClientPlatform.INSTANCE.painter(s.ambientOcclusion, layer -> builder(builders, memory, layer));
                    painter.paint(x, y, z, view, pos, state, model, seed);
                }
                if (spans != null) note(spans, builders, s.shaderIds, state, false, x, y, z);
            }
        } finally {
            BlockModelLighter.clearCache();
        }
        List<Layer> layers = new ArrayList<>();
        for (int i = 0; i < builders.length; i++) {
            if (builders[i] == null) continue;
            MeshData mesh = builders[i].build();
            if (mesh == null) { memory[i].close(); continue; }
            if (LAYERS.get(i) == ChunkSectionLayer.TRANSLUCENT) {
                mesh.sortQuads(memory[i], VertexSorting.byDistance(s.camX - x0, s.camY - y0, s.camZ - z0));
            }
            // Translucent quads are sorted by distance instead.
            FaceGroups groups = spans == null || !FaceGroups.ON || LAYERS.get(i) == ChunkSectionLayer.TRANSLUCENT ? null : new FaceGroups();
            ByteBuffer extended = spans == null ? null
                    : NearShaders.extend(mesh.vertexBuffer(), mesh.drawState().vertexCount(), spans[i], groups);
            layers.add(new Layer(i, mesh, memory[i], extended, spans == null ? 0 : NearShaders.casting(spans[i]) / 4 * 6, groups));
        }
        return layers;
    }

    private static BufferBuilder builder(BufferBuilder[] builders, ByteBufferBuilder[] memory, ChunkSectionLayer layer) {
        int i = layer.ordinal();
        if (builders[i] == null) {
            memory[i] = new ByteBufferBuilder(layer == ChunkSectionLayer.SOLID ? 131072 : 16384);
            // Not layer.vertexFormat(), which Iris answers with its wider one while the render thread draws the level.
            builders[i] = new BufferBuilder(memory[i], PrimitiveTopology.QUADS, DefaultVertexFormat.BLOCK);
        }
        return builders[i];
    }

    /** Marks the vertices each layer gained since the last call as this block's. */
    private static void note(IntArrayList[] spans, BufferBuilder[] builders, Object2IntMap<BlockState> ids, BlockState state,
                             boolean fluid, int x, int y, int z) {
        for (int i = 0; i < builders.length; i++) {
            if (builders[i] == null) continue;
            int end = ((BufferBuilderAccess) builders[i]).chunks3$vertices();
            if (spans[i] == null) spans[i] = new IntArrayList();
            else if (end == spans[i].getInt(spans[i].size() - NearShaders.SPAN)) continue;
            NearShaders.span(spans[i], end, ids, state, fluid, x, y, z,
                    LAYERS.get(i) == ChunkSectionLayer.CUTOUT && ClientPlatform.INSTANCE.noShadow(state));
        }
    }

    /**
     * Models of vanilla's plain kinds: their model pass draws a face's quads only where {@link Block#shouldRenderFace}
     * says, and the quads no face hides. A model of any other kind, such as a mod's connected textures, always goes
     * through the model pass.
     */
    private static boolean plain(BlockStateModel model) {
        Class<?> kind = model.getClass();
        return kind == SingleVariant.class || kind == WeightedVariants.class;
    }
    
    private static boolean noUnculled(List<BlockStateModelPart> parts) {
        for (BlockStateModelPart part : parts) if (!part.getQuads(null).isEmpty()) return false;
        return true;
    }

    /** Faces in the order most likely to show, so a block in sight is found out at once. */
    private static final Direction[] FACES = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.DOWN};

    /** Whether vanilla's face check hides all six faces of the block, as the model pass asks it. */
    private static boolean buried(BlockState state, View view, BlockPos pos, BlockPos.MutableBlockPos near) {
        for (Direction face : FACES) {
            if (Block.shouldRenderFace(state, view.getBlockState(near.setWithOffset(pos, face)), face)) return false;
        }
        return true;
    }

    /** The lit 48-block neighbourhood as a vanilla block getter. */
    private static final class View implements BlockAndTintGetter, FabricBlockGetter {
        private final Snapshot s;
        private final CubeLight.Field field;
        private final int baseX, baseY, baseZ;

        View(Snapshot s, CubeLight.Field field) {
            this.s = s; this.field = field;
            baseX = (s.cx - 1) << 4; baseY = (s.cy - 1) << 4; baseZ = (s.cz - 1) << 4;
        }

        private int at(BlockPos pos) {
            int x = pos.getX() - baseX, y = pos.getY() - baseY, z = pos.getZ() - baseZ;
            return x < 0 || y < 0 || z < 0 || x >= SIZE || y >= SIZE || z >= SIZE ? -1 : CubeLight.index(x, y, z);
        }

        @Override public BlockState getBlockState(BlockPos pos) {
            int i = at(pos);
            if (i < 0) return AIR;
            int rx = pos.getX() - baseX, ry = pos.getY() - baseY, rz = pos.getZ() - baseZ;
            if (ry >> 4 != 1 || s.states[(ry >> 4) * 9 + (rz >> 4) * 3 + (rx >> 4)] != null) return field.states[i];
            // Beside a cube not loaded yet (the edge of the streamed area), water carries on as it
            // does in the far terrain past it, instead of ending in a wall.
            BlockState edge = field.states[CubeLight.index(Mth.clamp(rx, 16, 31), ry, Mth.clamp(rz, 16, 31))];
            return edge.getFluidState().isEmpty() ? AIR : edge;
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override @Nullable public BlockEntity getBlockEntity(BlockPos pos) { return s.blockEntities.get(pos); }
        @Override public int getHeight() { return CubeWorld.MAX_Y - CubeWorld.MIN_Y + 1; }
        @Override public int getMinY() { return CubeWorld.MIN_Y; }

        @Override public CardinalLighting cardinalLighting() { return s.cardinalLighting; }

        @Override public LevelLightEngine getLightEngine() { return Minecraft.getInstance().level.getLightEngine(); }

        @Override public int getBrightness(LightLayer layer, BlockPos pos) {
            int i = at(pos);
            if (i < 0) return layer == LightLayer.SKY ? 15 : 0;
            return layer == LightLayer.SKY ? field.sky[i] : field.block[i];
        }

        @Override public int getRawBrightness(BlockPos pos, int amount) {
            return Math.max(getBrightness(LightLayer.SKY, pos) - amount, getBrightness(LightLayer.BLOCK, pos));
        }

        @Nullable private Holder<Biome> biome(int x, int y, int z) {
            int rx = x - baseX, ry = y - baseY, rz = z - baseZ;
            if (rx < 0 || ry < 0 || rz < 0 || rx >= SIZE || ry >= SIZE || rz >= SIZE) return null;
            PalettedContainerRO<Holder<Biome>> container = s.biomes[(ry >> 4) * 9 + (rz >> 4) * 3 + (rx >> 4)];
            return container == null ? null : container.get((rx & 15) >> 2, (ry & 15) >> 2, (rz & 15) >> 2);
        }

        /** Fabric's biome lookup for models that draw by place, found by name: its interface is mixed into the block getter. */
        @Override public boolean hasBiomes() { return true; }
        @Override public Holder<Biome> getBiomeFabric(BlockPos pos) {
            Holder<Biome> biome = biome(pos.getX(), pos.getY(), pos.getZ());
            return biome != null ? biome : s.biomes[13].get(pos.getX() >> 2 & 3, pos.getY() >> 2 & 3, pos.getZ() >> 2 & 3);
        }

        /**
         * Blend over 4-block biome cells weighted by each block's distance to the cells' centres, falling to nothing two
         * cells (8 blocks) away. The tint then changes block by block across a border, as a gradient, instead of in
         * 4-block steps: a box blend gives every block of a cell the same samples, so a deep-sea edge became a staircase.
         */
        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            // The block's centre in cell units, measured from the centre of cell 0.
            double u = (pos.getX() + 0.5 - 2) / 4.0, v = (pos.getZ() + 0.5 - 2) / 4.0;
            int i0 = Mth.floor(u), j0 = Mth.floor(v);
            double r = 0, g = 0, b = 0, n = 0;
            for (int j = j0 - 1; j <= j0 + 2; j++) {
                double wz = Math.max(0, 1 - Math.abs(v - j) / 2);
                for (int i = i0 - 1; i <= i0 + 2; i++) {
                    double w = wz * Math.max(0, 1 - Math.abs(u - i) / 2);
                    if (w <= 0) continue;
                    int x = i * 4 + 2, z = j * 4 + 2;
                    Holder<Biome> biome = biome(x, pos.getY(), z);
                    if (biome == null) continue;
                    int color = resolver.getColor(biome.value(), x, z);
                    r += (color >> 16 & 255) * w; g += (color >> 8 & 255) * w; b += (color & 255) * w; n += w;
                }
            }
            // With full alpha: the fluid renderer writes it to the vertex, and without it water does not show.
            if (n == 0) return 0xFFFFFFFF;
            return 0xFF000000 | (int) Math.round(r / n) << 16 | (int) Math.round(g / n) << 8 | (int) Math.round(b / n);
        }
    }
}
