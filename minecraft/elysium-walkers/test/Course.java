import dev.elysium.walkers.*;
import dev.ryanhcode.sable.api.sublevel.*;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.*;
import java.util.Random;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.*;
import org.joml.Math;

/** Every kind of body, told to go straight on over every kind of land: how far it gets, how much it tips, how long it stands still, whether it breaks anything, and what it costs. */
public final class Course implements ModInitializer {
    static final List<String> LANDS = List.of(System.getProperty("course.lands", "forest,ledges,boulders,street,steep,slope,pits").split(",")), KINDS = List.of(System.getProperty("course.kinds", "hopper,biped,turret,quad,insect,base").split(","));
    static final int SEEDS = Integer.getInteger("course.seeds", 2), SEED0 = Integer.getInteger("course.seed", 1), LONG = 90, WIDE = 48, TOP = -60, DENSE = Integer.getInteger("course.dense", 9), TALK = Integer.getInteger("course.talk", -1), SECONDS = Integer.getInteger("course.seconds", 40), GEAR = Integer.getInteger("course.gear", 3);
    /** What a small walker must get through at least, in blocks. */
    static final Map<String, Integer> LEAST = Map.of("forest", 40, "ledges", 40, "boulders", 40, "street", 30, "steep", 20, "slope", 60, "pits", 40);
    static final class One { String kind, land; long seed; int x; ConnectorEntity core; ServerSubLevel body; double z0, far, tilt; int still, looked, hull, legs; Vector3d last; Map<String, Integer> in = new TreeMap<>(); long blocks; }
    final List<One> all = new ArrayList<>(); int tick; long start, spent; int ticks; long worst;

    @Override public void onInitialize() {
        ServerTickEvents.START_SERVER_TICK.register(s -> start = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(s -> { long took = System.nanoTime() - start; if (tick > 150) { spent += took; ticks++; worst = Math.max(worst, took); } try { run(s.overworld()); } catch (Throwable t) { t.printStackTrace(); System.out.println("[trial] RESULT FAIL " + t); s.halt(false); } });
    }
    static BlockState b(String n) { return Zoo.b(n); }
    final Map<BlockPos, BlockState> laid = new HashMap<>();
    void put(ServerLevel w, int x, int y, int z, BlockState s) { BlockPos p = new BlockPos(x, y, z); w.setBlock(p, s, 2 | 16); laid.put(p, s); }

    /** Lays {@code land} from z 10 on, half as wide as the gap between two lanes each way. */
    void lay(ServerLevel w, String land, long seed, int x0) {
        Random r = new Random(seed * 7919 + land.hashCode());
        BlockState stone = b("stone"), leaf = Blocks.SPRUCE_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1), log = b("spruce_log"), brick = b("stone_bricks");
        int half = WIDE / 2 - 2;
        switch (land) {
            case "forest" -> {
                List<int[]> trees = new ArrayList<>();
                for (int i = 0; i < 9000; i++) {
                    int x = r.nextInt(2 * half + 1) - half, z = 16 + r.nextInt(LONG - 16);
                    double gap = DENSE * (0.75 + 0.5 * r.nextDouble());
                    if (trees.stream().anyMatch(t -> java.lang.Math.hypot(t[0] - x, t[1] - z) < gap)) continue;
                    trees.add(new int[]{x, z});
                    int tall = 9 + r.nextInt(8), low = 3 + r.nextInt(3), wide = 2 + r.nextInt(2);
                    for (int y = low; y <= tall + 1; y++) { double most = wide * (1 - (y - low) / (tall + 2.0 - low)) + 0.6; for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) if (java.lang.Math.hypot(dx, dz) <= most && w.getBlockState(new BlockPos(x0 + x + dx, TOP + y, z + dz)).isAir()) put(w, x0 + x + dx, TOP + y, z + dz, leaf); }
                    for (int y = 0; y < tall; y++) put(w, x0 + x, TOP + y, z, log);
                }
            }
            case "ledges" -> {
                int high = 0, z = 12;
                boolean up = true;
                while (z < LONG) {
                    int deep = 6 + r.nextInt(5), step = 2 + r.nextInt(2);
                    if (high + step > 9) up = false; else if (high - step < 0) up = true;
                    high += up ? step : -step;
                    for (int k = 0; k < deep; k++, z++) for (int x = -half; x <= half; x++) for (int y = 0; y < high; y++) put(w, x0 + x, TOP + y, z, stone);
                }
            }
            case "boulders" -> {
                for (int i = 0; i < 190; i++) {
                    double rad = 0.8 + 2.2 * r.nextDouble() * r.nextDouble(); int x = r.nextInt(2 * half + 1) - half, z = 14 + r.nextInt(LONG - 14), n = (int) Math.ceil(rad);
                    for (int dx = -n; dx <= n; dx++) for (int dy = 0; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) if (dx * dx + dy * dy + dz * dz <= rad * rad + 0.3) put(w, x0 + x + dx, TOP + dy, z + dz, stone);
                }
            }
            case "street" -> {
                for (int z = 10; z < LONG; z++) for (int s = -1; s <= 1; s += 2) { int tall = 4 + (int) (5 * Math.abs(Math.sin(z * 0.3 + seed + s))); for (int y = 0; y < tall; y++) put(w, x0 + s * 14, TOP + y, z, brick); }
                // walls across with a way through, beams overhead, and rubble
                for (int z = 20; z < LONG; z += 16 + r.nextInt(5)) { int gap = r.nextInt(9) - 4; for (int x = -13; x <= 13; x++) if (Math.abs(x - gap) > 7) for (int y = 0; y < 4 + r.nextInt(3); y++) put(w, x0 + x, TOP + y, z, brick); }
                for (int z = 28; z < LONG; z += 15 + r.nextInt(6)) for (int x = -13; x <= 13; x++) put(w, x0 + x, TOP + 13, z, brick);
                for (int i = 0; i < 150; i++) { int x = r.nextInt(27) - 13, z = 12 + r.nextInt(LONG - 12), tall = 1 + r.nextInt(2); for (int y = 0; y < tall; y++) put(w, x0 + x, TOP + y, z, brick); }
            }
            case "steep", "slope" -> {
                double grade = land.equals("steep") ? 0.9 : 0.55;
                for (int z = 12; z < LONG; z++) { int t = (z - 12) % 50, high = (int) (t < 22 ? t * grade : t < 26 ? 22 * grade : Math.max(0, (48 - t) * grade)); for (int x = -half; x <= half; x++) { int h = Math.max(0, high + (int) Math.round(0.7 * Math.sin(x * 0.7 + z * 0.9 + seed))); for (int y = 0; y < h; y++) put(w, x0 + x, TOP + y, z, stone); } }
            }
            case "pits" -> {
                for (int x = -half; x <= half; x++) for (int z = -12; z < LONG + 40; z++) for (int y = 0; y < 9; y++) put(w, x0 + x, TOP + y, z, stone);
                for (int i = 0; i < 70; i++) { int x = r.nextInt(2 * half + 1) - half, z = 14 + r.nextInt(LONG - 14), a = 1 + r.nextInt(3), c = 1 + r.nextInt(3); for (int dx = 0; dx < a; dx++) for (int dz = 0; dz < c; dz++) for (int y = 0; y < 9; y++) put(w, x0 + x + dx, TOP + y, z + dz, Blocks.AIR.defaultBlockState()); }
            }
        }
    }

    static BlockPos quad(ServerLevel w, BlockPos at) {
        for (int x = -1; x <= 1; x++) for (int z = -2; z <= 2; z++) w.setBlock(at.offset(x, 6, z), Zoo.PLANK, 3);
        for (int x = -2; x <= 2; x += 4) for (int z = -2; z <= 2; z += 4) {
            for (int y = 1; y <= 6; y++) w.setBlock(at.offset(x, y, z), y == 3 || y == 6 ? Zoo.JOINT : Zoo.LOG, 3);
            w.setBlock(at.offset(x, 0, z), ElysiumWalkers.FEET[2].defaultBlockState(), 3);
        }
        BlockPos core = at.offset(0, 7, 0);
        w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3);
        return core;
    }

    /** The smaller of the two walking bases: a stone house on a deck of 11 by 19, on six legs of twelve. */
    static BlockPos base(ServerLevel w, BlockPos at) {
        int leg = Integer.getInteger("course.leg", 12), wide = leg > 12 ? 12 : 8, half = leg > 12 ? 12 : 9;
        for (int x = -5; x <= 5; x++) for (int z = -half; z <= half; z++) w.setBlock(at.offset(x, leg, z), Zoo.PLANK, 2);
        for (int x = -3; x <= 3; x++) for (int z = -half + 1; z <= 1; z++) for (int y = 1; y <= 4; y++) if (y == 4 || Math.abs(x) == 3 || z == 1 || z == -half + 1) w.setBlock(at.offset(x, leg + y, z), y == 4 ? Zoo.PLANK : b("cobblestone"), 2);
        for (int r = 0; r < 3; r++) for (int s = -wide; s <= wide; s += 2 * wide) {
            int z = -half + 1 + r * (half - 1);
            for (int c = 6; c < wide; c++) w.setBlock(at.offset(s > 0 ? c : -c, leg, z), Zoo.LOG, 2);
            for (int y = 1; y <= leg; y++) w.setBlock(at.offset(s, y, z), y == leg || y == leg / 2 ? Zoo.JOINT : Zoo.LOG, 2);
            w.setBlock(at.offset(s, 0, z), ElysiumWalkers.FEET[2].defaultBlockState(), 2);
        }
        BlockPos core = at.offset(0, leg + 1, half - 1);
        w.setBlock(core, ElysiumWalkers.CONNECTOR.defaultBlockState().setValue(ConnectorBlock.FACING, Direction.SOUTH), 3);
        return core;
    }

    static String sense(Gait g) { try { return (String) Gait.class.getMethod("sense").invoke(g); } catch (ReflectiveOperationException old) { return ""; } }

    /** Counts the looks at which the middle of a block of the hull, or of a leg, is inside something solid: half a block deep or more. */
    void clips(ServerLevel w, One o, Vector3d at) {
        boolean hull = false, leg = false;
        for (ServerSubLevel s : SubLevelContainer.getContainer(w).getAllSubLevels()) {
            if (s.isRemoved() || s.logicalPose().position().distance(at) > WIDE / 2.0) continue;
            for (BlockPos b : blocks(w, s)) {
                Vector3d p = s.logicalPose().transformPosition(new Vector3d(b.getX() + 0.5, b.getY() + 0.5, b.getZ() + 0.5), new Vector3d());
                BlockPos q = BlockPos.containing(p.x, p.y, p.z); BlockState t = w.getBlockState(q);
                if (t.isAir() || t.is(net.minecraft.tags.BlockTags.LEAVES) || !t.isCollisionShapeFullBlock(w, q)) continue;
                if (s == o.body) hull = true; else leg = true;
                o.in.merge((s == o.body ? "hull in " : "leg in ") + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(t.getBlock()).getPath(), 1, Integer::sum);
            }
        }
        o.looked++; if (hull) o.hull++; if (leg) o.legs++;
    }
    @SuppressWarnings("unchecked") static List<BlockPos> blocks(ServerLevel w, ServerSubLevel s) {
        try { var m = ConnectorEntity.class.getDeclaredMethod("blocks", ServerLevel.class, ServerSubLevel.class); m.setAccessible(true); return ((List<BlockPos>) m.invoke(null, w, s)).stream().filter(b -> !(w.getBlockState(b).getBlock() instanceof FootBlock)).toList(); }
        catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    void run(ServerLevel w) {
        tick++;
        int lanes = LANDS.size() * KINDS.size() * SEEDS;
        if (tick == 1) { w.getServer().tickRateManager().requestGameToSprint(200 + SECONDS * 20); for (int x = -2; x <= lanes * WIDE / 16 + 2; x++) for (int c = -2; c <= LONG / 16 + 3; c++) w.setChunkForced(x, c, true); }
        if (tick == 20) {
            int i = 0;
            for (String land : LANDS) for (int s = 0; s < SEEDS; s++) for (String kind : KINDS) {
                One o = new One(); o.kind = kind; o.land = land; o.seed = SEED0 + s; o.x = i++ * WIDE;
                lay(w, land, o.seed, o.x);
                BlockPos at = new BlockPos(o.x, land.equals("pits") ? TOP + 9 : TOP, 0);
                BlockPos core = kind.equals("quad") ? quad(w, at) : kind.equals("base") ? base(w, at) : Zoo.build(w, at, kind, 3);
                String said = Trial.use(w, core); if (!said.contains("standing")) System.out.println("[trial] FAIL " + kind + " " + said);
                for (ServerSubLevel b : SubLevelContainer.getContainer(w).getAllSubLevels()) if (all.stream().noneMatch(a -> a.body == b) && w.getBlockEntity(b.getPlot().getCenterBlock()) instanceof ConnectorEntity e) { o.core = e; o.body = b; }
                all.add(o);
            }
        }
        if (tick < 100) return;
        for (One o : all) {
            var pose = o.body.logicalPose(); Vector3d at = new Vector3d(pose.position());
            if (o.last == null) { o.z0 = at.z; o.last = at; }
            o.core.gait().steer(new Gait.Drive(1, 0, false, false, new PilotPayload(GEAR, false, false, false, 0, 0, 0, new Vector3f(), 0)));
            o.tilt = Math.max(o.tilt, Math.toDegrees(Math.acos(Math.min(1, pose.orientation().transform(new Vector3d(0, 1, 0)).y))));
            if (tick % 20 == 0) { if (at.z < LONG && java.lang.Math.hypot(at.x - o.last.x, at.z - o.last.z) < 0.4) o.still++; o.last = at; }
            if (at.z < LONG + 5) o.far = at.z - o.z0;
            if (tick % 5 == 0) clips(w, o, at);
            if (TALK == all.indexOf(o) && tick % 5 == 0) System.out.printf("[trial] T%d x=%.1f y=%.1f z=%.1f tilt %.0f %s%n", tick, at.x - o.x, at.y - TOP, at.z, Math.toDegrees(Math.acos(Math.min(1, pose.orientation().transform(new Vector3d(0, 1, 0)).y))), o.core.gait().say(at) + sense(o.core.gait()));
        }
        if (tick < 100 + SECONDS * 20) return;
        long broken = laid.entrySet().stream().filter(e -> w.getBlockState(e.getKey()).getBlock() != e.getValue().getBlock()).count();
        boolean good = broken == 0;
        for (One o : all) {
            boolean ok = (o.kind.equals("base") || o.far >= LEAST.get(o.land) && o.tilt < 50) && o.hull + o.legs <= o.looked / 50;
            good &= ok;
            System.out.printf("[trial] %s %-8s %-6s seed %d: %3.0f along, %3.0f aside, most tilt %2.0f, stood %2d s, inside solid blocks: hull %d%% legs %d%% of the time %s%n", ok ? "ok  " : "FAIL", o.land, o.kind, o.seed, o.far, o.last.x - o.x, o.tilt, o.still, 100 * o.hull / o.looked, 100 * o.legs / o.looked, o.in);
        }
        System.out.printf("[trial] tick %.1f ms, longest %d ms, %d walkers; blocks changed %d%n", spent / 1e6 / ticks, worst / 1000000, all.size(), broken);
        System.out.println("[trial] RESULT " + (good ? "PASS" : "FAIL")); w.getServer().halt(false);
    }
}
