package dev.elysium.netherlife;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A root that has had a drink and reaches out: in one of eight directions, the way whoever gave it the drink was facing, until it
 * meets something solid or has no more in it. After a while it draws back from the tip, and what it grew through is as it was.
 * Each block only knows the one it grew from, so it all works the same after a restart.
 */
public final class Reach extends BaseEntityBlock {
    /** 3 where it comes out of the wood, 1 at the tip. */
    public static final IntegerProperty GIRTH = IntegerProperty.create("girth", 1, 3);
    private static final VoxelShape[] SHAPES = {Block.box(1, 11, 1, 15, 16, 15), Block.box(0, 8, 0, 16, 16, 16), Block.box(0, 4, 0, 16, 16, 16)};
    private static final MapCodec<Reach> CODEC = simpleCodec(Reach::new);
    private static final int[][] WAYS = {{0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}};       // from south, the way yaw turns

    public Reach(Properties p) { super(p); registerDefaultState(stateDefinition.any().setValue(GIRTH, 1)); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(GIRTH); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Joint(pos, state); }
    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) { return SHAPES[s.getValue(GIRTH) - 1]; }

    /** One block of it. */
    public static final class Joint extends BlockEntity {
        private int way, left;
        private boolean side;
        private long until;
        private BlockPos parent = BlockPos.ZERO;
        private BlockState before = Blocks.AIR.defaultBlockState();
        private boolean back;

        public Joint(BlockPos pos, BlockState state) { super(Netherlife.JOINT, pos, state); }

        @Override
        protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            out.putInt("Way", way); out.putInt("Left", left); out.putBoolean("Side", side); out.putLong("Until", until);
            out.store("Parent", BlockPos.CODEC, parent);
            out.store("Before", BlockState.CODEC, before);
        }
        @Override
        protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in);
            way = in.getIntOr("Way", 0); left = in.getIntOr("Left", 0); side = in.getBooleanOr("Side", false); until = in.getLongOr("Until", 0);
            parent = in.read("Parent", BlockPos.CODEC).orElse(BlockPos.ZERO);
            before = in.read("Before", BlockState.CODEC).orElse(Blocks.AIR.defaultBlockState());
        }

        /** However it goes, by hand or by itself, what was there before comes back: no hole stays in the lava. */
        @Override
        public void preRemoveSideEffects(BlockPos pos, BlockState state) {
            super.preRemoveSideEffects(pos, state);
            if (back || !(level instanceof ServerLevel l)) return;
            l.getServer().execute(() -> { if (l.isLoaded(pos) && free(l.getBlockState(pos))) { l.setBlock(pos, before, 3); if (l.getBlockEntity(parent) instanceof Joint) l.scheduleTick(parent, Netherlife.REACH, 20); } });
        }
    }

    /** What it grows through: air, and lava or water. */
    private static boolean free(BlockState s) { return s.isAir() || s.getBlock() instanceof LiquidBlock; }

    /** The cell after this one. Slantwise it goes by turns along and across, so that one can walk it. */
    private static BlockPos next(BlockPos at, int way, boolean side) {
        int[] w = WAYS[way];
        return w[0] == 0 || w[1] == 0 ? at.offset(w[0], 0, w[1]) : side ? at.offset(0, 0, w[1]) : at.offset(w[0], 0, 0);
    }

    public static int way(float yaw) { return Math.floorMod(Math.round(yaw / 45), 8); }

    /** Gives the root at this block a drink; false if there is nowhere to go that way. */
    public static boolean drink(ServerLevel level, BlockPos at, int way, int length, Entity by) {
        if (!Pulse.carries(level.getBlockState(at))) return false;
        BlockPos p = at.immutable();
        boolean side = false;
        // through its own wood to where it comes out
        for (int i = 0; i < 40; i++) {
            BlockPos q = next(p, way, side);
            side = !side;
            if (!level.isLoaded(q)) return false;
            BlockState s = level.getBlockState(q);
            if (Pulse.carries(s)) { p = q; continue; }
            if (!free(s) || i > 12 && !(level.getBlockState(p).getBlock() instanceof Reach)) return false;
            Pulse.start(level, at, Pulse.Kind.DRINK, by);
            return grow(level, p, q, way, side, length);
        }
        return false;
    }

    private static boolean grow(ServerLevel level, BlockPos from, BlockPos to, int way, boolean side, int left) {
        BlockState before = level.getBlockState(to);
        // what merely flows by there will flow back by itself
        if (!before.isAir() && !before.getFluidState().isSource()) before = Blocks.AIR.defaultBlockState();
        level.setBlock(to, Netherlife.REACH.defaultBlockState().setValue(GIRTH, Math.clamp(1 + left / 5, 1, 3)), 3);
        if (!(level.getBlockEntity(to) instanceof Joint j)) return false;
        j.way = way; j.side = side; j.left = left - 1; j.parent = from; j.before = before;
        j.setChanged();
        level.playSound(null, to, SoundEvents.ROOTS_PLACE, SoundSource.BLOCKS, 1, 0.6f + level.getRandom().nextFloat() * 0.3f);
        crumbs(level, to, 5);
        level.scheduleTick(to, Netherlife.REACH, 2 + level.getRandom().nextInt(3));
        return true;
    }

    private static void crumbs(ServerLevel level, BlockPos p, int n) { level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(p)), p.getX() + 0.5, p.getY() + 0.6, p.getZ() + 0.5, n, 0.3, 0.2, 0.3, 0.05); }

    /** Only the tip ever does anything: it grows, waits, and goes, and then the one behind it is the tip. */
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource r) {
        if (!(level.getBlockEntity(pos) instanceof Joint j)) return;
        if (j.left > 0) {
            BlockPos to = next(pos, j.way, j.side);
            if (level.isLoaded(to) && free(level.getBlockState(to))) {
                if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(to).deflate(0.05)).isEmpty() && !level.getFluidState(to).is(net.minecraft.tags.FluidTags.LAVA)) { level.scheduleTick(pos, this, 5); return; }
                if (grow(level, pos, to, j.way, !j.side, j.left)) { j.left = 0; j.setChanged(); return; }
            }
            j.left = 0;
        }
        long now = level.getGameTime();
        if (j.until == 0) { j.until = now + 1200 + r.nextInt(1200); j.setChanged(); level.scheduleTick(pos, this, (int) (j.until - now)); return; }
        if (now < j.until) { level.scheduleTick(pos, this, (int) Math.min(200, j.until - now)); return; }
        // it holds while somebody stands on it
        if (now < j.until + 1200 && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(1, 0.6, 1).move(0, 0.6, 0), e -> e instanceof net.minecraft.world.entity.player.Player).isEmpty()) { crumbs(level, pos, 3); level.scheduleTick(pos, this, 15); return; }
        crumbs(level, pos, 6);
        level.playSound(null, pos, SoundEvents.ROOTS_BREAK, SoundSource.BLOCKS, 0.7f, 0.7f);
        BlockPos parent = j.parent;
        j.back = true;
        level.setBlock(pos, j.before, 3);
        if (level.isLoaded(parent) && level.getBlockEntity(parent) instanceof Joint p) { p.left = 0; p.until = now; p.setChanged(); level.scheduleTick(parent, this, 3); }
    }
}
