package dev.elysium.camp.client;

import dev.elysium.camp.SleepingBag;
import dev.elysium.camp.SleepingBagEntity;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.block.state.BlockState;

public final class ElysiumCampClient implements ClientModInitializer {
    /** Colours a laid-out sleeping bag by its dye. */
    private static final BlockTintSource DYE = new BlockTintSource() {
        @Override public int color(BlockState state) { return DyedItemColor.LEATHER_COLOR; }

        @Override public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof SleepingBagEntity bag ? bag.color() : color(state);
        }

        @Override public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) { return colorInWorld(state, level, pos); }
    };

    @Override public void onInitializeClient() { BlockColorRegistry.register(List.of(DYE), SleepingBag.BLOCK); }
}
