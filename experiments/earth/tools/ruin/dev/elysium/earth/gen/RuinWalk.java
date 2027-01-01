package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Whether ruins can be walked: from outside, one block up or three down at a time, to every place that should be reached;
 * and how many of their blocks hang on nothing. RuinWalk FIRST LAST, with -Dkind as for {@link RuinView}
 */
final class RuinWalk {
    static final int REACH = Integer.getInteger("reach", 120), DEEP = 60, TALL = 110, SIDE = 2 * REACH;

    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var asked = new java.util.TreeMap<String, int[]>();
        int hanging = 0;
        int from = Integer.parseInt(a[0]), to = Integer.parseInt(a[1]);
        for (int seed = from; seed <= to; seed++) {
            Noise noise = new Noise(seed);
Ruin c = RuinView.made(seed, seed * 0x9E3779B97F4A7C15L, EarthCastles.gloom(seed, Double.parseDouble(System.getProperty("dark", "0"))), noise, Decay.at(-106 + seed % 30, 36 + seed % 9));
            var land = c.land;
            BitSet solid = new BitSet(SIDE * SIDE * (DEEP + TALL));
            for (int z = -REACH; z < REACH; z++) for (int x = -REACH; x < REACH; x++) for (int y = -DEEP, h = (int) c.ground(x, z, land.applyAsDouble(x + 0.5, z + 0.5)) - c.base; y <= h && y < TALL; y++) solid.set(at(x, y, z));
            for (var cube : c.blocks().cubes().values()) for (var b : cube) {
                int y = b.y() - c.base;
                if (b.x() < -REACH || b.x() >= REACH || b.z() < -REACH || b.z() >= REACH || y < -DEEP || y >= TALL) continue;
                BlockState s = b.state();
                // A half step counts as air one can stand in: the walk goes over the block under it, if there is one.
                solid.set(at(b.x(), y, b.z()), !s.isAir() && s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(net.minecraft.core.Direction.Axis.Y) > 0.6);
            }
            for (var cube : c.blocks().cubes().values()) for (var b : cube) {
                int y = b.y() - c.base;
                if (b.state().getBlock() instanceof net.minecraft.world.level.block.SlabBlock && Math.abs(b.x()) < REACH && Math.abs(b.z()) < REACH && y > -DEEP && y < TALL && !solid.get(at(b.x(), y - 1, b.z()))) solid.set(at(b.x(), y, b.z()));
            }
            BitSet seen = new BitSet();
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            int[] start = c.approach();
            int sy = TALL - 3;
            while (sy > -DEEP + 1 && !solid.get(at(start[0], sy - 1, start[1]))) sy--;
            queue.add(new int[]{start[0], sy, start[1]});
            while (!queue.isEmpty()) {
                int[] p = queue.poll();
                for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = p[0] + w[0], z = p[2] + w[1];
                    if (x < -REACH || x >= REACH || z < -REACH || z >= REACH) continue;
                    for (int y = p[1] + 1; y >= p[1] - 3 && y > -DEEP + 1; y--) {
                        if (y > TALL - 3 || !solid.get(at(x, y - 1, z)) || solid.get(at(x, y, z)) || solid.get(at(x, y + 1, z))) continue;
                        if (y > p[1] && solid.get(at(p[0], p[1] + 2, p[2])) || y < p[1] && solid.get(at(x, p[1] + 1, z))) continue;
                        if (seen.get(at(x, y, z))) continue;
                        seen.set(at(x, y, z));
                        queue.add(new int[]{x, y, z});
                    }
                }
            }
            if (Boolean.getBoolean("profile")) {
                int[] e = c.landmarks().values().iterator().next();
                for (int y = e[1] - c.base + 9; y > e[1] - c.base - 14; y--) {
                    StringBuilder row = new StringBuilder(String.format("%4d ", y));
                    for (int i = 0; i <= 60; i++) { int x = (int) Math.floor(start[0] + 0.5 + (e[0] - start[0]) * i / 48.0), z = (int) Math.floor(start[1] + 0.5 + (e[2] - start[1]) * i / 48.0); row.append(seen.get(at(x, y, z)) ? 'o' : solid.get(at(x, y, z)) ? '#' : '.'); }
                    System.out.println(row);
                }
            }
            StringBuilder lost = new StringBuilder();
            for (var spot : c.landmarks().entrySet()) {
                int[] s = spot.getValue(), tally = asked.computeIfAbsent(spot.getKey(), k -> new int[2]);
                boolean got = false;
                for (int d = 0; d < 125 && !got; d++) got = seen.get(at(s[0] + d % 5 - 2, s[1] - c.base + d / 25 - 2, s[2] + d / 5 % 5 - 2));
                tally[1]++;
                if (got) tally[0]++; else {
                    lost.append(' ').append(spot.getKey());
                    // And from above, about it: how high one gets there, in letters.
                    if (Boolean.getBoolean("map")) for (int k = -26; k <= 26; k++) { StringBuilder row = new StringBuilder("map "); for (int i = -26; i <= 26; i++) { int top = -99; for (int y = s[1] - c.base + 3; y > s[1] - c.base - 24 && top < -90; y--) if (Math.abs(s[0] + i) < REACH && Math.abs(s[2] + k) < REACH && y > -DEEP && seen.get(at(s[0] + i, y, s[2] + k))) top = y; row.append(top < -90 ? '.' : (char) ('a' + Math.floorMod(top, 26))); } System.out.println(row); }
                    // How far up from it one does get, for finding what is in the way.
                    if (Boolean.getBoolean("name")) for (int y = s[1] - c.base + 2; y > s[1] - c.base - 24; y--) { int n = 0; for (int i = -9; i <= 9; i++) for (int k = -9; k <= 9; k++) if (Math.hypot(i, k) < 9 && y > -DEEP && seen.get(at(s[0] + i, y, s[2] + k))) n++; System.out.println("reached to " + (y + c.base - s[1]) + ": " + n); }
                    // And in cuts through it, toward the middle and across: # solid, . where one gets to.
                    if (Boolean.getBoolean("name")) for (int cut = 0; cut < 2; cut++) for (int y = 4; y >= -16; y--) { StringBuilder row = new StringBuilder(); for (int i = -20; i <= 20; i++) { double far = Math.hypot(s[0], s[2]), ux = -s[0] / far, uz = -s[2] / far; int q = at((int) Math.floor(s[0] + 0.5 + i * (cut == 0 ? ux : -uz)), s[1] - c.base + y, (int) Math.floor(s[2] + 0.5 + i * (cut == 0 ? uz : ux))); row.append(solid.get(q) ? '#' : seen.get(q) ? '.' : ' '); } System.out.println("cut " + row); }
                }
            }
            int loose = loose(c);
            hanging += loose;
            if (loose > 0) lost.append(" | hanging ").append(loose);
            String shut = shut(c);
            if (!shut.isEmpty()) lost.append(" | shut in").append(shut);
            int runs = runs(c);
            if (runs > 0) lost.append(" | water that would run ").append(runs);
            if (!lost.isEmpty()) System.out.println("seed " + seed + " cannot reach" + lost);
        }
        asked.forEach((name, n) -> System.out.println(name + ": " + n[0] + " of " + n[1]));
        System.out.println("blocks that hang on nothing: " + hanging);
    }

    /** Spawners with no place near them to stand up in. */
    private static String shut(Ruin c) {
        var at = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<BlockState>();
        for (var cube : c.blocks().cubes().values()) for (var b : cube) at.put(BlockPos.asLong(b.x(), b.y() - c.base, b.z()), b.state());
        java.util.function.Predicate<int[]> clear = p -> { BlockState s = at.get(BlockPos.asLong(p[0], p[1], p[2])); return s == null ? p[1] + c.base > c.dug(p[0], p[2]) : s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty(); };
        StringBuilder all = new StringBuilder();
        for (var e : at.long2ObjectEntrySet()) {
            if (!e.getValue().is(net.minecraft.world.level.block.Blocks.TRIAL_SPAWNER)) continue;
            int x = BlockPos.getX(e.getLongKey()), y = BlockPos.getY(e.getLongKey()), z = BlockPos.getZ(e.getLongKey()), n = 0;
            for (int i = -4; i <= 4; i++) for (int k = -4; k <= 4; k++) for (int j = -1; j <= 1; j++) if (clear.test(new int[]{x + i, y + j, z + k}) && clear.test(new int[]{x + i, y + j + 1, z + k}) && !clear.test(new int[]{x + i, y + j - 1, z + k})) n++;
            if (n < 8) all.append(' ').append(x).append(',').append(y + c.base).append(',').append(z).append('(').append(n).append(')');
        }
        return all.toString();
    }

    /** Still water with nothing beside or under it to hold it. */
    private static int runs(Ruin c) {
        var at = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<BlockState>();
        for (var cube : c.blocks().cubes().values()) for (var b : cube) at.put(BlockPos.asLong(b.x(), b.y() - c.base, b.z()), b.state());
        int all = 0;
        for (var e : at.long2ObjectEntrySet()) {
            if (!e.getValue().getFluidState().isSource()) continue;
            int x = BlockPos.getX(e.getLongKey()), y = BlockPos.getY(e.getLongKey()), z = BlockPos.getZ(e.getLongKey());
            for (var d : net.minecraft.core.Direction.values()) {
                if (d == net.minecraft.core.Direction.UP) continue;
                BlockState by = at.get(BlockPos.asLong(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()));
                // What the sea fills is its own.
                if (by == null && y + d.getStepY() + c.base <= c.sea(x + d.getStepX(), z + d.getStepZ())) continue;
                boolean open = by == null ? y + d.getStepY() + c.base > c.dug(x + d.getStepX(), z + d.getStepZ()) : by.canBeReplaced() && by.getFluidState().isEmpty();
                if (open) { if (all++ < 4 && Boolean.getBoolean("name")) System.out.println("runs at " + x + " " + (y + c.base) + " " + z + " to " + d); }
            }
        }
        return all;
    }

    /** Blocks no face of which leads, from block to block, to the ground. */
    private static int loose(Ruin c) {
        var left = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var queue = new it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue();
        for (var cube : c.blocks().cubes().values()) for (var b : cube) {
            if (b.state().isAir()) continue;
            long key = BlockPos.asLong(b.x(), b.y() - c.base, b.z());
            if (b.y() <= c.dug(b.x(), b.z()) + 1 || b.state().is(net.minecraft.world.level.block.Blocks.WATER) && b.y() <= c.sea(b.x(), b.z())) queue.enqueue(key); else left.add(key);
        }
        while (!queue.isEmpty()) {
            long at = queue.dequeueLong();
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) { long next = BlockPos.offset(at, d); if (left.remove(next)) queue.enqueue(next); }
        }
        if (Boolean.getBoolean("name")) {
            var kinds = new java.util.TreeMap<String, Integer>();
            for (var cube : c.blocks().cubes().values()) for (var b : cube) if (left.contains(BlockPos.asLong(b.x(), b.y() - c.base, b.z()))) kinds.merge(b.state().getBlock().getDescriptionId(), 1, Integer::sum);
            System.out.println("hanging: " + kinds);
        }
        return left.size();
    }

    static int at(int x, int y, int z) { return ((y + DEEP) * SIDE + z + REACH) * SIDE + x + REACH; }
}
