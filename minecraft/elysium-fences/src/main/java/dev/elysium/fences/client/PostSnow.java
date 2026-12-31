package dev.elysium.fences.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/** Wilder Wild's snow lying in the same block as something else. Asked for by mesh workers. */
public final class PostSnow {
    private static final IntegerProperty NONE = IntegerProperty.create("none", 0, 1);
    private static final Map<Block, IntegerProperty> LAYERS = new ConcurrentHashMap<>();

    private PostSnow() {}

    /** The snow lying with this block, or null. */
    public static BlockState in(BlockState state) {
        IntegerProperty layers = LAYERS.computeIfAbsent(state.getBlock(), PostSnow::layers);
        int deep = layers == NONE ? 0 : state.getValue(layers);
        return deep == 0 ? null : Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, deep);
    }

    public static BlockStateModel model(BlockState snow) {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(snow);
    }

    private static IntegerProperty layers(Block block) {
        Property<?> property = block.getStateDefinition().getProperty("snow_layers");
        return property instanceof IntegerProperty layers ? layers : NONE;
    }
}
