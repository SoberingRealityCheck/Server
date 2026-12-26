package io.github.pirut.chunks3.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.pirut.chunks3.fabric.mixin.SpriteContentsAccess;
import io.github.pirut.chunks3.platform.ClientPlatform;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** {@link ClientPlatform} on Fabric: vanilla's block and fluid models, where mods register their fluids too. */
public final class FabricClientPlatform implements ClientPlatform {
    @Override public void collectParts(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
        model.collectParts(random, parts);
    }

    @Override public TextureAtlasSprite particleIcon(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return model.particleMaterial().sprite();
    }

    private static FluidModel model(FluidState fluid) {
        return Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid);
    }

    @Override public int fluidTint(FluidState fluid, BlockAndTintGetter level, BlockPos pos) {
        var tint = model(fluid).tintSource();
        return tint == null ? -1 : tint.colorInWorld(fluid.createLegacyBlock(), level, pos);
    }

    @Override public TextureAtlasSprite fluidStill(FluidState fluid, BlockAndTintGetter level, BlockPos pos) {
        return model(fluid).stillMaterial().sprite();
    }

    /** Through whichever renderer is installed for Fabric's models: Sodium's, or Fabric's own. */
    @Override public ModelPainter painter(boolean ambientOcclusion, Function<ChunkSectionLayer, VertexConsumer> layers) {
        var renderer = Renderer.get();
        var blocks = renderer.altModelBlockRenderer(ambientOcclusion, true, Minecraft.getInstance().getBlockColors());
        var out = renderer.quadEmitter(quad -> {
            VertexConsumer layer = layers.apply(quad.chunkLayer());
            for (int v = 0; v < 4; v++) quad.buffer(v, layer);
        });
        return (x, y, z, level, pos, state, model, seed) -> blocks.tesselateBlock(out, x, y, z, level, pos, state, model, seed);
    }

    @Override public NativeImage originalImage(SpriteContents contents) { return ((SpriteContentsAccess) contents).chunks3$originalImage(); }
}
