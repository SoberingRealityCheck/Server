package io.github.pirut.chunks3.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.pirut.chunks3.fabric.mixin.SpriteContentsAccess;
import io.github.pirut.chunks3.platform.ClientPlatform;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * {@link ClientPlatform} on Fabric: vanilla block models (one render layer per block, no model
 * data) and Fabric API's fluid render handlers, which Sodium and modded fluids use too.
 */
public final class FabricClientPlatform implements ClientPlatform {
    @Override public void collectParts(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockModelPart> parts) {
        model.collectParts(random, parts);
    }
    
    @Override public ChunkSectionLayer layer(BlockModelPart part, BlockState state) { return ItemBlockRenderTypes.getChunkRenderType(state); }
    
    @Override public TextureAtlasSprite particleIcon(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return model.particleIcon();
    }
    
    @Override public void renderBatched(BlockRenderDispatcher blocks, BlockState state, BlockPos pos, BlockAndTintGetter level, PoseStack pose,
                                       java.util.function.Function<ChunkSectionLayer, VertexConsumer> builders, List<BlockModelPart> parts) {
        blocks.renderBatched(state, pos, level, pose, builders.apply(ItemBlockRenderTypes.getChunkRenderType(state)), true, parts);
    }
    

    @Override public int fluidTint(FluidState fluid, BlockAndTintGetter level, BlockPos pos) {
        FluidRenderHandler handler = FluidRenderHandlerRegistry.INSTANCE.get(fluid.getType());
        return handler == null ? -1 : handler.getFluidColor(level, pos, fluid);
    }

    @Override public TextureAtlasSprite fluidStill(FluidState fluid, BlockAndTintGetter level, BlockPos pos) {
        FluidRenderHandler handler = FluidRenderHandlerRegistry.INSTANCE.get(fluid.getType());
        return handler.getFluidSprites(level, pos, fluid)[0];
    }

    @Override public NativeImage originalImage(SpriteContents contents) { return ((SpriteContentsAccess) contents).chunks3$originalImage(); }

}
