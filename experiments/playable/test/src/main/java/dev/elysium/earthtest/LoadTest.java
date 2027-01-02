package dev.elysium.earthtest;

import java.util.HashMap;
import java.util.Map;

/**
 * -Dearthtest.load=name,x,z;...: how long the land around a first visit takes, and what the workers do meanwhile. Each place ends
 * once nothing was left to make for five seconds, or after -Dearthtest.load.most seconds.
 */
public final class LoadTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.load");

    @Override boolean wanted() { return PLACES != null; }

    @Override void play() {
        player = join("Tester");
        run("gamemode spectator");
        for (String place : PLACES.split(";")) {
            String[] at = place.split(",");
            int x = Integer.parseInt(at[1]), z = Integer.parseInt(at[2]);
            long start = System.nanoTime(), done = start, most = Integer.getInteger("earthtest.load.most", 150) * 1_000_000_000L;
            int y = at.length > 3 ? Integer.parseInt(at[3]) : dev.elysium.earth.Land.await(cubes().generator(), () -> cubes().generator().surfaceY(x, z)) + 1;
            log(at[0] + ": ground known after " + (System.nanoTime() - start) / 1_000_000 + " ms, standing at y " + y);
            on(() -> player.teleportTo(level(), x + 0.5, y, z + 0.5, java.util.Set.of(), 0, 0, true));
            ticks(5);
            Map<String, Integer> tops = new HashMap<>(), ours = new HashMap<>();
            int busy = 0, samples = 0;
            worst = 0;
            long said = start;
            while (System.nanoTime() - start < most) {
                try { Thread.sleep(50); } catch (InterruptedException stop) { return; }
                samples++;
                for (var entry : Thread.getAllStackTraces().entrySet()) {
                    String name = entry.getKey().getName();
                    StackTraceElement[] stack = entry.getValue();
                    if (stack.length == 0 || name.equals("earthtest") || name.equals("Server thread")) continue;
                    String mine = null;
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (StackTraceElement frame : stack) {
                        String type = frame.getClassName();
                        if (!type.startsWith("dev.elysium.") && !type.startsWith("io.github.pirut.")) continue;
                        String method = type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethodName();
                        if (mine == null) mine = method;
                        if (seen.add(method)) ours.merge(method, 1, Integer::sum);
                    }
                    if (mine == null) continue;
                    busy++;
                    tops.merge(mine + "  <-  " + stack[0].getClassName().replaceAll(".*\\.", "") + "." + stack[0].getMethodName() + " [" + entry.getKey().getState() + "]", 1, Integer::sum);
                }
                boolean waiting = on(() -> cubes().landWaiting());
                long now = System.nanoTime();
                if (waiting) done = now;
                else if (now - done > 5_000_000_000L) break;
                if (now - said > 10_000_000_000L) { said = now; String state = on(() -> cubes().describe()); log(at[0] + " " + (now - start) / 1_000_000_000 + " s: " + state.substring(0, Math.min(190, state.length()))); }
            }
            log(at[0] + ": land made after " + (done - start) / 1_000_000 + " ms, worst tick " + worst + " ms, " + busy / Math.max(1, samples) + " workers busy on average");
            changes(at[0]);
            int all = Math.max(1, busy);
            tops.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(14).forEach(e -> log("  at " + 100 * e.getValue() / all + "% " + e.getKey()));
            ours.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(28).forEach(e -> log("  in " + 100 * e.getValue() / all + "% " + e.getKey()));
        }
    }

    /** What goes on changing once the land is there: compares the cubes around every five seconds. */
    private void changes(String name) {
        int rounds = Integer.getInteger("earthtest.load.watch", 60) / 5;
        Map<Long, net.minecraft.world.level.block.state.BlockState[]> before = new HashMap<>();
        for (int round = 0; round <= rounds; round++) {
            Map<String, Integer> kinds = new HashMap<>();
            Map<String, String> where = new HashMap<>();
            java.util.Set<Long> touched = new java.util.HashSet<>();
            int first = round;
            on(() -> {
                int px = player.blockPosition().getX() >> 4, py = player.blockPosition().getY() >> 4, pz = player.blockPosition().getZ() >> 4;
                var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
                for (int cx = px - 7; cx <= px + 7; cx++) for (int cz = pz - 7; cz <= pz + 7; cz++) for (int cy = py - 4; cy <= py + 4; cy++) {
                    long key = net.minecraft.core.BlockPos.asLong(cx, cy, cz);
                    var now = new net.minecraft.world.level.block.state.BlockState[4096];
                    for (int n = 0; n < 4096; n++) now[n] = level().getBlockState(pos.set((cx << 4) + (n & 15), (cy << 4) + (n >> 8), (cz << 4) + (n >> 4 & 15)));
                    var was = before.put(key, now);
                    if (was == null || first == 0) continue;
                    for (int n = 0; n < 4096; n++) if (was[n] != now[n]) {
                        String kind = was[n].getBlock().getDescriptionId().replace("block.minecraft.", "") + " > " + now[n].getBlock().getDescriptionId().replace("block.minecraft.", "");
                        kinds.merge(kind, 1, Integer::sum);
                        where.putIfAbsent(kind, ((cx << 4) + (n & 15)) + " " + ((cy << 4) + (n >> 8)) + " " + ((cz << 4) + (n >> 4 & 15)) + " " + was[n] + " -> " + now[n]);
                        touched.add(key);
                    }
                }
                return null;
            });
            if (round > 0) {
                StringBuilder line = new StringBuilder(name + " " + round * 5 + " s later: " + touched.size() + " of " + before.size() + " cubes changed; ");
                kinds.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8).forEach(e -> line.append(e.getValue()).append(' ').append(e.getKey()).append(", "));
                log(line.toString());
                if (round == 1 || round == rounds) kinds.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).forEach(e -> log("    such as " + where.get(e.getKey())));
            }
            if (round < rounds) ticks(100);
        }
    }
}
