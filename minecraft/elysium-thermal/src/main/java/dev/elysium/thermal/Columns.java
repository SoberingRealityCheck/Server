package dev.elysium.thermal;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Live columns per level. A single-player client and its server keep separate levels, so separate lists. */
public final class Columns {
    private static final Map<Level, List<Column>> LIVE = new IdentityHashMap<>();

    public static synchronized void add(Level level, Column c) {
        LIVE.computeIfAbsent(level, k -> new ArrayList<>()).add(c);
    }

    public static synchronized List<Column> in(Level level) {
        List<Column> l = LIVE.get(level);
        return l == null ? List.of() : List.copyOf(l);
    }

    public static synchronized Column at(Player player) {
        List<Column> l = LIVE.get(player.level());
        if (l == null || player.isSpectator() || player.getAbilities().flying || player.isPassenger()) return null;
        for (Column c : l) if (c.contains(player.position())) return c;
        return null;
    }

    public static synchronized void tick(Level level) {
        List<Column> l = LIVE.get(level);
        if (l == null) return;
        l.removeIf(c -> ++c.age >= c.life);
        if (l.isEmpty()) LIVE.remove(level);
    }

    public static synchronized void clear() { LIVE.clear(); }

    /** The push itself. Runs on the client that owns the player, like the rest of player movement. */
    public static void lift(Player player) {
        Column c = at(player);
        if (c == null) return;
        Vec3 v = player.getDeltaMovement();
        double want = c.target(player.getY());
        if (v.y < want) player.setDeltaMovement(v.x, v.y + (want - v.y) * 0.35, v.z);
        player.fallDistance = 0;
    }
}
