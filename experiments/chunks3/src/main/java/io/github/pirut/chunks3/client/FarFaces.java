package io.github.pirut.chunks3.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.platform.ClientPlatform;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.blockgetter.v2.FabricBlockGetter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * How a block face looks on a far voxel: the sprite its model shows on that side, that sprite's
 * average colour, and the biome tint the model asks for. Safe on mesher threads; results are cached.
 */
final class FarFaces {
    /** Sprite bounds in the block atlas, the sprite's mean colour (alpha over all pixels), and the tint index (-1 none, -2 fluid). */
    record Face(float u0, float v0, float u1, float v1, int rgb, int tint) {}
    private record TintKey(BlockState state, Holder<Biome> biome, int index) {}

    private final ConcurrentHashMap<BlockState, Face[]> faces = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<TintKey, Integer> tints = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<TextureAtlasSprite, Integer> averages = new ConcurrentHashMap<>();

    /** The block whose look this one has in a biome now; mostly itself. */
    static BlockState shown(BlockState state, @Nullable Holder<Biome> biome) {
        return biome == null ? state : ClientPlatform.INSTANCE.farState(state, biome);
    }

    Face face(BlockState state, Direction direction) {
        Face[] cached = faces.get(state);
        if (cached == null) cached = faces.computeIfAbsent(state, this::bake);
        return cached[direction.get3DDataValue()];
    }

    /** The RGB multiplier the block's colour handler gives this face in a biome; white when untinted. */
    int tint(BlockState state, Holder<Biome> biome, Face face) {
        if (face.tint == -1) return 0xFFFFFF;
        TintKey lookup = new TintKey(state, biome, face.tint);
        Integer cached = tints.get(lookup);
        if (cached != null) return cached;
        return tints.computeIfAbsent(lookup, key -> {
            BiomeView view = new BiomeView(biome);
            int color = key.index == -2
                    ? fluidTint(state, view)
                    : blockTint(state, view, key.index);
            if (color == -1) return 0xFFFFFF;
            return key.index < 0 || biome == null ? color & 0xFFFFFF : ClientPlatform.INSTANCE.farTint(state, biome, color & 0xFFFFFF) & 0xFFFFFF;
        });
    }

    private static int blockTint(BlockState state, BiomeView view, int index) {
        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, index);
        return source == null ? -1 : source.colorInWorld(state, view, BlockPos.ZERO);
    }

    private static int fluidTint(BlockState state, BiomeView view) {
        BlockTintSource source = fluidModel(state.getFluidState()).tintSource();
        return source == null ? -1 : source.colorInWorld(state, view, BlockPos.ZERO);
    }

    private static FluidModel fluidModel(FluidState fluid) {
        return Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluid);
    }

    private Face[] bake(BlockState state) {
        Face[] baked = new Face[6];
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty() && state.getRenderShape() != RenderShape.MODEL) {
            Face face = face(fluidModel(fluid).stillMaterial().sprite(), -2);
            java.util.Arrays.fill(baked, face);
            return baked;
        }
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
        List<BlockStateModelPart> parts = new java.util.ArrayList<>();
        model.collectParts(RandomSource.create(42L), parts);
        for (Direction direction : Direction.values()) {
            BakedQuad quad = null;
            for (BlockStateModelPart part : parts) {
                List<BakedQuad> quads = part.getQuads(direction);
                if (!quads.isEmpty()) { quad = fullest(quads); break; }
            }
            if (quad == null) for (BlockStateModelPart part : parts) {
                for (BakedQuad q : part.getQuads(null)) if (q.direction() == direction) { quad = q; break; }
                if (quad != null) break;
            }
            baked[direction.get3DDataValue()] = quad == null
                    ? face(model.particleMaterial().sprite(), -1)
                    : face(quad.materialInfo().sprite(), quad.materialInfo().isTinted() ? quad.materialInfo().tintIndex() : -1);
        }
        return baked;
    }

    /** The layer that covers most of a side, the first on a tie: a model may list a thin overlay before its full texture. */
    private BakedQuad fullest(List<BakedQuad> quads) {
        BakedQuad best = quads.get(0);
        for (BakedQuad quad : quads) {
            if (average(quad.materialInfo().sprite()) >>> 24 > average(best.materialInfo().sprite()) >>> 24) best = quad;
        }
        return best;
    }

    private Face face(TextureAtlasSprite sprite, int tint) {
        return new Face(sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(), average(sprite), tint);
    }

    static TextureAtlasSprite sprite(Identifier name) {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(name);
    }

    /**
     * Mean ARGB of a sprite's first frame: colour over its mostly opaque pixels, alpha over all of them. The colour is that
     * of the smaller copies the game draws from a distance: it darkens leaves there by a fifth to stand for the gaps
     * between them, and far leaves in their full colour stood out from the loaded ones.
     */
    private int average(TextureAtlasSprite sprite) {
        return averages.computeIfAbsent(sprite, unused -> {
            int whole = average(sprite, ClientPlatform.INSTANCE.originalImage(sprite.contents()), 0);
            NativeImage[] smaller = ClientPlatform.INSTANCE.mipImages(sprite.contents());
            if (smaller.length < 2 || sprite.contents().width() < 2 || sprite.contents().height() < 2) return whole;
            return whole & 0xFF000000 | average(sprite, smaller[1], 1) & 0xFFFFFF;
        });
    }

    private static int average(TextureAtlasSprite sprite, NativeImage image, int level) {
        try {
            int width = sprite.contents().width() >> level, height = sprite.contents().height() >> level;
            long r = 0, g = 0, b = 0, n = 0, a = 0;
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                int abgr = net.minecraft.util.ARGB.toABGR(image.getPixel(x, y));
                a += abgr >>> 24;
                if ((abgr >>> 24) < 128) continue;
                r += abgr & 255; g += abgr >> 8 & 255; b += abgr >> 16 & 255; n++;
            }
            int alpha = (int) (a / Math.max(1, (long) width * height)) << 24;
            return n == 0 ? alpha | 0xFFFFFF : alpha | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
        } catch (RuntimeException unreadable) {
            return 0xFF808080;
        }
    }

    /** A one-biome world for block colour handlers: every position tints as that biome. */
    private record BiomeView(@Nullable Holder<Biome> biome) implements BlockAndTintGetter, FabricBlockGetter {
        @Override public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            return biome == null ? 0xFFFFFF : resolver.getColor(biome.value(), pos.getX(), pos.getZ());
        }
        @Override public boolean hasBiomes() { return biome != null; }
        @Override @Nullable public Holder<Biome> getBiomeFabric(BlockPos pos) { return biome; }
        @Override public CardinalLighting cardinalLighting() { return CardinalLighting.DEFAULT; }
        @Override public LevelLightEngine getLightEngine() { return Minecraft.getInstance().level.getLightEngine(); }
        @Override @Nullable public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos pos) { return Blocks.AIR.defaultBlockState().getFluidState(); }
        @Override public int getHeight() { return CubeWorld.MAX_Y - CubeWorld.MIN_Y + 1; }
        @Override public int getMinY() { return CubeWorld.MIN_Y; }
    }
}
