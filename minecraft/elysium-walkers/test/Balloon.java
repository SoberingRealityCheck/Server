import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.*;

/** Four-legged walkers under real hot air balloons of several sizes: run.py JAR CREATE_FLY_JAR CREATE_AERONAUTICS_JAR. */
public final class Balloon implements ModInitializer {
    record Lane(int r, ServerSubLevel body, ConnectorEntity core) {}
    static final int[] SIZES = {0, 2, 3, 4, 5};
    final List<Lane> lanes = new ArrayList<>(); int tick;
    static BlockState b(String id) { return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElseThrow().defaultBlockState(); }
    @Override public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    void run(ServerLevel w) {
        tick++;
        if (tick == 1) { w.getServer().tickRateManager().requestGameToSprint(1000); for (int x = -2; x <= 16; x++) for (int c = -1; c <= 12; c++) w.setChunkForced(x, c, true); }
        if (tick == 20) for (int i = 0; i < SIZES.length; i++) {
            int r = SIZES[i]; BlockPos core = Trial.build(w, new BlockPos(i * 40, -60, 4), 4);
            if (r > 0) {
                BlockState cloth = b("aeronautics:white_envelope"), spar = Blocks.SPRUCE_PLANKS.defaultBlockState();
                w.setBlock(core.above(1), spar, 3); w.setBlock(core.above(2), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3); w.setBlock(core.above(3), b("aeronautics:adjustable_burner"), 3);
                for (int x = 0; x <= r; x++) w.setBlock(core.offset(x, 1, 0), spar, 3);
                for (int y = 1; y < 6; y++) w.setBlock(core.offset(r, y, 0), spar, 3);
                int high = 2 * r + 1;
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = 0; y <= high; y++) if (java.lang.Math.abs(x) == r || java.lang.Math.abs(z) == r || y == high) w.setBlock(core.offset(x, 6 + y, z), cloth, 3);
            }
            Trial.use(w, core);
            for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (lanes.stream().noneMatch(l -> l.body == s) && w.getBlockEntity(s.getPlot().getCenterBlock()) instanceof ConnectorEntity e) lanes.add(new Lane(r, s, e));
        }
        if (tick < 60) return;
        for (Lane l : lanes) {
            l.core.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(3, false, false, false, 0, 0, 0, new Vector3f(), 0)));
            var p = l.body.logicalPose();
            if (tick % 80 == 0) System.out.printf("[trial] %d s, balloon %d wide: %.1f along, %.1f high, tilt %.0f, feet down %d, %s%n", tick / 20, l.r == 0 ? 0 : 2 * l.r + 1, p.position().z(), p.position().y() + 60, java.lang.Math.toDegrees(java.lang.Math.acos(java.lang.Math.clamp(p.orientation().transform(new Vector3d(0, 1, 0)).y, -1, 1))), l.core.gait().planted(), l.core.gait().say(p.position()).replaceAll(".*carries", "carries"));
        }
        if (tick == 480) { System.out.println("[trial] RESULT done"); w.getServer().halt(false); }
    }
}
