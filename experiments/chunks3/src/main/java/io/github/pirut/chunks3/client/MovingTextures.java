package io.github.pirut.chunks3.client;

import io.github.pirut.chunks3.platform.Loader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.caffeinemc.mods.sodium.api.texture.SpriteUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Moving textures (fire, water, lava) that cubes show. With "animate only visible textures" Sodium moves only those its own
 * chunk sections report, and it draws none here, so flames stood still. Each cube remembers its moving textures and
 * reports them in every frame it is drawn. Without Sodium the game moves every texture and there is nothing to do.
 */
public final class MovingTextures {
    private static final boolean SODIUM = Loader.INSTANCE.hasClass("net.caffeinemc.mods.sodium.api.texture.SpriteUtil");
    static final List<TextureAtlasSprite> NONE = List.of();
    private static final Direction[] SIDES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, null};

    /** The moving textures of each block's model, for the models of one resource load. */
    private record Known(BlockStateModelSet models, Map<BlockState, List<TextureAtlasSprite>> byState) {}
    private static volatile Known known = new Known(null, Map.of());

    private MovingTextures() {}

    /** Those a set of blocks shows. Safe on mesher threads. */
    static List<TextureAtlasSprite> of(Collection<BlockState> states) {
        if (!SODIUM) return NONE;
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        Known now = known;
        if (now.models != models) known = now = new Known(models, new ConcurrentHashMap<>());
        Set<TextureAtlasSprite> all = null;
        for (BlockState state : states) {
            List<TextureAtlasSprite> one = now.byState.get(state);
            if (one == null) now.byState.put(state, one = find(state, models));
            if (one.isEmpty()) continue;
            if (all == null) all = new LinkedHashSet<>();
            all.addAll(one);
        }
        return all == null ? NONE : List.copyOf(all);
    }

    /** Tells Sodium that these are in view in this frame. */
    static void show(List<TextureAtlasSprite> sprites) {
        for (int i = 0; i < sprites.size(); i++) SpriteUtil.INSTANCE.markSpriteActive(sprites.get(i));
    }

    /** The same for a block drawn some other way, such as across a screen. */
    public static void show(BlockState state) { show(of(List.of(state))); }

    private static List<TextureAtlasSprite> find(BlockState state, BlockStateModelSet models) {
        Set<TextureAtlasSprite> found = new LinkedHashSet<>();
        if (!state.getFluidState().isEmpty()) {
            FluidModel fluid = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state.getFluidState());
            found.add(fluid.stillMaterial().sprite());
            found.add(fluid.flowingMaterial().sprite());
        }
        if (state.getRenderShape() == RenderShape.MODEL) {
            // A block such as fire picks among several models by its position; a few draws find them all.
            for (long seed = 0; seed < 16; seed++) {
                List<BlockStateModelPart> parts = new ArrayList<>();
                models.get(state).collectParts(RandomSource.create(seed * 0x9E3779B97F4A7C15L), parts);
                for (BlockStateModelPart part : parts) for (Direction side : SIDES) {
                    for (BakedQuad quad : part.getQuads(side)) found.add(quad.materialInfo().sprite());
                }
            }
        }
        found.removeIf(sprite -> !SpriteUtil.INSTANCE.hasAnimation(sprite));
        return List.copyOf(found);
    }
}
