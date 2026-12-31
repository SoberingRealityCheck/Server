package dev.elysium.fences;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Fences something happened to this tick, looked at again when it ends. Stays empty without Diagonal Fences. */
public final class Touched {
    static boolean on;
    private static final Map<ServerLevel, Set<BlockPos>> PLACES = new WeakHashMap<>();

    private Touched() {}

    public static void add(ServerLevel level, BlockPos pos) {
        // Positions are kept whole: packed into a long they lose the heights of the 1:1 world.
        if (on && level.getServer().isSameThread()) PLACES.computeIfAbsent(level, l -> new HashSet<>()).add(pos.immutable());
    }

    static Set<BlockPos> take(ServerLevel level) {
        Set<BlockPos> places = PLACES.remove(level);
        return places == null ? Set.of() : places;
    }
}
