package io.github.pirut.chunks3.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.pirut.chunks3.fabric.mixin.SpriteContentsAccess;
import io.github.pirut.chunks3.platform.ClientPlatform;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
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

    /** Another mod's answer: a function of {state, biome holder, RGB tint} left in the ObjectShare as {@code chunks3:far_tint}. */
    @Override public int farTint(BlockState state, Holder<Biome> biome, int tint) {
        return FabricLoader.getInstance().getObjectShare().get("chunks3:far_tint") instanceof Function<?, ?> mod
                ? ask(mod, state, biome, tint) : tint;
    }

    @SuppressWarnings("unchecked")
    private static int ask(Function<?, ?> mod, BlockState state, Holder<Biome> biome, int tint) {
        return ((Function<Object[], Integer>) mod).apply(new Object[] {state, biome, tint});
    }

    /** Another mod's answer: a function of a block state and a biome holder left in the ObjectShare as {@code chunks3:far_state}. */
    @SuppressWarnings("unchecked")
    @Override public BlockState farState(BlockState state, Holder<Biome> biome) {
        return FabricLoader.getInstance().getObjectShare().get("chunks3:far_state") instanceof BiFunction<?, ?, ?> mod
                ? ((BiFunction<BlockState, Holder<Biome>, BlockState>) mod).apply(state, biome) : state;
    }

    /** Another mod's answer: a function of a model and a biome holder left in the ObjectShare as {@code chunks3:near_model}. */
    @SuppressWarnings("unchecked")
    @Override public BlockStateModel nearModel(BlockStateModel model, Holder<Biome> biome) {
        return FabricLoader.getInstance().getObjectShare().get("chunks3:near_model") instanceof BiFunction<?, ?, ?> mod
                ? ((BiFunction<BlockStateModel, Holder<Biome>, BlockStateModel>) mod).apply(model, biome) : model;
    }

    /** Another mod's answer: a function of a block state and a biome holder left in the ObjectShare as {@code chunks3:sky_through}. */
    @SuppressWarnings("unchecked")
    @Override public float skyThrough(BlockState leaves, Holder<Biome> biome) {
        return FabricLoader.getInstance().getObjectShare().get("chunks3:sky_through") instanceof BiFunction<?, ?, ?> mod
                ? ((BiFunction<BlockState, Holder<Biome>, Float>) mod).apply(leaves, biome) : 0;
    }

    /** Another mod's answer: a predicate of the state left in the ObjectShare as {@code chunks3:no_shadow}. */
    @SuppressWarnings("unchecked")
    @Override public boolean noShadow(BlockState state) {
        return FabricLoader.getInstance().getObjectShare().get("chunks3:no_shadow") instanceof Predicate<?> mod && ((Predicate<BlockState>) mod).test(state);
    }

    @Override public NativeImage originalImage(SpriteContents contents) { return ((SpriteContentsAccess) contents).chunks3$originalImage(); }
    @Override public NativeImage[] mipImages(SpriteContents contents) { return ((SpriteContentsAccess) contents).chunks3$byMipLevel(); }
}
