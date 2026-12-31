package dev.elysium.timber;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Saved with each dimension: the logs that did not grow, by 16-block cube: put down by a player, a piston,
 * a command, a landing ship or anything else. BlockPos.asLong is not used as a key, since
 * its height wraps above 2047 and the 1:1 world goes higher.
 */
public final class PlacedLogs extends SavedData {
    private record Cube(int x, int y, int z) {
        static Cube of(BlockPos p) { return new Cube(p.getX() >> 4, p.getY() >> 4, p.getZ() >> 4); }
    }

    /** One list a cube: its x, y and z, then the places in it. */
    private static final Codec<PlacedLogs> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT_STREAM.listOf().fieldOf("cubes").forGetter(PlacedLogs::lists),
            Codec.BOOL.optionalFieldOf("older_found", false).forGetter(p -> p.olderFound)).apply(i, PlacedLogs::new));
    private static final SavedDataType<PlacedLogs> TYPE = new SavedDataType<>(ElysiumTimber.id("placed_logs"), PlacedLogs::new, CODEC, DataFixTypes.LEVEL);

    private final Map<Cube, IntOpenHashSet> cubes = new HashMap<>();

    /** Whether the logs from before this mod were looked for (OldLogs in the 1:1 world), and whether that is going on. */
    private boolean olderFound, looking;

    private PlacedLogs() {}

    private PlacedLogs(List<IntStream> lists, boolean olderFound) {
        this.olderFound = olderFound;
        for (IntStream list : lists) {
            int[] v = list.toArray();
            if (v.length > 3) cubes.put(new Cube(v[0], v[1], v[2]), new IntOpenHashSet(v, 3, v.length - 3));
        }
    }

    private List<IntStream> lists() {
        return cubes.entrySet().stream().map(e -> IntStream.concat(
                IntStream.of(e.getKey().x(), e.getKey().y(), e.getKey().z()), e.getValue().intStream())).toList();
    }

    public static PlacedLogs of(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE); }

    public boolean olderFound() { return olderFound; }

    /** From now on no tree falls here, until {@link #found}. */
    public void lookForOlder() { looking = true; }

    boolean looking() { return looking; }

    public void found(List<BlockPos> older) {
        older.forEach(this::add);
        looking = false;
        olderFound = true;
        setDirty();
    }

    private static final ThreadLocal<int[]> GROWING = ThreadLocal.withInitial(() -> new int[1]);

    /** Between 1 and -1 the logs set on this thread are a growing tree's. */
    public static void growing(int by) { GROWING.get()[0] += by; }

    /** A block of a level changed after it was generated. Another state of the same log is no new log, unless its grain turned. */
    public static void changed(ServerLevel level, BlockPos pos, BlockState old, BlockState now) {
        boolean log = now.is(BlockTags.LOGS);
        if (!log && !old.is(BlockTags.LOGS) || !level.getServer().isSameThread()) return;
        if (!log) of(level).remove(pos);
        else if (GROWING.get()[0] == 0 && (old.getBlock() != now.getBlock() || !old.getOptionalValue(BlockStateProperties.AXIS).equals(now.getOptionalValue(BlockStateProperties.AXIS)))) of(level).add(pos);
    }

    private boolean unsaved;

    @Override
    public void setDirty(boolean dirty) {
        super.setDirty(dirty);
        unsaved |= dirty;
    }

    /** Blocks are saved as their cubes are let go, so a crash must not find these minutes behind. */
    static void keep(ServerLevel level) {
        PlacedLogs logs = of(level);
        if (logs.unsaved) level.getDataStorage().scheduleSave();
        logs.unsaved = false;
    }

    private static int in(BlockPos p) { return p.getX() & 15 | (p.getY() & 15) << 4 | (p.getZ() & 15) << 8; }

    public boolean has(BlockPos p) {
        if (cubes.isEmpty()) return false;
        IntOpenHashSet cube = cubes.get(Cube.of(p));
        return cube != null && cube.contains(in(p));
    }

    public void add(BlockPos p) {
        if (cubes.computeIfAbsent(Cube.of(p), c -> new IntOpenHashSet()).add(in(p))) setDirty();
    }

    void remove(BlockPos p) {
        IntOpenHashSet cube = cubes.get(Cube.of(p));
        if (cube == null || !cube.remove(in(p))) return;
        if (cube.isEmpty()) cubes.remove(Cube.of(p));
        setDirty();
    }
}
