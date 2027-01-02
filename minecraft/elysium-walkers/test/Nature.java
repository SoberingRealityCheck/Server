import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import org.joml.*;
import org.joml.Math;

/** Walkers of the same build and different tempers: what they do left alone for forty seconds, whether they still obey at once and go straight, and whether a heavy one keeps still. */
public final class Nature implements ModInitializer {
    static final class One { String kind; ConnectorEntity core; ServerSubLevel body; Vector3d home, mark; double nose, tilt, look, off, up, fast, gone, drift, answer = -1; double[] last; Set<String> acts = new TreeSet<>(); String mood; int wander; List<String> trace = new ArrayList<>(); }
    final List<One> all = new ArrayList<>(); int tick;
    static final int GAP = Integer.getInteger("nature.gap", 22), EACH = Integer.getInteger("nature.each", 5), IDLE = 860;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    void run(ServerLevel w) {
        tick++;
        List<String> kinds = List.of(System.getProperty("nature.kinds", "biped,insect,hopper,heavy").split(","));
        if (tick == 1) { w.getServer().tickRateManager().requestGameToSprint(1300); for (int x = -1; x <= kinds.size() * EACH * GAP / 16 + 1; x++) for (int c = -1; c <= 10; c++) w.setChunkForced(x, c, true); }
        if (tick == 20) { int i = 0; for (String k : kinds) for (int n = 0; n < EACH; n++) {
            BlockPos core = Zoo.build(w, new BlockPos(i++ * GAP, -60, 4), k.equals("heavy") ? "insect" : k, 3);
            // A deck of iron stands in for a house.
            if (k.equals("heavy")) for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 2; y <= 3; y++) { BlockPos b = core.offset(x, y, z); if (w.getBlockState(b).isAir()) w.setBlockAndUpdate(b, Blocks.IRON_BLOCK.defaultBlockState()); w.setBlockAndUpdate(core.above(), Blocks.IRON_BLOCK.defaultBlockState()); }
            String said = Trial.use(w, core); if (!said.contains("standing")) System.out.println("[trial] FAIL " + k + " " + said);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (all.stream().noneMatch(a -> a.body == s) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) { One o = new One(); o.kind = k; o.core = e; o.body = s; all.add(o); }
        } }
        if (tick < 100) return;
        for (One o : all) {
            var pose = o.body.logicalPose(); Vector3d at = new Vector3d(pose.position()), f = pose.orientation().transform(new Vector3d(0, 0, 1)), s = pose.orientation().transform(new Vector3d(1, 0, 0));
            double[] now = {Math.toDegrees(Math.asin(f.y)), Math.toDegrees(Math.asin(s.y)), Math.toDegrees(Math.atan2(f.x, f.z))};
            if (o.home == null) { o.home = at; o.last = now; }
            if (tick <= IDLE) {
                // -Dnature.low=T: with the hull let down for T ticks, and one of each kind for 2T, 3T and so on.
                if (tick < 100 + Integer.getInteger("nature.low", 0) * (1 + all.indexOf(o) % EACH)) o.core.gait().steer(new Gait.Drive(0, 0, false, false, new PilotPayload(3, false, false, true, 0, 0, 0, new Vector3f(), 0)));
                else if (tick < 130) o.core.gait().steer(Gait.Drive.STILL);
                o.nose = Math.max(o.nose, Math.abs(now[0])); o.tilt = Math.max(o.tilt, Math.abs(now[1])); o.look = Math.max(o.look, Math.abs(now[2]));
                for (int i = 0; i < 3; i++) if (tick > 120) o.fast = Math.max(o.fast, Math.abs(now[i] - o.last[i]) * 20);
                o.off = Math.max(o.off, at.sub(o.home, new Vector3d()).mul(1, 0, 1).length()); o.up = Math.max(o.up, Math.abs(at.y - o.home.y));
                o.mood = o.core.gait().mood(); String a = o.mood.substring(o.mood.lastIndexOf(' ') + 1); if (!a.equals("-")) o.acts.add(a);
            } else {
                if (o.mark == null) o.mark = at;
                o.core.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), 0)));
                if (o.answer < 0 && at.z - o.mark.z > 0.5) o.answer = (tick - IDLE) / 20.0;
                o.gone = at.z - o.mark.z; o.drift = Math.max(o.drift, Math.abs(at.x - o.mark.x));
            }
            if (tick < IDLE && o.wander == 0 && o.off > 1.5) { o.wander = tick; System.out.println("[trial] W" + all.indexOf(o) + " " + o.kind + " wanders at " + tick); }
            if (tick > IDLE && tick % 3 == 0) o.trace.add(String.format("[trial] T%d z=%.2f yaw=%.2f nose %.1f tilt %.1f %s", tick, at.z - o.mark.z, now[2], now[0], now[1], o.core.gait().say(at)));
            o.last = now;
        }
        if (tick < IDLE + 240) return;
        boolean good = all.size() == kinds.size() * EACH;
        for (One o : all) {
            boolean ok = o.off < (o.kind.equals("hopper") && Integer.getInteger("nature.low", 0) > 0 ? 9 : 1.2) && o.answer > 0 && o.answer < 1.6 && o.drift < 7.5 && o.gone > 25 && (!o.kind.equals("heavy") || Math.max(o.nose, o.tilt) < 4 && o.look < 12);
            good &= ok; if (o.gone < 30) o.trace.forEach(System.out::println);
            System.out.printf("[trial] %s %-6s alone: nose %.0f tilt %.0f turned %.0f up %.2f off %.2f fastest %.0f deg/s; obeys in %.2f s, %.1f along, %.1f aside | mass %.0f %s %s%n", ok ? "ok  " : "FAIL", o.kind, o.nose, o.tilt, o.look, o.up, o.off, o.fast, o.answer, o.gone, o.drift, o.body.getMassTracker().getMass(), o.mood.replaceAll(" \\S+$", ""), o.acts);
        }
        System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false);
    }
}
