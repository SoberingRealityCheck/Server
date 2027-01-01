package dev.elysium.pottery;

import com.mojang.serialization.MapCodec;
import dev.elysium.pottery.clay.Pot;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A pot set down. Breaking it only picks it up again. */
public final class PotBlock extends BaseEntityBlock {
    private static final VoxelShape PLAIN = Block.box(4, 0, 4, 12, 8, 12);

    public PotBlock(Properties p) { super(p); }

    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(PotBlock::new); }
    @Override protected RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new PotEntity(pos, state); }

    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
        if (!(level.getBlockEntity(pos) instanceof PotEntity e) || e.pot() == null) return PLAIN;
        Pot p = e.pot();
        float r = p.widest(), x = 8 + e.x(), z = 8 + e.z();
        return Block.box(Math.max(0, x - r), 0, Math.max(0, z - r), Math.min(16, x + r), p.height(), Math.min(16, z + r));
    }

    /** It stands where it was put, not in the middle, and faces whoever put it there: no two in a row alike. */
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level.getBlockEntity(pos) instanceof PotEntity e && e.pot() != null) {
            float room = Math.max(0, 8 - e.pot().widest() - .25f);
            var spot = PotItem.spot();
            float x = spot == null ? 0 : Math.clamp((float) (spot.x - pos.getX() - .5) * 16, -room, room), z = spot == null ? 0 : Math.clamp((float) (spot.z - pos.getZ() - .5) * 16, -room, room);
            e.stand(x, z, by == null ? 0 : 180 - by.getYRot());
        }
    }

    @Override protected List<ItemStack> getDrops(BlockState state, LootParams.Builder loot) {
        return loot.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof PotEntity e && e.pot() != null ? List.of(e.asItem()) : List.of();
    }
    @Override protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean all) {
        return level.getBlockEntity(pos) instanceof PotEntity e && e.pot() != null ? e.asItem() : super.getCloneItemStack(level, pos, state, all);
    }
}
