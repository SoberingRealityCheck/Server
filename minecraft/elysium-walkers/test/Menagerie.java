import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import org.joml.*;

/** Every body of the Zoo, and several random balls: stands up, walks ten seconds over flat and then lumpy ground, turns, stops. */
public final class Menagerie implements ModInitializer {
    record Pet(String name, ServerSubLevel body, ConnectorEntity core, double[] n) {}
    static final int GAP = 28;
    final List<Pet> pets = new ArrayList<>(); int tick; boolean good = true;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    static double tilt(ServerSubLevel b) { return java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.clamp(b.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1))); }

    void run(ServerLevel w) {
        tick++;
        List<String> names = new ArrayList<>();
        for (String k : Zoo.ALL) if (k.matches(System.getProperty("only", ".*"))) { names.add(k); if (k.equals("ball")) { names.add("ball2"); names.add("ball3"); } }
        if (tick == 1) {
            w.getServer().tickRateManager().requestGameToSprint(700);
            for (int x = -2; x <= names.size() * GAP / 16 + 1; x++) for (int c = -2; c <= 7; c++) w.setChunkForced(x, c, true);
        }
        if (tick == 20) for (int i = 0; i < names.size(); i++) {
            String k = names.get(i);
            for (int x = -10; x <= 10; x++) for (int z = 26; z < 90; z++) if (new java.util.Random((x + 40) / 3 * 7919L + z / 3 * 104729L).nextInt(3) == 0) w.setBlock(new BlockPos(i * GAP + x, -60, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            BlockPos core = Zoo.build(w, new BlockPos(i * GAP, -60, 4), k.startsWith("ball") ? "ball" : k, k.hashCode());
            String said = Trial.use(w, core);
            if (!said.contains("standing")) { System.out.println("[trial] FAIL " + k + " " + said); good = false; continue; }
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (pets.stream().noneMatch(a -> a.body == s) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) pets.add(new Pet(k, s, e, new double[12]));
        }
        if (tick < 60) return;
        for (Pet p : pets) {
            var at = p.body.logicalPose().position(); double lean = tilt(p.body);
            if (tick == 60) { p.n[0] = at.z(); p.n[1] = lean; p.n[9] = at.x(); }
            if (tick < 260) p.core.gait().steer(new Gait.Drive(1, 0, false, false, PilotPayload.NONE));
            else if (tick < 340) { if (tick == 260) p.n[4] = p.core.gait().yaw(); p.core.gait().steer(new Gait.Drive(0, 1, false, false, PilotPayload.NONE)); }
            else if (tick == 340) { p.n[5] = p.core.gait().yaw() - p.n[4]; }
            if (tick == 260) { p.n[2] = at.z() - p.n[0]; p.n[8] = at.x() - p.n[9]; }
            p.n[3] = java.lang.Math.max(p.n[3], lean);
            if (lean > 50) p.n[6]++;
            if (tick == 400) p.n[7] = lean;
            if (p.name.equals(System.getProperty("talk")) && tick < 200 && tick % 4 == 0) System.out.printf("[trial] %d y=%.1f z=%.1f tilt=%.0f %s%n", tick, at.y() + 60, at.z(), lean, p.core.gait().say(at));
        }
        if (tick < 400) return;
        for (Pet p : pets) {
            boolean ok = p.n[2] > (p.name.equals("arm") ? 4 : 10) && p.n[6] == 0 && p.n[7] < 20; good &= ok;
            System.out.printf("[trial] %s %-7s %d legs, went %.1f in ten seconds and %.1f aside, tilt standing %.0f, most %.0f, at the end %.0f, down for %.0f ticks, turned %.0f degrees%n", ok ? "ok  " : "FAIL", p.name, p.core.gait().legs(), p.n[2], p.n[8], p.n[1], p.n[3], p.n[7], p.n[6], java.lang.Math.toDegrees(p.n[5]));
        }
        System.out.println("[trial] RESULT " + (good && pets.size() == names.size() ? "PASS" : "FAIL")); w.getServer().halt(false);
    }
}
