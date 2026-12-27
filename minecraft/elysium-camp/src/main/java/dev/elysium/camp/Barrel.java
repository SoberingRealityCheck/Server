package dev.elysium.camp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootTable;

/** The camp's barrel. It is a Lootr barrel, so every player who opens it finds their own two books, compass and feather: an Atlas and a Field Guide to craft. */
final class Barrel {
    private static final ResourceKey<LootTable> CONTENTS = ResourceKey.create(Registries.LOOT_TABLE, ElysiumCamp.id("camp"));

    private Barrel() {}

    static void set(ServerLevel level, BlockPos pos, long seed) {
        Block lootr = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("lootr", "barrel"));
        // Without Lootr it is an ordinary barrel, and only the first to open it finds anything.
        BlockState state = (lootr == Blocks.AIR ? Blocks.BARREL : lootr).defaultBlockState();
        level.setBlock(pos, state.setValue(BlockStateProperties.FACING, Direction.UP), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity barrel) barrel.setLootTable(CONTENTS, seed);
    }
}
