import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import org.joml.*;
import java.lang.Math;

/** How heavy a walk is: rise and fall, sway, change of speed within a stride, steps a second, time to start and stop, and how far a standing foot slides. Two, four and six legs. */
public final class Weight implements ModInitializer {
    static final class One { int legs; ServerSubLevel body; ConnectorEntity core; List<Vector3d> at = new ArrayList<>(); List<Integer> feet = new ArrayList<>(); Map<ServerSubLevel, Vector3d> soles = new HashMap<>(); double slip; int slips, start = -1, stop = -1; List<Double> tilt = new ArrayList<>(); }
    final Map<ServerSubLevel, Deque<Vector3d>> late = new HashMap<>();
    final List<One> all = new ArrayList<>(); int tick;
    static final int GO = 60, HALT = 260, END = 340;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }

    void run(ServerLevel w) {
        tick++;
        if (tick == 1) { w.getServer().tickRateManager().requestGameToSprint(500); for (int x = -1; x <= 6; x++) for (int c = -1; c <= 8; c++) w.setChunkForced(x, c, true); }
        if (tick == 20) for (int i = 0; i < 3; i++) {
            One o = new One(); o.legs = 2 + 2 * i;
            Trial.use(w, Trial.build(w, new BlockPos(i * 32, -60, 6), o.legs));
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (all.stream().noneMatch(a -> a.body == s) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) { o.body = s; o.core = e; }
            all.add(o);
        }
        if (tick < GO) return;
        for (One o : all) {
            o.core.gait().steer(new Gait.Drive(tick < HALT ? 1 : 0, 0, false, false, PilotPayload.NONE));
            var pose = o.body.logicalPose();
            o.at.add(new Vector3d(pose.position()));
            o.tilt.add(Math.toDegrees(Math.asin(pose.orientation().transform(new Vector3d(0, 0, 1)).y)));
            o.feet.add(o.core.gait().planted());
            if (Integer.getInteger("talk", 0) == o.legs && tick > 100 && tick < 190 && tick % 3 == 0) System.out.printf("[trial] %d %.1f %s%n", tick, o.at.size() < 2 ? 0 : o.at.getLast().distance(o.at.get(o.at.size() - 2)) * 20, o.core.gait().say(pose.position()));
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) {
                BlockPos c = s.getPlot().getCenterBlock();
                if (!w.getBlockState(c.below(2)).is(ElysiumWalkers.FEET[1]) || Math.abs(s.logicalPose().position().x() - pose.position().x()) > 14) continue;
                // Only a foot that has been down for a while and stays down counts as standing.
                Deque<Vector3d> d = late.computeIfAbsent(s, x -> new ArrayDeque<>());
                d.addLast(s.logicalPose().transformPosition(new Vector3d(c.getX() + 0.5, c.getY() - 2, c.getZ() + 0.5)));
                if (d.size() > 9) d.removeFirst();
                if (d.size() == 9 && d.stream().allMatch(v -> v.y < -59.8)) { Vector3d[] v = d.toArray(Vector3d[]::new); o.slip += Math.hypot(v[6].x - v[2].x, v[6].z - v[2].z) * 5; o.slips++; }
            }
        }
        if (tick < END) return;
        for (One o : all) {
            int a = 100, b = HALT - GO; // steady walking
            double lowY = 1e9, highY = -1e9, lowX = 1e9, highX = -1e9, slow = 1e9, fast = 0, sum = 0, pitch = 0; int downs = 0;
            double[] v = new double[o.at.size()];
            for (int i = 1; i < v.length; i++) v[i] = o.at.get(i).distance(new Vector3d(o.at.get(i - 1))) * 20;
            for (int i = a; i < b; i++) {
                Vector3d p = o.at.get(i); lowY = Math.min(lowY, p.y); highY = Math.max(highY, p.y); lowX = Math.min(lowX, p.x); highX = Math.max(highX, p.x);
                slow = Math.min(slow, v[i]); fast = Math.max(fast, v[i]); sum += v[i]; pitch = Math.max(pitch, Math.abs(o.tilt.get(i)));
                if (o.feet.get(i) > o.feet.get(i - 1)) downs++;
            }
            double mean = sum / (b - a); int up = 1, down = b; while (up < b && v[up] < 0.9 * mean) up++; while (down < v.length && v[down] > 0.15 * mean) down++;
            System.out.printf("[trial] %d legs: speed %.1f (%.1f to %.1f), rises and falls %.2f, sways %.2f, pitch %.1f, %.1f footfalls a second, %.1f s to start, %.1f s to stop, standing feet slide %.2f a second%n",
                    o.legs, mean, slow, fast, highY - lowY, highX - lowX, pitch, downs * 20.0 / (b - a), up / 20.0, (down - b) / 20.0, o.slip / Math.max(1, o.slips));
        }
        System.out.println("[trial] RESULT PASS"); w.getServer().halt(false);
    }
}
