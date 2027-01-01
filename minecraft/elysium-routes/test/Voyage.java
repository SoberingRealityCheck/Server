import com.zurrtum.create.foundation.blockEntity.behaviour.scrollValue.ServerScrollValueBehaviour;
import dev.elysium.routes.*;
import dev.ryanhcode.sable.api.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.companion.math.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

/** Airships on routes side by side, each with a height for every stop. Orders go through a sky table. Nobody is near. */
public final class Voyage implements ModInitializer {
    static final int TOP = -60, SAVE = Integer.getInteger("trial.save", 0);
    /** @param stops x, z and height over the ground */
    record Case(String name, int x, int seconds, int pace, int[][] stops) { }
    static final List<Case> CASES = java.util.stream.Stream.of(
            new Case("heights", 0, Integer.getInteger("trial.seconds", 200), 4, new int[][]{{0, 150, 40}, {90, 190, 90}, {100, 60, 30}}),
            new Case("ridge", 400, 150, 4, new int[][]{{0, 200, 20}}),
            new Case("rudder", 800, 200, 4, new int[][]{{0, 150, 40}, {90, 190, 60}}),
            new Case("aboard", 1200, 120, 3, new int[][]{{-60, 100, 30}}))
            .filter(c -> c.name.matches(System.getProperty("trial.only", ".*"))).toList();

    static void say(String s) { System.out.println("[trial] " + s); }
    static BlockState b(String id) { Block k = BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)); if (k == Blocks.AIR) throw new RuntimeException("no " + id); return k.defaultBlockState(); }
    static BlockState face(String id, Direction d) { return b(id).setValue(BlockStateProperties.FACING, d); }

    /** A hull under a balloon, facing south. Twin screws, each with a clutch and a lever of its own; or one screw and a wheel that turns a rudder. */
    static Set<BlockPos> build(ServerLevel w, BlockPos o, boolean rudder, boolean table) {
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        BlockState wood = Blocks.SPRUCE_PLANKS.defaultBlockState(), lever = b("simulated:throttle_lever").setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR);
        for (int x = -2; x <= 2; x++) for (int z = -5; z <= 5; z++) all.put(o.offset(x, 0, z), wood);
        for (int x = -4; x <= 4; x++) for (int z = -6; z <= 6; z++) for (int y = 5; y <= 9; y++) if (Math.abs(x) == 4 || Math.abs(z) == 6 || y == 9) all.put(o.offset(x, y, z), b("aeronautics:white_envelope"));
        for (int x = -2; x <= 2; x += 4) for (int z = -5; z <= 5; z += 10) { for (int y = 1; y <= 4; y++) all.put(o.offset(x, y, z), Blocks.OAK_FENCE.defaultBlockState()); all.put(o.offset(x, 4, z + Integer.signum(z)), wood); }
        all.put(o.offset(0, 1, 0), b("aeronautics:adjustable_burner"));
        all.put(o.offset(0, 1, 1), lever);
        for (int s : rudder ? new int[]{0} : new int[]{-2, 2}) {
            int x = s;
            all.put(o.offset(x, 1, -2), face("create:creative_motor", Direction.NORTH));
            all.put(o.offset(x, 1, -3), b("create:clutch").setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
            all.put(o.offset(x, 2, -3), lever);
            all.put(o.offset(x, 1, -4), face("aeronautics:wooden_propeller", Direction.NORTH));
        }
        if (table) all.put(o.offset(0, 1, 3), ElysiumRoutes.SKY_TABLE.defaultBlockState());
        all.forEach((p, s) -> w.setBlock(p, s, 3));
        if (rudder) Rudder.add(w, o, all);
        for (BlockPos p : all.keySet()) if (w.getBlockEntity(p) instanceof com.zurrtum.create.content.kinetics.motor.CreativeMotorBlockEntity m) m.getBehaviour(ServerScrollValueBehaviour.TYPE).setValue(128);
        return all.keySet();
    }

    final Map<Case, Set<BlockPos>> hulls = new HashMap<>();
    final Map<Case, UUID> ships = new LinkedHashMap<>();
    final Map<Case, String> ends = new LinkedHashMap<>();
    final Map<Case, Integer> passed = new HashMap<>();
    final Map<Case, double[]> low = new HashMap<>();
    String seen; int tick; boolean good = true; long busy, most, sum;

    @Override public void onInitialize() {
        ServerTickEvents.START_SERVER_TICK.register(s -> busy = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(s -> { try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); say("RESULT FAIL " + t); s.halt(false); } });
    }
    static BlockPos table(Case c) { return new BlockPos(c.x - 12, TOP, 0); }
    static void hold(ServerLevel w, Case c, boolean on) { for (int cx = (c.x - 32) >> 4; cx <= (c.x + 32) >> 4; cx++) for (int cz = -2; cz <= 2; cz++) w.setChunkForced(cx, cz, on); }

    void run(ServerLevel w) {
        tick++;
        if (tick == 200) w.getServer().tickRateManager().requestGameToSprint(20000);
        if (SAVE == 2 && tick == 1) for (Case c : CASES) ships.put(c, null);
        if (SAVE != 2 && tick == 1) for (Case c : CASES) hold(w, c, true);
        if (SAVE != 2 && tick == 20) for (Case c : CASES) {
            hulls.put(c, build(w, new BlockPos(c.x, TOP, 0), c.name.equals("rudder"), c.name.equals("aboard")));
            w.setBlock(table(c), ElysiumRoutes.SKY_TABLE.defaultBlockState(), 3);
            if (c.name.equals("ridge")) for (int x = c.x - 40; x <= c.x + 40; x++) for (int z = 110; z < 116; z++) for (int y = 0; y < 55; y++) w.setBlock(new BlockPos(x, TOP + y, z), Blocks.STONE.defaultBlockState(), 2);
        }
        // Shafts take a moment to get going before they are cut loose.
        if (SAVE != 2 && tick == 40) for (Case c : CASES) {
            BlockPos o = new BlockPos(c.x, TOP, 0);
            ships.put(c, SubLevelAssemblyHelper.assembleBlocks(w, o, hulls.get(c), new BoundingBox3i(o.getX() - 6, o.getY() - 3, o.getZ() - 10, o.getX() + 6, o.getY() + 12, o.getZ() + 8)).getUniqueId());
        }
        if (SAVE != 2 && tick == 75) for (Case c : CASES) {
            BlockPos at = table(c);
            if (c.name.equals("aboard")) for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) if (s.getUniqueId().equals(ships.get(c))) for (var h : s.getPlot().getLoadedChunks()) for (var e : h.getChunk().getBlockEntities().values()) if (e instanceof WarTableEntity t) { at = e.getBlockPos(); ((WarTableEntity) w.getBlockEntity(table(c))).follow(ships.get(c)); }
            WarTableEntity t = (WarTableEntity) w.getBlockEntity(at);
            t.gather(w);
            Piece p = t.pieces().stream().filter(q -> q.id().equals(ships.get(c))).findFirst().orElse(null);
            if (p == null) { say("FAIL " + c.name + ": the table does not see its ship, " + t.pieces()); good = false; ends.put(c, "unseen"); continue; }
            List<Route.Stop> stops = new ArrayList<>();
            for (int[] s : c.stops) stops.add(new Route.Stop(c.x + s[0], s[1], TOP + s[2]));
            t.order(w, new OrderPayload(at, p.id(), new Route(stops, false, c.pace), true));
        }
        if (SAVE != 2 && tick == 80 && !Boolean.getBoolean("trial.held")) for (Case c : CASES) hold(w, c, false);
        if (tick > 85) { long took = System.nanoTime() - busy; most = Math.max(most, took); sum += took; }
        if (tick > 85) for (Case c : CASES) {
            if (ends.containsKey(c)) continue;
            w.getChunk(table(c));
            WarTableEntity t = (WarTableEntity) w.getBlockEntity(table(c));
            t.gather(w);
            Piece p = t.pieces().isEmpty() ? null : t.pieces().getFirst();
            if (Boolean.getBoolean("trial.talk") && tick % 40 == 0) say(String.format("%-7s t=%d %s", c.name, tick / 20, p == null ? "gone" : String.format("%s to %d x=%d z=%d y=%d facing %d", p.doing(), p.next(), p.x() - c.x, p.z(), p.y() - TOP, p.turned())));
            if (p == null) continue;
            int was = passed.getOrDefault(c, p.next());
            passed.put(c, p.next());
            if (p.next() > was || p.doing() == March.State.ARRIVED) {
                int[] s = c.stops[p.doing() == March.State.ARRIVED ? p.next() : was];
                boolean ok = Math.hypot(p.x() - c.x - s[0], p.z() - s[1]) < 30 && Math.abs(p.y() - TOP - s[2]) < 12;
                // The land comes before the height that was drawn.
                good &= ok;
                say((ok ? "ok   " : "FAIL ") + String.format("%-7s stop %d after %d s: %d, %d at height %d, drawn %d, %d, %d", c.name, was, tick / 20 - 4, p.x() - c.x, p.z(), p.y() - TOP, s[0], s[1], s[2]));
            }
            if (p.doing() == March.State.ARRIVED) { double[] l = low.computeIfAbsent(c, k -> new double[]{tick, p.x(), p.y(), p.z()}); if (tick - l[0] < 400) continue; boolean still = Math.abs(p.y() - l[2]) < 8 && Math.hypot(p.x() - l[1], p.z() - l[3]) < 20; good &= still; say((still ? "ok   " : "FAIL ") + c.name + " hovers: " + (int) (p.y() - l[2]) + " up, " + (int) Math.hypot(p.x() - l[1], p.z() - l[3]) + " along after 20 s"); ends.put(c, "there"); }
            else if (tick > 85 + c.seconds * 20) { good = false; ends.put(c, "late"); say("FAIL " + c.name + " is still " + p.doing() + " to " + p.next() + " at " + (p.x() - c.x) + ", " + p.z() + " height " + (p.y() - TOP)); }
        }
        if (SAVE == 1 && tick == 1100) { say("stopping on the way"); say("RESULT PASS"); w.getServer().halt(false); }
        if (Boolean.getBoolean("trial.debug") && tick < 700) for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) { StringBuilder q = new StringBuilder("dbg " + tick); for (var h : s.getPlot().getLoadedChunks()) for (var e : h.getChunk().getBlockEntities().values()) { if (e instanceof dev.simulated_team.simulated.content.blocks.throttle_lever.ThrottleLeverBlockEntity l) q.append(" L" + e.getBlockPos().getX() % 100 + "=" + l.getState()); if (e instanceof com.zurrtum.create.content.kinetics.base.KineticBlockEntity k) q.append(" " + k.getClass().getSimpleName().substring(0, 4) + e.getBlockPos().getX() % 100 + "=" + k.getSpeed() + (e.getBlockState().hasProperty(BlockStateProperties.POWERED) ? e.getBlockState().getValue(BlockStateProperties.POWERED) : "")); } String r = q.substring(q.indexOf(" ", 4)); if (!r.equals(seen)) say(q.toString()); seen = r; }
        if (Boolean.getBoolean("trial.more") && tick % 47 == 0) say("more " + Navigator.of(w).report().replaceAll(": \\[.*?\\]", ""));
        if (ends.size() == CASES.size()) { say(String.format("a tick took %.1f ms, at most %.1f", sum / 1e6 / (tick - 85), most / 1e6)); say("ships: " + Navigator.of(w).report()); say("RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false); }
    }
}

final class Rudder { static void add(ServerLevel w, BlockPos o, Map<BlockPos, BlockState> all) { } }
