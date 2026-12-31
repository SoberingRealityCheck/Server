package dev.elysium.earth.town;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.HangingRootsBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Takes away what hangs in the air. Decay is drawn block by block, so it leaves crumbs that touch nothing: a bit of floor
 * between two holes, turf on it, a stretch of wall over a gap. Pieces of up to {@link #MOST} blocks that touch neither the
 * ground nor anything larger by a face have come down, and plants go with what they stood on.
 *
 * Whether a piece hangs depends on the whole piece alone, never on which cube asks, so neighbouring cubes agree.
 *
 * Until the kind "high crumbs" nothing above {@link #HIGH} was ever taken away. What people had seen there stays.
 */
final class Held {
    /** Anything larger stands by itself: following it further would cost more than it finds. */
    private static final int MOST = 1200;
    private static final int KEPT = 1024;
    /** The highest y a packed position holds. */
    private static final int HIGH = 2047;
    /** Within this of land people had seen, high crumbs stay: a stash or a find is placed by what is up to 28 blocks round it. */
    private static final int SEEN = 32;
    /** Down first: most things stand on something. */
    private static final Direction[] SIDES = Direction.values();
    private static final byte STANDS = 1, HANGS = 2;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** A cube as the ruins are drawn, and what is known of its blocks. {@code blocks} is null where nothing is built. */
    private static final class Cube {
        final int cx, cy, cz;
        final BlockState[] blocks;
        /** Written by any thread that finds out; all find the same. */
        final byte[] known;
        Cube(int cx, int cy, int cz, BlockState[] blocks) { this.cx = cx; this.cy = cy; this.cz = cz; this.blocks = blocks; known = blocks == null ? null : new byte[4096]; }
    }

    private final Towns towns;
    private final Ruins ruins;
    private final Towns.Land land;
    private final AtomicReferenceArray<Cube> kept = new AtomicReferenceArray<>(KEPT);

    Held(Towns towns, Ruins ruins, Towns.Land land) { this.towns = towns; this.ruins = ruins; this.land = land; }

    private Cube cube(int cx, int cy, int cz) {
        int slot = (cx * 73 + cy * 31 + cz * 1181) & KEPT - 1;
        Cube c = kept.getAcquire(slot);
        if (c != null && c.cx == cx && c.cy == cy && c.cz == cz) return c;
        c = new Cube(cx, cy, cz, draw(cx << 4, cy << 4, cz << 4));
        kept.setRelease(slot, c);
        return c;
    }

    private BlockState[] draw(int x0, int y0, int z0) {
        Tile t = towns.tile(0, x0, z0);
        if (t.level < 0) return null;
        BlockState[] all = null, column = new BlockState[16];
        for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            Arrays.fill(column, null);
            ruins.column(t, x0 + lx, z0 + lz, y0, column);
            for (int n = 0; n < 16; n++) if (column[n] != null) {
                if (all == null) all = new BlockState[4096];
                all[(n << 4 | lz) << 4 | lx] = column[n];
            }
        }
        return all;
    }

    private static int in(int x, int y, int z) { return ((y & 15) << 4 | z & 15) << 4 | x & 15; }

    /** Whether it carries itself and others, unlike plants, water and air. */
    static boolean solid(BlockState s) { return s != null && !s.isAir() && s.getFluidState().isEmpty() && !plant(s); }

    static boolean plant(BlockState s) {
        Block b = s.getBlock();
        return b instanceof VegetationBlock || b instanceof VineBlock || b instanceof CarpetBlock || b instanceof HangingRootsBlock || s.canBeReplaced() && !s.isAir() && s.getFluidState().isEmpty();
    }

    /** What stands at a place in the end: null where the land is left alone, air where it is dug out. */
    BlockState at(int x, int y, int z) { return at(cube(x >> 4, y >> 4, z >> 4), x, y, z); }

    private BlockState at(Cube c, int x, int y, int z) {
        int i = in(x, y, z);
        BlockState s = c.blocks == null ? null : c.blocks[i];
        if (s == null || c.known[i] == STANDS || s.isAir()) return s;
        if (solid(s)) return stands(c, x, y, z) ? s : gone(x, y, z);
        return !plant(s) || grows(s, x, y, z, 0) ? s : gone(x, y, z);
    }

    private BlockState gone(int x, int y, int z) { return y <= land.surfaceY(x, z) ? AIR : null; }

    /** Sixteen blocks of a column from any height up. */
    void column(int x, int y0, int z, BlockState[] out) {
        Cube c = null;
        for (int n = 0; n < 16; n++) {
            int y = y0 + n;
            if (c == null || (y & 15) == 0) c = cube(x >> 4, y >> 4, z >> 4);
            out[n] = at(c, x, y, z);
        }
    }

    private boolean stands(Cube c, int x, int y, int z) {
        byte known = c.known[in(x, y, z)];
        return known != 0 ? known == STANDS : follow(c, x, y, z);
    }

    /** Follows a piece from block to block until it is known to stand, or all of it is seen. */
    private boolean follow(Cube c, int x, int y, int z) {
        LongArrayList piece = new LongArrayList();
        LongOpenHashSet seen = new LongOpenHashSet();
        // Heights are packed from y0 up: a packed one ends at 2047, and a piece of MOST blocks reaches no further than that from where it starts.
        int y0 = y, high = y;
        long first = BlockPos.asLong(x, 0, z);
        piece.add(first);
        seen.add(first);
        boolean stands = false;
        for (int n = 0; n < piece.size() && !stands; n++) {
            long at = piece.getLong(n);
            for (Direction d : SIDES) {
                int px = BlockPos.getX(at) + d.getStepX(), py = y0 + BlockPos.getY(at) + d.getStepY(), pz = BlockPos.getZ(at) + d.getStepZ();
                if (c.cx != px >> 4 || c.cy != py >> 4 || c.cz != pz >> 4) c = cube(px >> 4, py >> 4, pz >> 4);
                int i = in(px, py, pz);
                BlockState s = c.blocks == null ? null : c.blocks[i];
                if (s != null && c.known[i] == STANDS) { stands = true; break; }
                if (s == null) { if (py <= land.surfaceY(px, pz)) { stands = true; break; } continue; }
                if (!solid(s)) continue;
                long next = BlockPos.asLong(px, py - y0, pz);
                if (seen.add(next)) { piece.add(next); high = Math.max(high, py); }
            }
            stands |= piece.size() > MOST;
        }
        if (!stands && high > HIGH) stands = known(piece);
        byte found = stands ? STANDS : HANGS;
        for (int n = 0; n < piece.size(); n++) {
            long at = piece.getLong(n);
            int px = BlockPos.getX(at), py = y0 + BlockPos.getY(at), pz = BlockPos.getZ(at);
            if (c.cx != px >> 4 || c.cy != py >> 4 || c.cz != pz >> 4) c = cube(px >> 4, py >> 4, pz >> 4);
            if (c.known != null) c.known[in(px, py, pz)] = found;
        }
        return stands;
    }

    /** Whether people had been by a high piece while it still hung there. */
    private boolean known(LongArrayList piece) {
        LongOpenHashSet asked = new LongOpenHashSet();
        for (int n = 0; n < piece.size(); n++) {
            int x = BlockPos.getX(piece.getLong(n)) >> 4, z = BlockPos.getZ(piece.getLong(n)) >> 4;
            if (asked.add(BlockPos.asLong(x, 0, z)) && land.older("high crumbs", (x << 4) + 8, (z << 4) + 8, SEEN + 8)) return true;
        }
        return false;
    }

    private boolean firm(int x, int y, int z, Direction side) {
        BlockState s = at(x, y, z);
        return s == null ? y <= land.surfaceY(x, z) : solid(s) && s.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, side);
    }

    /** Whether a plant of the ruins has what it stands or hangs on. */
    private boolean grows(BlockState s, int x, int y, int z, int up) {
        if (s.getBlock() instanceof HangingRootsBlock) return firm(x, y + 1, z, Direction.DOWN);
        if (s.is(Blocks.SHORT_GRASS)) { BlockState under = at(x, y - 1, z); return under == null ? y - 1 <= land.surfaceY(x, z) : soil(under); }
        if (s.is(Blocks.GLOW_LICHEN)) {
            for (Direction d : SIDES) if (s.getValue(MultifaceBlock.getFaceProperty(d)) && !firm(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ(), d.getOpposite())) return false;
            return true;
        }
        if (!(s.getBlock() instanceof VineBlock)) return firm(x, y - 1, z, Direction.UP);
        for (Direction d : Direction.Plane.HORIZONTAL) if (s.getValue(VineBlock.getPropertyForFace(d))) {
            if (firm(x + d.getStepX(), y, z + d.getStepZ(), d.getOpposite())) return true;
            // It may hang from a vine above it.
            Cube c = cube(x >> 4, y + 1 >> 4, z >> 4);
            BlockState over = c.blocks == null ? null : c.blocks[in(x, y + 1, z)];
            if (up < 12 && over != null && over.getBlock() instanceof VineBlock && over.getValue(VineBlock.getPropertyForFace(d)) && grows(over, x, y + 1, z, up + 1)) return true;
        }
        return false;
    }

    /** The top half of a tall plant. */
    static boolean upper(BlockState s) { return s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER; }

    /**
     * Whether a plant that the land had put here, before the town was built over it, still has its ground: not where a
     * floor or a hole has taken it, nor half of a tall one.
     */
    boolean spares(BlockState s, int x, int y, int z) {
        boolean tall = s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF), upper = upper(s);
        if (tall && !upper && at(x, y + 1, z) != null) return false;
        BlockState under = at(x, y - 1, z);
        if (!upper) return under == null || soil(under);
        return under == null && ((under = at(x, y - 2, z)) == null || soil(under));
    }

    private static boolean soil(BlockState s) {
        return s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.MUD);
    }
}
