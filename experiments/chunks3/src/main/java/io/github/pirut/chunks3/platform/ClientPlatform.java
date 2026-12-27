package io.github.pirut.chunks3.platform;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** Client calls that can differ between mod loaders, as block models and fluids are looked up. */
public interface ClientPlatform {
    ClientPlatform INSTANCE = Loader.load(ClientPlatform.class);

    /** The parts a block model draws at a spot, added to {@code parts}. */
    void collectParts(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts);

    TextureAtlasSprite particleIcon(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state);

    /** A fluid's colour multiplier at a spot (-1 for none). */
    int fluidTint(FluidState fluid, BlockAndTintGetter level, BlockPos pos);

    /** A fluid's still texture on the block atlas. */
    TextureAtlasSprite fluidStill(FluidState fluid, BlockAndTintGetter level, BlockPos pos);

    /**
     * Draws models that make their own quads for each place, which vanilla's block renderer never asks them for, such as
     * connected textures or grass. One a mesh: it is not shared between threads.
     */
    ModelPainter painter(boolean ambientOcclusion, Function<ChunkSectionLayer, VertexConsumer> layers);

    @FunctionalInterface
    interface ModelPainter {
        /** Draws the block at x, y, z of the mesh. */
        void paint(int x, int y, int z, BlockAndTintGetter level, BlockPos pos, BlockState state, BlockStateModel model, long seed);
    }

    /** The colour multiplier far terrain shows a tinted block with in a biome, where a mod draws the near one in its own colour. */
    int farTint(BlockState state, Holder<Biome> biome, int tint);

    /** The block far terrain draws in this one's place in a biome, where a mod draws the near one as another by the time of year. */
    BlockState farState(BlockState state, Holder<Biome> biome);

    /**
     * The model to draw a block of leaves with in a biome. A mod that draws them its own way for a part of the year can give
     * back the usual model for the rest, which draws faster and takes what other mods add to it, such as snow.
     */
    BlockStateModel nearModel(BlockStateModel model, Holder<Biome> biome);

    /** The share of these leaves, 0 to 1, that is off the tree in a biome now, as another mod says. The sky is seen through it. */
    float skyThrough(BlockState leaves, Holder<Biome> biome);

    /** Whether a block's see-through quads can be left out of a shader pack's shadow map, as another mod says of its grass. */
    boolean noShadow(BlockState state);

    /** A sprite's pixels as loaded, before mipmaps. */
    NativeImage originalImage(SpriteContents contents);
    /** The picture at each mip level, the first as loaded; only the first without mipmaps. */
    NativeImage[] mipImages(SpriteContents contents);
}
