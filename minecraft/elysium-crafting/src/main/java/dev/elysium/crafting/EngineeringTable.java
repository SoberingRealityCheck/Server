package dev.elysium.crafting;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A drafting bench. Its front, with the drawers and the vise, turns to whoever puts it down. */
public class EngineeringTable extends CraftingTableBlock {
    public static final MapCodec<EngineeringTable> CODEC = simpleCodec(EngineeringTable::new);
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;

    /** Matches the model of tools/gen_assets.py: legs and drawers, the top, and steps for the leaning board. */
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 10, 0, 16, 12, 16), Block.box(.5, 0, .5, 4.5, 10, 4.5), Block.box(11.5, 0, .5, 15.5, 10, 4.5),
            Block.box(.5, 0, 11.5, 4.5, 10, 15.5), Block.box(11.5, 0, 11.5, 15.5, 10, 15.5), Block.box(2, 4, 1.5, 8, 10, 14), Block.box(8, 2.5, 2, 14, 7, 14),
            Block.box(5.5, 12, 6, 15.5, 14, 10), Block.box(5.5, 12, 10, 15.5, 16, 13.5), Block.box(1, 12, 1, 4, 15, 5)));

    public EngineeringTable(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override public MapCodec<? extends CraftingTableBlock> codec() { return CODEC; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); }

    @Override protected BlockState rotate(BlockState state, Rotation turn) { return state.setValue(FACING, turn.rotate(state.getValue(FACING))); }

    @Override protected BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPES.get(state.getValue(FACING)); }

    @Override protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return new SimpleMenuProvider((id, inventory, player) -> new EngineeringMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                Component.translatable("container.elysium_crafting.engineering"));
    }
}
