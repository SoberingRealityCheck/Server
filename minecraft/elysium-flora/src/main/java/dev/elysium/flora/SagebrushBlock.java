package dev.elysium.flora;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.level.block.DryVegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Sagebrush and rabbitbrush: a knee-high shrub you walk through. Grows where dry vegetation can: soil, sand and terracotta. */
public final class SagebrushBlock extends DryVegetationBlock {
    public static final MapCodec<DryVegetationBlock> CODEC = simpleCodec(SagebrushBlock::new);

    public SagebrushBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<DryVegetationBlock> codec() {
        return CODEC;
    }
}
