package io.github.mortuusars.envelope.client.item;

import io.github.mortuusars.envelope.world.item.SealedItem;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** The color of the seal on a package that stands in the world. */
public class SealedPackageTint implements BlockTintSource {
    @Override
    public int color(BlockState state) {
        return SealedItem.Client.getSealOverlayColor(state, null, null, 0);
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        return SealedItem.Client.getSealOverlayColor(state, level, pos, 0);
    }
}
