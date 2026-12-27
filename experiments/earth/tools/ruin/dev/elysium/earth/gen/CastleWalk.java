package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Whether castles can be walked: from outside the gate, one block up or three down at a time, to every hall, the roof and the crypt. CastleWalk FIRST LAST */
final class CastleWalk {
    static final int REACH = 120, DEEP = 60, TALL = 110, SIDE = 2 * REACH;

    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int[] missed = new int[7];
        String[] names = {"gate", "hall", "second", "third", "roof", "crypt", "wall walk"};
        int from = Integer.parseInt(a[0]), to = Integer.parseInt(a[1]);
        for (int seed = from; seed <= to; seed++) {
            Noise noise = new Noise(seed);
            var land = RuinView.hill(noise);
            Castle c = new Castle(0, 0, seed * 0x9E3779B97F4A7C15L, EarthCastles.gloom(seed), noise, Decay.at(-106 + seed % 30, 36 + seed % 9), land);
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
                int[] e = c.landmarks()[0];
                for (int y = e[1] - c.base + 9; y > e[1] - c.base - 14; y--) {
                    StringBuilder row = new StringBuilder(String.format("%4d ", y));
                    for (int i = 0; i <= 60; i++) { int x = (int) Math.floor(start[0] + 0.5 + (e[0] - start[0]) * i / 48.0), z = (int) Math.floor(start[1] + 0.5 + (e[2] - start[1]) * i / 48.0); row.append(seen.get(at(x, y, z)) ? 'o' : solid.get(at(x, y, z)) ? '#' : '.'); }
                    System.out.println(row);
                }
            }
            StringBuilder lost = new StringBuilder();
            int[][] spots = c.landmarks();
            for (int i = 0; i < spots.length; i++) {
                int[] s = spots[i];
                boolean got = false;
                for (int d = 0; d < 125 && !got; d++) got = seen.get(at(s[0] + d % 5 - 2, s[1] - c.base + d / 25 - 2, s[2] + d / 5 % 5 - 2));
                if (!got) { missed[i]++; lost.append(' ').append(names[i]); }
            }
            if (!lost.isEmpty()) System.out.println("seed " + seed + " cannot reach" + lost);
        }
        for (int i = 0; i < names.length; i++) System.out.println(names[i] + ": " + (to - from + 1 - missed[i]) + " of " + (to - from + 1));
    }

    static int at(int x, int y, int z) { return ((y + DEEP) * SIDE + z + REACH) * SIDE + x + REACH; }
}
