package dev.elysium.earth.gen;

import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** The blocks of one large thing built, gathered while it is drawn and then handed out by cube, near and far. */
final class Masonry {
    static final BlockState AIR = Blocks.AIR.defaultBlockState();

    /** Heights are kept from here: a packed position ends at 2,047, below much of the Rockies. */
    private final int base;
    private final Long2ObjectOpenHashMap<BlockState> at = new Long2ObjectOpenHashMap<>();
    private final Map<Long, List<CompoundTag>> tags = new HashMap<>();
    private final Map<Long, List<GateHall.Block>> cubes = new HashMap<>();
    private final Long2IntOpenHashMap roofs = new Long2IntOpenHashMap();
    private int highest;

    Masonry(int base) { this.base = base; highest = base; }

    /** How high water stands in a column, or NOTHING; null where there is none anywhere. Rooms below it are full of it. */
    IntBinaryOperator water;

    void put(int x, int y, int z, BlockState state) { at.put(BlockPos.asLong(x, y - base, z), state); }
    BlockState get(int x, int y, int z) { return at.get(BlockPos.asLong(x, y - base, z)); }

    boolean solid(int x, int y, int z) { BlockState state = get(x, y, z); return state != null && state.isSolidRender(); }

    interface Each { void at(int x, int y, int z, BlockState state); }

    /** Every block put so far, in no order. Nothing may be put while it runs. */
    void each(Each each) {
        for (var e : at.long2ObjectEntrySet()) each.at(BlockPos.getX(e.getLongKey()), BlockPos.getY(e.getLongKey()) + base, BlockPos.getZ(e.getLongKey()), e.getValue());
    }

    /** What a block keeps beside its state: a chest's loot, a spawner's wave. */
    void tag(int x, int y, int z, CompoundTag tag) {
        tag.putInt("x", x); tag.putInt("y", y); tag.putInt("z", z);
        tags.computeIfAbsent(BlockPos.asLong(x >> 4, y >> 4, z >> 4), k -> new ArrayList<>()).add(tag);
    }

    private final Map<Long, List<CompoundTag>> beings = new HashMap<>();

    /** Sets someone down, standing on the floor of a block. */
    void live(int x, int y, int z, CompoundTag being) {
        net.minecraft.nbt.ListTag at = new net.minecraft.nbt.ListTag();
        for (double d : new double[]{x + 0.5, y, z + 0.5}) at.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        being.put("Pos", at);
        // Whoever rides it is added to the world at a place of its own.
        for (net.minecraft.nbt.Tag rider : being.getListOrEmpty("Passengers")) if (rider instanceof CompoundTag one) one.put("Pos", at.copy());
        beings.computeIfAbsent(BlockPos.asLong(x >> 4, y >> 4, z >> 4), k -> new ArrayList<>()).add(being);
    }

    void beings(int cx, int cy, int cz, List<CompoundTag> entities) { for (CompoundTag tag : beings.getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) entities.add(tag.copy()); }

    /** Joins or clears loose pieces and sorts everything into cubes. Nothing may be put afterwards.
     *  @param ground height of the ground as dug, which holds things up */
    Masonry finish(IntBinaryOperator ground) {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (long key : at.keySet()) {
            int[] p = {BlockPos.getX(key), BlockPos.getY(key) + base, BlockPos.getZ(key)};
            for (int i = 0; i < 3; i++) { low[i] = Math.min(low[i], p[i]); high[i] = Math.max(high[i], p[i]); }
        }
        if (at.isEmpty()) return this;
        // Asked from many threads at once, so worked out beforehand, with a block to spare.
        int x0 = low[0] - 2, z0 = low[2] - 2, wide = high[0] - x0 + 3;
        int[] land = new int[wide * (high[2] - z0 + 3)];
        java.util.stream.IntStream.range(0, land.length).parallel().forEach(i -> land[i] = ground.applyAsInt(x0 + i % wide, z0 + i / wide));
        Mend.all(low[0], low[1], low[2], high[0], high[1], high[2], 12, 3, s -> !s.isSolidRender(), (px, py, pz) -> {
            BlockState state = get(px, py, pz);
            if (state != null) return state;
            // A piece of its own may be joined to by way of ground beyond it.
            boolean known = px >= x0 && px < x0 + wide && pz >= z0 && (pz - z0) * wide + px - x0 < land.length;
            return py <= (known ? land[(pz - z0) * wide + px - x0] : ground.applyAsInt(px, pz)) ? null : AIR;
        }, this::put);
        sweep((px, pz) -> land[(pz - z0) * wide + px - x0]);
        return sorted();
    }

    /** Sorts everything into cubes as it is: for what is drawn a patch at a time, with each patch seeing only its share. */
    Masonry sorted() {
        roofs.defaultReturnValue(Built.NOTHING);
        for (var e : at.long2ObjectEntrySet()) {
            int x = BlockPos.getX(e.getLongKey()), y = BlockPos.getY(e.getLongKey()) + base, z = BlockPos.getZ(e.getLongKey());
            BlockState state = e.getValue();
            if (water != null && state.isAir() && y <= water.applyAsInt(x, z)) state = Blocks.WATER.defaultBlockState();
            cubes.computeIfAbsent(BlockPos.asLong(x >> 4, y >> 4, z >> 4), k -> new ArrayList<>()).add(new GateHall.Block(x, y, z, state));
            if (state.isAir()) continue;
            highest = Math.max(highest, y);
            if (state.propagatesSkylightDown() && state.getLightDampening() == 0) continue;
            long column = BlockPos.asLong(x, 0, z);
            if (y > roofs.get(column)) roofs.put(column, y);
        }
        return this;
    }

    /** Takes away what no chain of blocks joins to the ground: ivy and steps whose wall has gone, and crumbs they touched. */
    void sweep(IntBinaryOperator land) {
        var left = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var queue = new it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue();
        for (var e : at.long2ObjectEntrySet()) {
            long key = e.getLongKey();
            if (e.getValue().isAir()) continue;
            if (BlockPos.getY(key) + base <= land.applyAsInt(BlockPos.getX(key), BlockPos.getZ(key)) + 1) queue.enqueue(key); else left.add(key);
        }
        while (!queue.isEmpty()) {
            long key = queue.dequeueLong();
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) { long next = BlockPos.offset(key, d); if (left.remove(next)) queue.enqueue(next); }
        }
        for (long key : left) at.put(key, AIR);
    }

    Map<Long, List<GateHall.Block>> cubes() { return cubes; }
    int roof(int x, int z) { return roofs.get(BlockPos.asLong(x, 0, z)); }
    int top() { return highest; }

    void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        long cube = BlockPos.asLong(cx, cy, cz);
        for (CompoundTag tag : tags.getOrDefault(cube, List.of())) blockEntities.add(tag.copy());
        for (GateHall.Block b : cubes.getOrDefault(cube, List.of())) section.setBlockState(b.x() & 15, b.y() & 15, b.z() & 15, b.state(), false);
    }

    void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        int v = 1 << level, need = Math.max(1, v * v * v / 24), wide = 16 << level;
        Map<Integer, int[]> full = new HashMap<>();
        Map<Integer, BlockState> seen = new HashMap<>();
        for (var cube : cubes.entrySet()) {
            BlockPos c = BlockPos.of(cube.getKey());
            if ((c.getX() << 4) + 15 < x0 || c.getX() << 4 >= x0 + wide || (c.getZ() << 4) + 15 < z0 || c.getZ() << 4 >= z0 + wide || (c.getY() << 4) + 15 < y0 || c.getY() << 4 >= y0 + height * v) continue;
            for (GateHall.Block b : cube.getValue()) {
                int vx = Math.floorDiv(b.x() - x0, v), vy = Math.floorDiv(b.y() - y0, v), vz = Math.floorDiv(b.z() - z0, v);
                if (vx < 0 || vz < 0 || vy < 0 || vx > 15 || vz > 15 || vy >= height || b.state().isAir() || b.state().is(Blocks.VINE)) continue;
                // Dry grass and dead bushes would each look like a whole block from afar.
                if (level > 0 && b.state().canBeReplaced() && b.state().getFluidState().isEmpty() && !b.state().is(Blocks.SNOW)) continue;
                int key = (vy * 16 + vz) * 16 + vx;
                full.computeIfAbsent(key, k -> new int[1])[0]++;
                seen.putIfAbsent(key, b.state());
            }
        }
        full.forEach((key, n) -> { if (n[0] >= need) out.set(key & 15, key >> 8, key >> 4 & 15, seen.get(key)); });
    }
}
