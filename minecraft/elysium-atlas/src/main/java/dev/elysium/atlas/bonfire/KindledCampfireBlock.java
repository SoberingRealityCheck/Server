package dev.elysium.atlas.bonfire;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;

/** A campfire in every way, burning gold and shedding embers that drift towards {@link #LEAN}. */
public final class KindledCampfireBlock extends CampfireBlock {
    public static final IntegerProperty LEAN = IntegerProperty.create("lean", 0, 16);
    /** How often a bonfire looks again for its gate. */
    private static final int LOOK = 100;

    KindledCampfireBlock(Properties properties) { super(true, 1, properties); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LEAN);
    }

    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return new ItemStack(Items.CAMPFIRE);
    }

    /** An empty hand, or the way-home bone, is resting: it moves where the player wakes, and relights the bone. */
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        ItemStack held = player.getMainHandItem();
        if (!state.getValue(LIT) || !held.isEmpty() && !(held.getItem() instanceof ReturnBone)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && level instanceof ServerLevel world) {
            if (!(server.isSecondaryUseActive() && held.isEmpty() && Travel.open(server, world, pos))) Rest.rest(server, world, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        BlockEntityTicker<T> campfire = super.getTicker(level, state, type);
        return (world, pos, now, entity) -> {
            if (campfire != null) campfire.tick(world, pos, now, entity);
            if (world instanceof ServerLevel server) {
                if (world.getGameTime() % 20 == 0 && Bonfire.aboard(world, pos)) {
                    Bonfire.unkindle(server, pos, now);
                    return;
                }
                if (Math.floorMod(world.getGameTime() + pos.hashCode(), LOOK) == 0) Bonfire.point(server, pos);
            } else if (now.getValue(LIT)) {
                shed(world, pos, now.getValue(LEAN), world.getRandom());
            }
        };
    }

    /** A steady supply of gold dust, seen as far off as the smoke is. */
    private static void shed(Level level, BlockPos pos, int lean, RandomSource random) {
        Vec3 way = Bonfire.toward(lean);
        for (int i = random.nextInt(2); i < 3; i++) {
            level.addAlwaysVisibleParticle(Bonfire.EMBER, true,
                    pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.7, pos.getY() + 0.5 + random.nextDouble() * 0.6,
                    pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.7, way.x, 0, way.z);
        }
    }
}
