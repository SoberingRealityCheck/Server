package dev.elysium.earthtest;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.earth.gen.EarthGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A ruined town as a player finds it: -Dearthtest.town=x,z names a place in one with tall buildings, then the usual play
 * and reload boots. Stashes hold loot once, guards circle their tower, nothing glows, it is dark indoors, and all of it
 * is still so after a restart.
 */
public final class TownTest extends SurvivalTest {
    private static final String PLACE = System.getProperty("earthtest.town");
    private static final Path NOTES = Path.of("towntest.txt");

    @Override boolean wanted() { return PLACE != null; }

    private int x, z;

    private EarthGenerator land() { return (EarthGenerator) Ground.LEVELS.get(level()); }

    private void enter() {
        String[] at = PLACE.split(",");
        x = Integer.parseInt(at[0].trim());
        z = Integer.parseInt(at[1].trim());
        player = join("Tester");
        run("gamemode spectator");
        run("difficulty easy"); // drones count as monsters: none in peaceful worlds
    }

    private void visit(BlockPos pos) {
        goTo(pos);
        check("the place is ready", until(1200, () -> cubes().readyAround(pos) && level().isPositionEntityTicking(pos)), pos.toShortString());
        until(400, () -> cubes().lightReady(pos));
    }

    private List<Entity> drones(int[] tower) {
        BlockPos foot = new BlockPos(tower[0], tower[1], tower[2]);
        AABB around = new AABB(foot).inflate(tower[3] + 40, 0, tower[3] + 40).expandTowards(0, tower[4] + 60, 0);
        return on(() -> level().getEntities((Entity) null, around, e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("elysium_sentry")));
    }

    private List<Entity> machines(int[] tower) {
        AABB around = new AABB(new BlockPos(tower[0], tower[1], tower[2])).inflate(tower[3] + 45, 60, tower[3] + 45);
        return on(() -> level().getEntities((Entity) null, around, e -> BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("elysium_robots")));
    }

    /** The nearest of what the generator lists within some distance; its lists fill in the background. */
    private <T> List<T> listed(java.util.function.BiFunction<Integer, Integer, List<T>> ask) {
        List<T> all = new ArrayList<>();
        for (int tries = 0; tries < 60 && all.isEmpty(); tries++) {
            for (int dx = -2048; dx <= 2048; dx += 2048) for (int dz = -2048; dz <= 2048; dz += 2048) all.addAll(ask.apply(x + dx, z + dz));
            if (all.isEmpty()) ticks(20);
        }
        return all;
    }

    private static double far(double ax, double az, double bx, double bz) { return Math.hypot(ax - bx, az - bz); }

    /** How much a stash holds. Lootr's chests keep a share for each player, so for those this is what one roll gives. */
    private int items(BlockPos pos) {
        return on(() -> {
            if (!(level().getBlockEntity(pos) instanceof RandomizableContainerBlockEntity box)) return -1;
            int n = 0;
            if (box.getClass().getName().contains("lootr")) {
                if (box.getLootTable() == null) return -2;
                var params = new LootParams.Builder(level()).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos)).create(LootContextParamSets.CHEST);
                for (var item : server.reloadableRegistries().getLootTable(box.getLootTable()).getRandomItems(params, box.getLootTableSeed())) n += item.getCount();
                return n;
            }
            box.unpackLootTable(player);
            for (int i = 0; i < box.getContainerSize(); i++) n += box.getItem(i).getCount();
            return n;
        });
    }

    /** What the town means to build around a place, beside what stands there. */
    private String planned(BlockPos s) {
        StringBuilder b = new StringBuilder(land().towns().describe(s) + ", ground " + land().surfaceY(s.getX(), s.getZ()));
        for (int[] d : new int[][]{{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            BlockState[] plan = new BlockState[16];
            int x = s.getX() + d[0], z = s.getZ() + d[1], y0 = s.getY() - 2;
            land().towns().look(x, y0, z, plan);
            b.append("\n  ").append(d[0]).append(' ').append(d[1]).append(" ground ").append(land().surfaceY(x, z)).append(':');
            for (int y = 0; y < 8; y++) { int at = y0 + y; b.append(' ').append(plan[y] == null ? "-" : name(plan[y])).append('/').append(on(() -> name(level().getBlockState(new BlockPos(x, at, z))))); }
        }
        return b.toString().replace("minecraft:", "");
    }

    /** Whether the town put or dug something at a place or in the two blocks under it. */
    private boolean built(BlockPos p) {
        BlockState[] plan = new BlockState[16];
        land().towns().look(p.getX(), p.getY() - 2, p.getZ(), plan);
        return plan[0] != null || plan[1] != null || plan[2] != null;
    }

    private boolean raised(BlockPos p) {
        BlockState[] plan = new BlockState[16];
        land().towns().look(p.getX(), p.getY(), p.getZ(), plan);
        return plan[0] != null;
    }

    /** Plants that could not stay where they are, and pieces that touch neither the edge of 81 x 81 columns nor anything that does; in {@code wild} those the town has no part in. */
    private void floating(BlockPos middle, List<String> plants, List<String> wild, List<String> pieces) {
        int side = 81, high = 130, x0 = middle.getX() - 40, y0 = middle.getY() - 30, z0 = middle.getZ() - 40;
        BlockState[] all = new BlockState[side * side * high];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < all.length; n++) {
            BlockState s = level().getBlockState(p.set(x0 + n % side, y0 + n / (side * side), z0 + n / side % side));
            boolean plant = s.getBlock() instanceof net.minecraft.world.level.block.VegetationBlock || s.getBlock() instanceof net.minecraft.world.level.block.VineBlock || s.getBlock() instanceof net.minecraft.world.level.block.CarpetBlock;
            // Mushrooms stay in daylight until something beside them changes.
            if (plant && s.getFluidState().isEmpty() && !(s.getBlock() instanceof net.minecraft.world.level.block.MushroomBlock) && !level().getBlockState(p.below()).is(Blocks.VOID_AIR) && !s.canSurvive(level(), p))
                (built(p) ? plants : wild).add(name(s) + " on " + name(level().getBlockState(p.below())) + " at " + p.toShortString());
            // Cubes that are not here count as something to hold on to.
            all[n] = s.is(Blocks.VOID_AIR) ? s : plant || s.isAir() || !s.getFluidState().isEmpty() ? null : s;
        }
        boolean[] seen = new boolean[all.length];
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        for (int pass = 0; pass < 2; pass++) for (int first = 0; first < all.length; first++) {
            int fx = first % side, fz = first / side % side, fy = first / (side * side);
            if (all[first] == null || seen[first] || pass == 0 && !all[first].is(Blocks.VOID_AIR) && fx > 0 && fz > 0 && fx < side - 1 && fz < side - 1 && fy > 0 && fy < high - 1) continue;
            seen[first] = true;
            queue.add(first);
            int size = 0;
            while (!queue.isEmpty()) {
                int n = queue.poll(), nx = n % side, nz = n / side % side, ny = n / (side * side);
                size++;
                for (var d : net.minecraft.core.Direction.values()) {
                    int mx = nx + d.getStepX(), my = ny + d.getStepY(), mz = nz + d.getStepZ(), m = (my * side + mz) * side + mx;
                    if (mx < 0 || my < 0 || mz < 0 || mx >= side || my >= high || mz >= side || seen[m] || all[m] == null) continue;
                    seen[m] = true;
                    queue.add(m);
                }
            }
            if (pass == 1) (raised(new BlockPos(x0 + fx, y0 + fy, z0 + fz)) ? pieces : wild).add(size + " from " + name(all[first]) + " at " + (x0 + fx) + ", " + (y0 + fy) + ", " + (z0 + fz));
        }
    }

    private static String name(BlockState s) { return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString(); }

    @Override void play() {
        List<String> notes = new ArrayList<>();
        section("spawn", this::enter);
        section("stashes", () -> {
            List<BlockPos> stashes = listed((a, b) -> land().towns().stashes(a, b));
            stashes.sort(java.util.Comparator.comparingDouble(s -> far(s.getX(), s.getZ(), x, z)));
            check("there are a few stashes within 3 km", !stashes.isEmpty() && stashes.size() < 25, stashes.size());
            for (BlockPos s : stashes.subList(0, Math.min(3, stashes.size()))) {
                visit(s.above(2));
                BlockState box = at(s);
                String table = on(() -> level().getBlockEntity(s) instanceof RandomizableContainerBlockEntity b && b.getLootTable() != null ? b.getLootTable().identifier().toString() : "none");
                int n = items(s);
                check("a stash with loot", n > 0, box + " " + table + ", " + n + " items at " + s.toShortString());
                boolean open = on(() -> { for (var d : net.minecraft.core.Direction.values()) if (!level().getBlockState(s.relative(d)).isCollisionShapeFullBlock(level(), s.relative(d))) return true; return false; });
                String around = open ? "" : on(() -> { StringBuilder b = new StringBuilder(); for (var d : net.minecraft.core.Direction.values()) b.append(' ').append(d).append(' ').append(name(level().getBlockState(s.relative(d)))); return b.toString(); });
                check("the stash can be reached", open, s.toShortString() + around);
                if (!open) System.out.println("[earthtest] " + planned(s));
                notes.add("stash " + s.asLong() + " " + n);
            }
        });
        section("guards", () -> {
            List<int[]> towers = listed((a, b) -> land().towns().guarded(a, b));
            towers.sort(java.util.Comparator.comparingDouble(t -> far(t[0], t[2], x, z)));
            check("some towers have guards", !towers.isEmpty(), towers.size() + " within 3 km");
            if (towers.isEmpty()) return;
            int[] t = towers.getFirst();
            visit(new BlockPos(t[0], t[1] + t[4] / 2, t[2]));
            until(600, () -> !drones(t).isEmpty());
            ticks(100);
            List<Entity> guards = drones(t);
            check("drones circle the tower", !guards.isEmpty(), guards.size() + " at " + t[0] + ", " + t[2] + ", height " + t[4]);
            check("none is stuck in a wall", on(() -> guards.stream().noneMatch(Entity::isInWall)), guards.size());
            notes.add("tower " + t[0] + " " + t[1] + " " + t[2] + " " + t[3] + " " + t[4] + " " + guards.size());
        });
        section("ground machines", () -> {
            List<int[]> towers = listed((a, b) -> land().towns().guarded(a, b));
            towers.sort(java.util.Comparator.comparingDouble(t -> far(t[0], t[2], x, z)));
            int all = 0, stuck = 0, lost = 0;
            for (int[] t : towers.subList(0, Math.min(6, towers.size()))) {
                visit(new BlockPos(t[0], t[1] + 12, t[2]));
                ticks(120);
                List<Entity> here = machines(t);
                all += here.size();
                stuck += on(() -> (int) here.stream().filter(Entity::isInWall).count());
                lost += on(() -> (int) here.stream().filter(e -> !level().canSeeSky(e.blockPosition().above(2))).count());
                java.util.TreeMap<String, Integer> kinds = new java.util.TreeMap<>();
                for (Entity e : here) kinds.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath(), 1, Integer::sum);
                log("   at " + t[0] + " " + t[1] + " " + t[2] + ", radius " + t[3] + ", height " + t[4] + ": " + kinds
                        + on(() -> { StringBuilder b = new StringBuilder(); for (Entity e : here) if (!e.getType().toString().contains("mite")) b.append(" | ").append(e.blockPosition().toShortString()).append(" on ").append(name(level().getBlockState(e.getOnPos()))); return b.toString(); }));
            }
            for (int[] t : towers.subList(0, Math.min(6, towers.size()))) {
                visit(new BlockPos(t[0], t[1] + 12, t[2]));
                ticks(60);
                if (machines(t).isEmpty()) continue;
                notes.add("machines " + t[0] + " " + t[1] + " " + t[2] + " " + t[3] + " " + machines(t).size());
                break;
            }
            check("machines stand round the towers", all > 0, all + " round " + Math.min(6, towers.size()));
            check("none is stuck in a wall", stuck == 0, stuck);
            log("   " + lost + " under a roof");
        });
        section("nothing floats", () -> {
            BlockPos middle = on(() -> new BlockPos(x, cubes().generator().surfaceY(x, z) + 2, z));
            visit(middle);
            List<String> plants = new ArrayList<>(), wild = new ArrayList<>(), pieces = new ArrayList<>();
            on(() -> { floating(middle, plants, wild, pieces); return 0; });
            log("   where the town built nothing, " + wild.size() + " more plants or pieces of trees lack their ground " + wild.subList(0, Math.min(4, wild.size())));
            check("plants have their ground", plants.isEmpty(), plants.size() + " " + plants.subList(0, Math.min(8, plants.size())));
            check("no block hangs in the air", pieces.isEmpty(), pieces.size() + " " + pieces.subList(0, Math.min(8, pieces.size())));
        });
        section("light and blocks", () -> {
            BlockPos middle = on(() -> new BlockPos(x, cubes().generator().surfaceY(x, z) + 2, z));
            visit(middle);
            ticks(100);
            java.util.TreeMap<String, Integer> lamps = new java.util.TreeMap<>();
            int[] n = on(() -> {
                int glowing = 0, open = 0, bright = 0, roofed = 0, dark = 0, built = 0;
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                for (int dx = -40; dx <= 40; dx++) for (int dz = -40; dz <= 40; dz++) {
                    boolean sky = true;
                    int over = 0;
                    for (int y = middle.getY() + 90; y >= middle.getY() - 20; y--) {
                        BlockState s = level().getBlockState(p.set(x + dx, y, z + dz));
                        if (s.getLightEmission() > 1) { // wild mushrooms give 1
                            glowing++; lamps.merge(name(s), 1, Integer::sum); }
                        if (!s.isAir()) { if (s.isSolidRender()) built++; if (!s.propagatesSkylightDown()) sky = false; over = 0; continue; }
                        if (++over != 2 && !(sky && y == middle.getY() + 90)) continue;
                        int light = level().getBrightness(LightLayer.SKY, p);
                        if (sky) { open++; if (light >= 14) bright++; } else { roofed++; if (light < 14) dark++; }
                    }
                }
                return new int[]{glowing, open, bright, roofed, dark, built};
            });
            check("nothing glows", n[0] == 0, n[0] + " glowing blocks in 81 x 81 " + lamps);
            check("open places have daylight", n[2] >= n[1] * 0.97, n[2] + " of " + n[1]);
            check("rooms are darker than the street", n[3] > 0 && n[4] > n[3] * 0.5, n[4] + " of " + n[3] + " places under a roof");
            check("buildings stand here", n[5] > 81 * 81, n[5] + " solid blocks");
            BlockPos mark = middle.above(6);
            set(mark, Blocks.GOLD_BLOCK);
            notes.add("mark " + mark.asLong());
        });
        section("things kept", () -> { run("save-all flush"); ticks(40); Files.write(NOTES, notes); log("   " + notes); });
        log("   a tick takes " + on(() -> server.getAverageTickTimeNanos() / 1_000_000) + " ms");
    }

    @Override void reload() {
        section("spawn", this::enter);
        section("after the restart", () -> {
            for (String note : Files.readAllLines(NOTES)) {
                String[] w = note.split(" ");
                switch (w[0]) {
                    case "stash" -> {
                        BlockPos s = BlockPos.of(Long.parseLong(w[1]));
                        visit(s.above(2));
                        check("the stash holds what it held", items(s) == Integer.parseInt(w[2]), items(s) + ", was " + w[2]);
                    }
                    case "tower" -> {
                        int[] t = new int[5];
                        for (int i = 0; i < 5; i++) t[i] = Integer.parseInt(w[i + 1]);
                        visit(new BlockPos(t[0], t[1] + t[4] / 2, t[2]));
                        ticks(200);
                        int now = drones(t).size(), was = Integer.parseInt(w[6]);
                        check("the guards are neither gone nor doubled", now > 0 && now <= was + 1, now + ", were " + was);
                    }
                    case "machines" -> {
                        int[] t = new int[4];
                        for (int i = 0; i < 4; i++) t[i] = Integer.parseInt(w[i + 1]);
                        visit(new BlockPos(t[0], t[1] + 12, t[2]));
                        ticks(200);
                        int now = machines(t).size(), was = Integer.parseInt(w[5]);
                        check("the ground machines are neither gone nor doubled", now == was, now + ", were " + was);
                    }
                    default -> {
                        BlockPos m = BlockPos.of(Long.parseLong(w[1]));
                        visit(m.above());
                        check("the player's block still stands", at(m).is(Blocks.GOLD_BLOCK), at(m));
                    }
                }
            }
        });
    }
}
