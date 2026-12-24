package dev.elysium.atlas.geo;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** A crack in the hot ground: steams all the time, and as a geyser erupts on a fixed cycle. Particles only, client side. */
public final class VentBlock extends BaseEntityBlock {
    public enum Geyser implements StringRepresentable {
        NONE("none", 0, 0), SMALL("small", 420, 14), OLD_FAITHFUL("old_faithful", 300, 30), TALL("tall", 900, 36);
        public final int everySeconds, height;
        private final String id;
        Geyser(String id, int everySeconds, int height) { this.id = id; this.everySeconds = everySeconds; this.height = height; }
        @Override public String getSerializedName() { return id; }
        static Geyser of(int everySeconds, int height) {
            Geyser best = SMALL;
            for (Geyser g : values()) if (g != NONE && Math.abs(g.height - height) < Math.abs(best.height - height)) best = g;
            return best;
        }
    }

    public static final EnumProperty<Geyser> GEYSER = EnumProperty.create("geyser", Geyser.class);
    private static final MapCodec<VentBlock> CODEC = simpleCodec(VentBlock::new);

    public VentBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(GEYSER, Geyser.NONE));
    }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(GEYSER); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new VentEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? createTickerHelper(type, Vents.TYPE, VentEntity::clientTick) : null;
    }
}
