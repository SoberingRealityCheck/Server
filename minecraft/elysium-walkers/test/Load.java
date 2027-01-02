import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import org.joml.*;

/** Walkers that are held up by a balloon (a steady pull up, in parts of their weight), or loaded with iron while they walk. */
public final class Load implements ModInitializer {
    record Lane(String name, double lift, int iron, ConnectorEntity core, ServerSubLevel body, double[] n) {}
    static final int GAP = 24;
    static final double[][] KINDS = {{0, 0}, {0.5, 0}, {0.7, 0}, {0.9, 0}, {0.97, 0}, {1.1, 0}, {1.5, 0}, {0, 8}, {0, 24}};
    final List<Lane> lanes = new ArrayList<>(); int tick;
    @Override public void onInitialize() {
        dev.ryanhcode.sable.fabric.event.FabricSablePrePhysicsTickEvent.EVENT.register((physics, dt) -> {
            if (tick >= 120) for (Lane l : lanes) if (l.lift > 0 && !l.body.isRemoved()) l.body.getOrCreateQueuedForceGroup(dev.ryanhcode.sable.api.physics.force.ForceGroups.BALLOON_LIFT.get()).getForceTotal()
                .applyLinearImpulse(l.body.logicalPose().orientation().transformInverse(new Vector3d(0, l.lift * l.n[5] * 11 * dt, 0)));
        });
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    /** The hull and the legs near it. */
    static double all(ServerLevel w, Lane l) {
        double sum = 0;
        for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (s.logicalPose().position().distance(l.body.logicalPose().position()) < 11) sum += s.getMassTracker().getMass();
        return sum;
    }
    void run(ServerLevel w) {
        tick++;
        String[] names = {"biped", "turret"};
        if (tick == 1) {
            w.getServer().tickRateManager().requestGameToSprint(700);
            for (int x = -1; x <= names.length * KINDS.length * GAP / 16 + 1; x++) for (int c = -1; c <= 8; c++) w.setChunkForced(x, c, true);
        }
        if (tick == 20) { int i = 0; for (String k : names) for (double[] kind : KINDS) {
            BlockPos core = Zoo.build(w, new BlockPos(i++ * GAP, -60, 4), k, k.hashCode());
            Trial.use(w, core);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (lanes.stream().noneMatch(a -> a.body == s) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) lanes.add(new Lane(k, kind[0], (int) kind[1], e, s, new double[8]));
        } }
        if (tick < 60) return;
        for (Lane l : lanes) {
            var at = l.body.logicalPose().position(); double mass = l.body.getMassTracker().getMass();
            l.core.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), 0)));
            if (tick == 60) { l.n[3] = mass; l.n[5] = all(w, l); }
            if (tick == 120 && l.iron > 0) { BlockPos c = l.body.getPlot().getCenterBlock(); w.setBlock(c.above(), Blocks.IRON_BLOCK.defaultBlockState(), 3); for (int k = 0; k < l.iron; k++) w.setBlock(c.offset(k % 4, 2 + k / 4, 0), Blocks.IRON_BLOCK.defaultBlockState(), 3); }
            if (tick == 180) { l.n[0] = at.z(); }
            if (tick > 180) { l.n[6] = tick == 181 ? at.y() : java.lang.Math.max(l.n[6], at.y()); l.n[1] += at.y() / 160; l.n[4] += l.core.gait().planted() / 160.0; }
            l.n[2] = java.lang.Math.max(l.n[2], java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.clamp(l.body.logicalPose().orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1))));
            if (tick == 340) System.out.printf("[trial] %-7s lift %.1f of its weight, %d iron: %.1f blocks/s, middle height %.1f (up to %.1f), feet down %.1f, tilt %.0f, mass %.0f to %.0f%n", l.name, l.lift, l.iron, (at.z() - l.n[0]) / 8, l.n[1] + 60, l.n[6] + 60, l.n[4], l.n[2], l.n[3], mass);
        }
        if (tick == 340) { System.out.println("[trial] RESULT done"); w.getServer().halt(false); }
    }
}
