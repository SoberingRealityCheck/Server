package dev.elysium.timber;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One tree coming down: its wood goes within a second, outward from the cut, and drops where the player cut. Its leaves
 * then wither as the game would have them do, with their usual drops, only within seconds instead of minutes.
 */
final class Felling {
    private static final List<Felling> NOW = new ArrayList<>();
    private static final int WOOD_TICKS = 20, LEAF_TICKS = 60;
    /** Break effects a tick: enough to hear and see, not a sound for each of 900 logs. */
    private static final int EFFECTS = 4;
    /** Logs for each point of wear, so that one big tree does not use up an axe. */
    private static final int LOGS_PER_WEAR = 4;

    private final ServerLevel level;
    private final ServerPlayer player;
    private final BlockPos cut;
    private final ItemStack tool;
    private final boolean free;
    private final List<BlockPos> wood = new ArrayList<>();
    private final List<BlockPos> leaves;
    private final List<ItemStack> drops = new ArrayList<>();
    private int down, leaf, wait = 8, sweeps = 3;

    private Felling(ServerLevel level, ServerPlayer player, BlockPos cut, int[] logs) {
        this.level = level;
        this.player = player;
        this.cut = cut;
        this.tool = player.getMainHandItem().copy();
        this.free = player.hasInfiniteMaterials();
        for (int p : logs) if (p != TreeShape.pack(0, 0, 0)) wood.add(cut.offset(TreeShape.x(p), TreeShape.y(p), TreeShape.z(p)));
        this.leaves = crown();
    }

    static void start(ServerLevel level, ServerPlayer player, BlockPos cut, int[] logs) {
        Felling f = new Felling(level, player, cut, logs);
        NOW.add(f);
        ItemStack axe = player.getMainHandItem();
        // the game still takes one for the cut itself
        int wear = Math.min(f.wood.size() / LOGS_PER_WEAR, axe.getMaxDamage() - axe.getDamageValue() - 2);
        if (!f.free && axe.isDamageableItem() && wear > 0) axe.hurtAndBreak(wear, player, InteractionHand.MAIN_HAND);
    }

    static void tick() { NOW.removeIf(f -> !f.step()); }

    /** The server is stopping: no half trees. Leaves are left to the game. */
    static void finish() {
        for (Felling f : NOW) if (f.down < f.wood.size()) f.fell(f.wood.size());
        NOW.clear();
    }

    private boolean step() {
        if (down < wood.size()) {
            fell(Math.max(3, (wood.size() + WOOD_TICKS - 1) / WOOD_TICKS));
            return true;
        }
        if (wait-- > 0) return true;
        int end = Math.min(leaves.size(), leaf + Math.max(4, leaves.size() / LEAF_TICKS));
        for (; leaf < end; leaf++) wither(leaves.get(leaf));
        if (leaf < leaves.size()) return true;
        leaf = 0;
        wait = 10;
        return --sweeps > 0;
    }

    private void fell(int count) {
        for (int i = 0; i < count && down < wood.size(); i++, down++) {
            BlockPos pos = wood.get(down);
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.LOGS)) continue;
            if (!free) {
                for (ItemStack drop : Block.getDrops(state, level, pos, null, player, tool)) gather(drop);
                player.awardStat(Stats.BLOCK_MINED.get(state.getBlock()));
            }
            if (i < EFFECTS) level.levelEvent(2001, pos, Block.getId(state));
            level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
        }
        if (down < wood.size()) return;
        for (ItemStack drop : drops) Block.popResource(level, cut, drop);
        drops.clear();
    }

    private void gather(ItemStack drop) {
        for (ItemStack have : drops) {
            if (!ItemStack.isSameItemSameComponents(have, drop)) continue;
            int more = Math.min(drop.getCount(), have.getMaxStackSize() - have.getCount());
            have.grow(more);
            drop.shrink(more);
        }
        if (!drop.isEmpty()) drops.add(drop);
    }

    /** A leaf whose way to the nearest wood is gone falls now; one that a neighbour's branch holds stays. */
    private void wither(BlockPos pos) {
        if (!level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (state.is(BlockTags.LEAVES) && WorldCells.natural(state) && state.getValue(LeavesBlock.DISTANCE) == 7) {
            state.randomTick(level, pos, level.getRandom());
        }
    }

    /** Natural leaves within the seven steps that wood holds them, in random order. */
    private List<BlockPos> crown() {
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> out = new ArrayList<>(), edge = new ArrayList<>(wood);
        edge.add(cut);
        for (int d = 0; d < 7; d++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos p : edge) {
                for (Direction way : Direction.values()) {
                    BlockPos q = p.relative(way);
                    if (seen.contains(q) || !level.isLoaded(q)) continue;
                    BlockState state = level.getBlockState(q);
                    if (state.is(BlockTags.LEAVES) && WorldCells.natural(state) && seen.add(q)) next.add(q);
                }
            }
            out.addAll(next);
            edge = next;
        }
        Collections.shuffle(out, new Random(cut.hashCode()));
        return out;
    }
}
