package dev.elysium.fences;

import fuzs.diagonalblocks.common.api.v2.block.DiagonalBlock;
import fuzs.diagonalblocks.common.api.v2.block.StarCollisionBlock;
import fuzs.diagonalblocks.common.api.v2.block.type.DiagonalBlockTypeImpl;
import fuzs.diagonalblocks.common.api.v2.block.type.DiagonalBlockTypes;
import fuzs.diagonalblocks.common.api.v2.util.EightWayDirection;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Makes diagonal rails a rule for every fence, however it got there. Diagonal Fences itself only looks at fences a player
 * places. Here, land is gone over as it loads (old fences, generated ones), and any fence that is set or has a neighbour
 * change is gone over at the end of the tick (commands, contraptions, a block taken away between two posts).
 * A fence without a diagonal rail is always the ordinary block, so it keeps its snow.
 * Whether two posts join depends only on the blocks in the 3x3 round each, never on their rails, so one pass settles it.
 */
public final class Joining {
    /** Where the land is kept: chunks, or the 1:1 world's cubes. */
    public interface Land {
        /** The section at section coordinates, or null when it is not loaded. Never loads anything. */
        LevelChunkSection section(int x, int y, int z);
        /** Tells the players who already have the block. */
        void changed(BlockPos pos);
    }

    private static final Map<ServerLevel, Set<ChunkPos>> LOADED = new WeakHashMap<>();

    private Joining() {}

    static void init() {
        Touched.on = true;
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, fresh) -> LOADED.computeIfAbsent(level, l -> new java.util.LinkedHashSet<>()).add(chunk.getPos()));
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            Set<ChunkPos> waiting = LOADED.get(level);
            if (waiting != null) waiting.remove(chunk.getPos());
        });
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            loadedChunks(level);
            for (BlockPos pos : Touched.take(level)) {
                settle(level, pos);
                for (EightWayDirection side : EightWayDirection.getIntercardinalDirections()) settle(level, pos.offset(side.getX(), side.getY(), side.getZ()));
            }
            Touched.take(level); // what settling itself touched is settled
        });
    }

    /** The state a fence should have where it stands; the state given when it is no fence or already right. */
    public static BlockState joined(Level level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof FenceBlock)) return state;
        BlockState star = DiagonalBlockTypeImpl.NON_DIAGONAL_TO_DIAGONAL_BLOCK_STATES.getOrDefault(state, state);
        if (!(star.getBlock() instanceof DiagonalBlock block) || state.is(DiagonalBlockTypes.FENCE.getBlacklistTagKey())) return state;
        BlockState now = StarCollisionBlock.updateDiagonalProperties(block, star, level, pos, EightWayDirection.getIntercardinalDirections());
        BlockState ordinary = DiagonalBlockTypeImpl.DIAGONAL_TO_NON_DIAGONAL_BLOCK_STATES.get(now);
        if (ordinary == null) return now;
        return star == state ? ordinary : state; // an ordinary fence staying one keeps its snow
    }

    private static void settle(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return;
        BlockState old = level.getBlockState(pos), now = joined(level, pos, old);
        if (now != old) level.setBlock(pos, now, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void loadedChunks(ServerLevel level) {
        Set<ChunkPos> waiting = LOADED.get(level);
        if (waiting == null || waiting.isEmpty()) return;
        Land land = new Land() {
            @Override public LevelChunkSection section(int x, int y, int z) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                return chunk == null ? null : chunk.getSection(chunk.getSectionIndexFromSectionY(y));
            }
            @Override public void changed(BlockPos pos) { level.getChunkSource().blockChanged(pos); }
        };
        for (Iterator<ChunkPos> it = waiting.iterator(); it.hasNext(); ) {
            ChunkPos at = it.next();
            if (level.getChunkSource().getChunkNow(at.x(), at.z()) == null) continue; // still on its way
            it.remove();
            for (int y = level.getMinSectionY(); y <= level.getMaxSectionY(); y++) loaded(level, land, at.x(), y, at.z());
        }
    }

    /**
     * Joins the fences of a section that has just loaded, and those along the edges of its neighbours that waited for it.
     * Written straight into the section: nobody built anything, so the land does not count as changed. If it is never saved
     * for another reason, the same is worked out again on the next visit.
     */
    public static void loaded(ServerLevel level, Land land, int x, int y, int z) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            LevelChunkSection section = land.section(x + dx, y, z + dz);
            if (section == null || section.hasOnlyAir() || !section.maybeHas(s -> s.getBlock() instanceof FenceBlock)) continue;
            for (int bx = dx < 0 ? 15 : 0; bx <= (dx > 0 ? 0 : 15); bx++) for (int bz = dz < 0 ? 15 : 0; bz <= (dz > 0 ? 0 : 15); bz++) for (int by = 0; by < 16; by++) {
                BlockState old = section.getBlockState(bx, by, bz);
                if (!(old.getBlock() instanceof FenceBlock)) continue;
                BlockPos pos = new BlockPos((x + dx << 4) + bx, (y << 4) + by, (z + dz << 4) + bz);
                if (!surrounded(land, pos, y)) continue;
                BlockState now = joined(level, pos, old);
                if (now == old) continue;
                section.setBlockState(bx, by, bz, now);
                land.changed(pos);
            }
        }
    }

    /** Whether everything a fence looks at is loaded; judged too early it would lose rails, or gain some that do not belong. */
    private static boolean surrounded(Land land, BlockPos pos, int y) {
        for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2)
            if (land.section(pos.getX() + dx >> 4, y, pos.getZ() + dz >> 4) == null) return false;
        return true;
    }
}
