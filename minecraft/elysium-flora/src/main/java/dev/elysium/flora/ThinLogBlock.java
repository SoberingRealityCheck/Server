package dev.elysium.flora;

import com.mojang.serialization.MapCodec;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.RodBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A 6 px log that joins its neighbours on all six faces, like a fence post that also runs up and down.
 * No block entity: 64 connection states x waterlogged = 128 states per wood.
 *
 * A face connects by itself to another thin log, to any block in #minecraft:logs, to sturdy ground below, and to
 * anything that hangs from or stands on that face (attaches): lanterns, torches, chains, signs, buttons.
 *
 * Other blocks (planks, stone, fences, gates, panes) join only when a player puts the log or the block down, never
 * from a neighbour update alone. Generated trees stand against stone, soil and ruins, and must keep their shape when
 * something beside them changes. Once made, such a connection stays while the neighbour can still hold it.
 */
public class ThinLogBlock extends Block implements SimpleWaterloggedBlock {
    public static final MapCodec<ThinLogBlock> CODEC = simpleCodec(ThinLogBlock::new);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final Map<Direction, BooleanProperty> FACE = PipeBlock.PROPERTY_BY_DIRECTION;

    /** thin log -> its stripped form, filled in by ElysiumFlora at registration. */
    static final Map<Block, Block> STRIPPED = new HashMap<>();

    /** Soils: a log joins them only where the player clicked, or below. */
    public static final TagKey<Block> NOT_JOINED = tag("not_joined_by_thin_logs");
    /** Blocks that stand on a thin log, or hang under one, beyond those attaches() knows by class. */
    public static final TagKey<Block> STANDS_ON = tag("stands_on_thin_logs");
    public static final TagKey<Block> HANGS_FROM = tag("hangs_from_thin_logs");

    /** Holds lanterns, torches and hanging signs above and below, even before the log has grown an arm to them. */
    private static final VoxelShape SUPPORT = Block.box(5, 0, 5, 11, 16, 11);

    private static final VoxelShape CORE = Block.box(5, 5, 5, 11, 11, 11);
    private static final Map<Direction, VoxelShape> ARM = Map.of(
            Direction.NORTH, Block.box(5, 5, 0, 11, 11, 5),
            Direction.SOUTH, Block.box(5, 5, 11, 11, 11, 16),
            Direction.WEST, Block.box(0, 5, 5, 5, 11, 11),
            Direction.EAST, Block.box(11, 5, 5, 16, 11, 11),
            Direction.DOWN, Block.box(5, 0, 5, 11, 5, 11),
            Direction.UP, Block.box(5, 11, 5, 11, 16, 11));

    private final java.util.function.Function<BlockState, VoxelShape> shapes;

    public ThinLogBlock(Properties properties) {
        super(properties);
        BlockState s = this.stateDefinition.any().setValue(WATERLOGGED, false);
        for (BooleanProperty p : FACE.values()) s = s.setValue(p, false);
        this.registerDefaultState(s);
        this.shapes = this.getShapeForEachState(state -> {
            VoxelShape shape = CORE;
            for (Direction d : Direction.values()) {
                if (state.getValue(FACE.get(d))) shape = Shapes.or(shape, ARM.get(d));
            }
            return shape;
        }, WATERLOGGED);
    }

    @Override
    protected MapCodec<? extends ThinLogBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACE.get(Direction.NORTH), FACE.get(Direction.EAST), FACE.get(Direction.SOUTH),
                FACE.get(Direction.WEST), FACE.get(Direction.UP), FACE.get(Direction.DOWN), WATERLOGGED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return this.shapes.apply(state);
    }

    @Override
    protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return SUPPORT;
    }

    /** Two thin logs joined end to end hide each other's end faces, so a tree draws none of them. */
    @Override
    protected boolean skipRendering(BlockState state, BlockState neighbour, Direction direction) {
        return (reaches(state, direction) && reaches(neighbour, direction.getOpposite())) || super.skipRendering(state, neighbour, direction);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState out = state;
        for (Direction d : Direction.values()) out = out.setValue(FACE.get(rotation.rotate(d)), state.getValue(FACE.get(d)));
        return out;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState out = state;
        for (Direction d : Direction.values()) out = out.setValue(FACE.get(mirror.mirror(d)), state.getValue(FACE.get(d)));
        return out;
    }

    /** Joins thin logs and full logs. Shared with the tree decorators so worldgen and players agree. */
    public static boolean joins(BlockState neighbour) {
        return neighbour.getBlock() instanceof ThinLogBlock || neighbour.is(BlockTags.LOGS);
    }

    /** Whether the block n, lying in direction d from a thin log, is fixed to the log's face. */
    static boolean attaches(BlockState n, Direction d) {
        Block b = n.getBlock();
        if (b instanceof LanternBlock) return d == (n.getValue(LanternBlock.HANGING) ? Direction.DOWN : Direction.UP);
        if (b instanceof ChainBlock) return n.getValue(ChainBlock.AXIS) == d.getAxis();
        if (b instanceof RodBlock) return n.getValue(RodBlock.FACING) == d;
        if (b instanceof WallTorchBlock || b instanceof RedstoneWallTorchBlock || b instanceof WallSignBlock || b instanceof WallBannerBlock
                || b instanceof LadderBlock || b instanceof TripWireHookBlock) {
            return n.getValue(BlockStateProperties.HORIZONTAL_FACING) == d;
        }
        if (b instanceof WallHangingSignBlock) {
            return d.getAxis().isHorizontal() && n.getValue(WallHangingSignBlock.FACING).getAxis() != d.getAxis();
        }
        if (b instanceof FaceAttachedHorizontalDirectionalBlock) {
            return d == switch (n.getValue(FaceAttachedHorizontalDirectionalBlock.FACE)) {
                case FLOOR -> Direction.UP;
                case CEILING -> Direction.DOWN;
                case WALL -> n.getValue(FaceAttachedHorizontalDirectionalBlock.FACING);
            };
        }
        if (b instanceof BellBlock) {
            return switch (n.getValue(BellBlock.ATTACHMENT)) {
                case FLOOR -> d == Direction.UP;
                case CEILING -> d == Direction.DOWN;
                case SINGLE_WALL -> d == n.getValue(BellBlock.FACING).getOpposite();
                case DOUBLE_WALL -> d.getAxis() == n.getValue(BellBlock.FACING).getAxis();
            };
        }
        if (d == Direction.UP) {
            return b instanceof BaseTorchBlock || b instanceof StandingSignBlock || b instanceof BannerBlock || n.is(STANDS_ON);
        }
        return d == Direction.DOWN && n.is(HANGS_FROM);
    }

    /** Whether n, in direction d from a thin log, can hold a connection a player made: a sturdy face, or a fence, wall, pane or gate. */
    private static boolean canHold(BlockGetter level, BlockPos at, BlockState n, Direction d) {
        if (n.isFaceSturdy(level, at, d.getOpposite())) return true;
        if (!d.getAxis().isHorizontal()) return false;
        Block b = n.getBlock();
        return b instanceof FenceBlock || b instanceof WallBlock || b instanceof IronBarsBlock
                || (b instanceof FenceGateBlock && FenceGateBlock.connectsToDirection(n, d));
    }

    /** A player put a block down at pos: thin logs beside it reach out to it. Called on the server from BlockItemMixin. */
    public static void joinPlaced(Level level, BlockPos pos) {
        BlockState placed = level.getBlockState(pos);
        if (placed.isAir() || placed.getBlock() instanceof ThinLogBlock || placed.is(NOT_JOINED)) return;
        for (Direction d : Direction.values()) {
            BlockPos at = pos.relative(d);
            BlockState log = level.getBlockState(at);
            BooleanProperty face = FACE.get(d.getOpposite());
            if (log.getBlock() instanceof ThinLogBlock && !log.getValue(face) && canHold(level, pos, placed, d.getOpposite())) {
                level.setBlock(at, log.setValue(face, true), Block.UPDATE_ALL);
            }
        }
    }

    /** Whether state is a thin log, which holds torches, signs, buttons and ladders on its thin sides too. */
    public static boolean is(BlockState state) {
        return state.getBlock() instanceof ThinLogBlock;
    }

    /** Whether state is a thin log already reaching out through face, so that a fence there meets it. */
    public static boolean reaches(BlockState state, Direction face) {
        return is(state) && state.getValue(FACE.get(face));
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(ElysiumFlora.MOD_ID, path));
    }

    /** Connections for a thin log at pos from its neighbours; down also connects to sturdy ground. */
    public static BlockState connect(BlockState state, BlockGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            m.setWithOffset(pos, d);
            BlockState n = level.getBlockState(m);
            boolean on = joins(n) || (d == Direction.DOWN && n.isFaceSturdy(level, m, Direction.UP));
            state = state.setValue(FACE.get(d), on);
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = connect(this.defaultBlockState(), level, pos)
                .setValue(WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER));
        Direction toward = context.getClickedFace().getOpposite();
        for (Direction d : Direction.values()) {
            BlockPos at = pos.relative(d);
            BlockState n = level.getBlockState(at);
            if (attaches(n, d) || (canHold(level, at, n, d) && (d == toward || !n.is(NOT_JOINED)))) {
                state = state.setValue(FACE.get(d), true);
            }
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
                                     Direction direction, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
        if (state.getValue(WATERLOGGED)) {
            ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        BooleanProperty face = FACE.get(direction);
        return state.setValue(face, joins(neighbour) || attaches(neighbour, direction)
                || (state.getValue(face) && canHold(level, neighbourPos, neighbour, direction))
                || (direction == Direction.DOWN && neighbour.isFaceSturdy(level, neighbourPos, Direction.UP)));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        Block stripped = STRIPPED.get(this);
        if (stripped != null && stack.is(ItemTags.AXES)) {
            level.playSound(player, pos, SoundEvents.AXE_STRIP, SoundSource.BLOCKS, 1.0F, 1.0F);
            if (!level.isClientSide()) {
                level.setBlock(pos, stripped.withPropertiesOf(state), Block.UPDATE_ALL_IMMEDIATE);
                stack.hurtAndBreak(1, player, hand);
            }
            return InteractionResult.SUCCESS;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }
}
