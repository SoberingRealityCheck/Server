package dev.elysium.crafting;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.state.BlockState;

public class EngineeringTable extends CraftingTableBlock {
    public static final MapCodec<EngineeringTable> CODEC = simpleCodec(EngineeringTable::new);

    public EngineeringTable(Properties properties) { super(properties); }

    @Override public MapCodec<? extends CraftingTableBlock> codec() { return CODEC; }

    @Override protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return new SimpleMenuProvider((id, inventory, player) -> new EngineeringMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                Component.translatable("container.elysium_crafting.engineering"));
    }
}
