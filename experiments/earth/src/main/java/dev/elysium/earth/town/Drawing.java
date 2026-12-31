package dev.elysium.earth.town;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;

/** Blocks set down anywhere in the world before any of it is made, kept in cubes of 16. What is dug out is air; what nobody touched is null. */
final class Drawing {
    interface Lining { BlockState at(int x, int y, int z); }
    interface Ground { int at(int x, int z); }

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    /** Marks earth that was only faced because something beside it was dug out: it gives way to any other hollow. */
    private static final int FACING = 0x8000;

    private final Long2ObjectOpenHashMap<char[]> cubes = new Long2ObjectOpenHashMap<>();
    private final Reference2IntOpenHashMap<BlockState> numbers = new Reference2IntOpenHashMap<>();
    private final List<BlockState> states = new ArrayList<>();
    private final Long2IntOpenHashMap tops = new Long2IntOpenHashMap(), crowns = new Long2IntOpenHashMap(), dry = new Long2IntOpenHashMap();

    Drawing() { states.add(null); tops.defaultReturnValue(Towns.NOTHING); crowns.defaultReturnValue(Towns.NOTHING); dry.defaultReturnValue(Towns.NOTHING); }

    private static long key(int cx, int cy, int cz) { return BlockPos.asLong(cx, cy, cz); }
    private static int in(int x, int y, int z) { return ((y & 15) << 4 | z & 15) << 4 | x & 15; }
    private static long flat(int x, int z) { return (long) x << 32 | z & 0xFFFFFFFFL; }

    void set(int x, int y, int z, BlockState s) { put(x, y, z, s, 0); }

    private void put(int x, int y, int z, BlockState s, int flag) {
        int n = numbers.getInt(s);
        if (n == 0) { n = states.size(); numbers.put(s, n); states.add(s); }
        cubes.computeIfAbsent(key(x >> 4, y >> 4, z >> 4), k -> new char[4096])[in(x, y, z)] = (char) (n | flag);
    }

    void dig(int x, int y, int z) { set(x, y, z, AIR); }

    BlockState get(int x, int y, int z) {
        char[] c = cubes.get(key(x >> 4, y >> 4, z >> 4));
        return c == null ? null : states.get(c[in(x, y, z)] & 0x7FFF);
    }

    boolean open(int x, int y, int z) { return get(x, y, z) == AIR; }

    /** Whether something solid was put here. */
    boolean solid(int x, int y, int z) { return Held.solid(get(x, y, z)); }

    /** Faces the earth around every hollow, up to the ground, joins up walls and bars, and notes what stands above ground. */
    void finish(Lining lining, Ground ground) {
        List<int[]> faces = new ArrayList<>(), joints = new ArrayList<>();
        for (var e : cubes.long2ObjectEntrySet()) {
            int x0 = BlockPos.getX(e.getLongKey()) << 4, y0 = BlockPos.getY(e.getLongKey()) << 4, z0 = BlockPos.getZ(e.getLongKey()) << 4;
            char[] c = e.getValue();
            for (int i = 0; i < 4096; i++) {
                if (c[i] == 0) continue;
                BlockState s = states.get(c[i]);
                int x = x0 + (i & 15), y = y0 + (i >> 8), z = z0 + (i >> 4 & 15);
                long top = flat(x >> 4, z >> 4);
                tops.put(top, Math.max(tops.get(top), y));
                if (s.getBlock() instanceof CrossCollisionBlock || s.getBlock() instanceof WallBlock) joints.add(new int[]{x, y, z});
                if (Held.solid(s) && y > crowns.get(flat(x, z))) crowns.put(flat(x, z), y);
                if (s.isSolidRender()) continue;
                if (!s.isAir() && !s.getFluidState().isEmpty()) continue;
                for (Direction d : Direction.values()) {
                    int a = x + d.getStepX(), b = y + d.getStepY(), f = z + d.getStepZ();
                    if (get(a, b, f) == null) faces.add(new int[]{a, b, f});
                }
            }
        }
        for (int[] p : faces) if (get(p[0], p[1], p[2]) == null && p[1] <= ground.at(p[0], p[2])) put(p[0], p[1], p[2], lining.at(p[0], p[1], p[2]), FACING);
        for (int[] p : joints) set(p[0], p[1], p[2], join(get(p[0], p[1], p[2]), p[0], p[1], p[2]));
    }

    private BlockState join(BlockState s, int x, int y, int z) {
        int joined = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState n = get(x + d.getStepX(), y, z + d.getStepZ());
            boolean to = n != null && (n.getBlock() instanceof CrossCollisionBlock || n.getBlock() instanceof WallBlock || n.isSolidRender());
            if (to) joined++;
            if (s.getBlock() instanceof WallBlock) s = s.setValue(switch (d) { case NORTH -> WallBlock.NORTH; case SOUTH -> WallBlock.SOUTH; case EAST -> WallBlock.EAST; default -> WallBlock.WEST; }, to ? WallSide.LOW : WallSide.NONE);
            else s = s.setValue(CrossCollisionBlock.PROPERTY_BY_DIRECTION.get(d), to);
        }
        return s.getBlock() instanceof WallBlock ? s.setValue(WallBlock.UP, true) : s;
    }

    /** Writes a column of 16 over what is there. {@code hollow} marks what earlier diggings opened and no facing may close. */
    void column(int x, int z, int y0, BlockState[] out, boolean[] hollow) {
        for (int n = 0; n < 16; n++) {
            char[] c = cubes.get(key(x >> 4, y0 + n >> 4, z >> 4));
            if (c == null) { n += 15 - (y0 + n & 15); if ((y0 & 15) == 0) return; continue; }
            int v = c[in(x, y0 + n, z)];
            if (v == 0 || (v & FACING) != 0 && hollow[n]) continue;
            out[n] = states.get(v & 0x7FFF);
            hollow[n] = (v & FACING) == 0;
        }
    }

    /** The highest block set in a square of 16, or nothing. */
    int top(int cx, int cz) { return tops.get(flat(cx, cz)); }
    /** The highest block in a column that is not air or a plant, or nothing. */
    int crown(int x, int z) { return crowns.get(flat(x, z)); }
    /** Keeps water out of a column up to a height, as walls round it do. */
    void dry(int x, int z, int y) { dry.put(flat(x, z), y); }
    /** How high a column is kept dry, or nothing. */
    int dry(int x, int z) { return dry.get(flat(x, z)); }
    int size() { return cubes.size(); }
    int kinds() { return states.size(); }
}
