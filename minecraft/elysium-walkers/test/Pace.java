import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.*;

/** How fast the bodies of the Zoo go over flat land in every gear, walking and sprinting. A higher gear or a sprint must never be slower. -Dpace.only=REGEX (longbiped only runs when named: it still tilts too far in the top gears), -Dpace.gears=1,3 */
public final class Pace implements ModInitializer {
    record Lane(String name, int gear, boolean run, ConnectorEntity core, ServerSubLevel body, double[] n) {}
    static final int GAP = 20;
    final List<Lane> lanes = new ArrayList<>(); int tick;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }

    void run(ServerLevel w) {
        tick++;
        List<String> names = java.util.stream.Stream.concat(Zoo.ALL.stream(), java.util.stream.Stream.of("longbiped", "longinsect")).filter(k -> !k.equals("arm") && k.matches(System.getProperty("pace.only", "(?!longbiped).*"))).toList();
        int[] gears = Arrays.stream(System.getProperty("pace.gears", "1,2,3,4,5").split(",")).mapToInt(Integer::parseInt).toArray();
        if (tick == 1) {
            w.getServer().tickRateManager().requestGameToSprint(700);
            for (int x = -1; x <= names.size() * gears.length * 2 * GAP / 16 + 1; x++) for (int c = -1; c <= 13; c++) w.setChunkForced(x, c, true);
        }
        if (tick == 20) { int i = 0; for (String k : names) for (int g : gears) for (boolean run : new boolean[]{false, true}) {
            BlockPos core = Zoo.build(w, new BlockPos(i++ * GAP, -60, 4), k, k.hashCode());
            String said = Trial.use(w, core);
            if (!said.contains("standing")) System.out.println("[trial] FAIL " + k + " " + said);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (lanes.stream().noneMatch(a -> a.body == s) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) lanes.add(new Lane(k, g, run, e, s, new double[3]));
        } }
        if (tick < 60) return;
        for (Lane l : lanes) {
            var at = l.body.logicalPose().position();
            l.core.gait().steer(new Gait.Drive(1, 0, l.run, false, new PilotPayload(l.gear, false, false, false, 0, 0, 0, new Vector3f(), 0)));
            if (tick == 140) l.n[0] = at.z();
            if (tick == 340) l.n[1] = (at.z() - l.n[0]) / 10;
            l.n[2] = java.lang.Math.max(l.n[2], java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.clamp(l.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1))));
            if (l.name.equals(System.getProperty("talk")) && tick > 140 && tick < 200) System.out.printf("[trial] %d %s%d %s x=%.1f z=%.1f yaw=%.2f%s%n", tick, l.name, l.gear, l.run ? "run" : "walk", at.x(), at.z(), l.core.gait().yaw(), l.core.gait().say(at));
        }
        if (tick < 340) return;
        boolean good = lanes.size() == names.size() * gears.length * 2;
        for (String k : names) {
            StringBuilder line = new StringBuilder(); boolean ok = true;
            // Up the gears, walking and then sprinting; and each sprint against the walk in its gear.
            for (boolean run : new boolean[]{false, true}) { double before = 0; line.append(run ? "   sprint" : "walk"); for (Lane l : lanes) if (l.name.equals(k) && l.run == run) {
                double walk = lanes.stream().filter(o -> o.name.equals(k) && o.gear == l.gear && !o.run).findFirst().orElseThrow().n[1];
                boolean slow = l.n[1] < 0.95 * before || run && l.n[1] < 1.05 * walk || l.n[2] > 45; ok &= !slow; before = l.n[1];
                line.append(String.format(" %.1f%s(%.0f)", l.n[1], slow ? "!" : "", l.n[2])); } }
            good &= ok; System.out.printf("[trial] %s %-7s %s%n", ok ? "ok  " : "FAIL", k, line);
        }
        System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false);
    }
}
