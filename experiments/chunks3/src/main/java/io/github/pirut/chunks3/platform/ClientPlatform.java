package io.github.pirut.chunks3.platform;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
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

    /** A sprite's pixels as loaded, before mipmaps. */
    NativeImage originalImage(SpriteContents contents);
}
