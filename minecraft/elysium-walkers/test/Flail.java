import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.joml.*;

/** Do legs look like legs while walking? Over flat land no foot may be thrown up higher than half its leg, and no shin may point level or up. -Dflail.only=REGEX, -Dtalk=KIND */
public final class Flail implements ModInitializer {
    record Foot(ServerSubLevel part, BlockPos block, double[] n) {}
    record Lane(String name, int gear, boolean run, ConnectorEntity core, ServerSubLevel body, List<Foot> feet, double[] n) {}
    static final int GAP = 20;
    static final int[][] PACES = {{1, 0}, {2, 0}, {3, 0}, {5, 0}, {3, 1}, {5, 1}};
    final List<Lane> lanes = new ArrayList<>(); final Set<UUID> seen = new HashSet<>(); int tick;

    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }

    void run(ServerLevel w) {
        tick++;
        List<String> names = java.util.stream.Stream.concat(Zoo.ALL.stream(), java.util.stream.Stream.of("longbiped", "longinsect")).filter(k -> !k.equals("arm") && k.matches(System.getProperty("flail.only", ".*"))).toList();
        if (tick == 1) {
            w.getServer().tickRateManager().requestGameToSprint(700);
            for (int x = -1; x <= names.size() * PACES.length * GAP / 16 + 1; x++) for (int c = -1; c <= 13; c++) w.setChunkForced(x, c, true);
        }
        if (tick == 20) { int i = 0; for (String k : names) for (int[] p : PACES) {
            String said = Trial.use(w, Zoo.build(w, new BlockPos(i++ * GAP, -60, 4), k, k.hashCode()));
            if (!said.contains("standing")) System.out.println("[trial] FAIL " + k + " " + said);
            List<Foot> feet = new ArrayList<>(); ServerSubLevel body = null; ConnectorEntity core = null;
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (seen.add(s.getUniqueId())) {
                BlockPos c = s.getPlot().getCenterBlock();
                if (w.getBlockEntity(c) instanceof ConnectorEntity e) { body = s; core = e; }
                for (BlockPos b : BlockPos.betweenClosed(c.offset(-7, -12, -7), c.offset(7, 3, 7))) if (w.getBlockState(b).getBlock() instanceof FootBlock) feet.add(new Foot(s, b.immutable(), new double[4]));
            }
            lanes.add(new Lane(k, p[0], p[1] == 1, core, body, feet, new double[]{0, 99, 0, 0}));
        } }
        if (tick < 60) return;
        for (Lane l : lanes) {
            l.core.gait().steer(new Gait.Drive(1, 0, l.run, false, new PilotPayload(l.gear, false, false, false, 0, 0, 0, new Vector3f(), 0)));
            StringBuilder say = new StringBuilder(); double[] strain = l.core.gait().strain(l.body.logicalPose());
            l.n[0] = java.lang.Math.max(l.n[0], strain[0]); l.n[1] = java.lang.Math.min(l.n[1], strain[1]); if (strain[0] > 1.02) l.n[2]++; if (strain[1] < 1) l.n[3]++;
            for (Foot f : l.feet) {
                var pose = f.part.logicalPose();
                double high = pose.transformPosition(new Vector3d(f.block.getX() + 0.5, f.block.getY(), f.block.getZ() + 0.5), new Vector3d()).y + 60;
                double shin = java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.clamp(pose.orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1)));
                f.n[0] = java.lang.Math.max(f.n[0], high / l.core.gait().size()); f.n[1] = java.lang.Math.max(f.n[1], shin);
                if (shin > 95 || high > 0.65 * l.core.gait().size()) f.n[2]++;
                say.append(String.format(" %.1f/%.0f", high, shin));
            }
            if (l.name.equals(System.getProperty("talk")) && l.gear == Integer.getInteger("talk.gear", 2) && l.run == Boolean.getBoolean("talk.run") && tick < 200)
                System.out.printf("[trial] %d foot height/shin%s tilt %.0f   %s%n", tick, say, java.lang.Math.toDegrees(java.lang.Math.acos(l.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y)), l.core.gait().say(l.body.logicalPose().position()));
        }
        if (tick < 300) return;
        boolean good = lanes.size() == names.size() * PACES.length;
        for (String k : names) {
            StringBuilder line = new StringBuilder(); boolean ok = true;
            for (Lane l : lanes) if (l.name.equals(k)) {
                double high = 0, shin = 0, bad = 0;
                for (Foot f : l.feet) { high = java.lang.Math.max(high, f.n[0]); shin = java.lang.Math.max(shin, f.n[1]); bad += f.n[2] / (240.0 * l.feet.size()); }
                ok &= bad < 0.01; if (l.feet.size() < l.core.gait().legs()) { ok = false; line.append(" found " + l.feet.size() + " feet of " + l.core.gait().legs()); }
                line.append(String.format("  %s%d %.2f/%.0f/%.0f%%%s", l.run ? "run" : "", l.gear, high, shin, 100 * bad, bad < 0.01 ? "" : "!"));
            }
            StringBuilder more = new StringBuilder();
            for (Lane l : lanes) if (l.name.equals(k)) more.append(String.format("  %s%d %.2f/%.0f%%/%.1f/%.0f%%", l.run ? "run" : "", l.gear, l.n[0], l.n[2] / 2.4, l.n[1], l.n[3] / 2.4));
            System.out.printf("[trial]      %-10s stretched to / share of time past its reach / nearest feet / share under a block:%s%n", k, more);
            good &= ok; System.out.printf("[trial] %s %-10s foot height in legs / shin angle / share of time thrown up:%s%n", ok ? "ok  " : "FAIL", k, line);
        }
        System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false);
    }
}
